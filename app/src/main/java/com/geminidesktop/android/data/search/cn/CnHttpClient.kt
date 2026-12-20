package com.geminidesktop.android.data.search.cn

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class CnHttpResponse(
    val statusCode: Int,
    val finalUrl: String,
    val locationHeader: String? = null,
    val retryAfterHeader: String? = null,
    val body: String = ""
) {
    val isSuccessful: Boolean get() = statusCode in 200..299
}

/**
 * Dedicated anti-risk HTTP client for domestic blindspot search engines.
 *
 * Kept strictly separate from `GeminiClient` / `OpenAIClient`:
 * - Short connect/read/call timeouts so pre-search never stalls TTFT.
 * - Uses [Proxy.NO_PROXY] to bypass HTTP system proxies (TUN routing is documented separately).
 * - Uses [DomainCookieJar] so each engine's guest cookies stay isolated by domain group.
 * - Single-shot (`retryOnConnectionFailure = false`) to avoid hammering anti-bot endpoints.
 * - Cooperative cancellation via [suspendCancellableCoroutine] cancels in-flight OkHttp calls immediately.
 */
class CnHttpClient(
    val cookieJar: DomainCookieJar = DomainCookieJar(),
    connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    readTimeoutMs: Long = DEFAULT_READ_TIMEOUT_MS,
    callTimeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS,
    baseClient: OkHttpClient? = null
) {
    private val client: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
        .writeTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
        .proxy(Proxy.NO_PROXY)
        .cookieJar(cookieJar)
        .retryOnConnectionFailure(false)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val noRedirectClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun clearCookies() {
        cookieJar.clearAll()
    }

    fun buildRequest(
        url: String,
        extraHeaders: Map<String, String> = emptyMap(),
        acceptJson: Boolean = false
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header(
                "Accept",
                if (acceptJson) ACCEPT_JSON else ACCEPT_HTML
            )
            .header("Accept-Language", ACCEPT_LANGUAGE_ZH)
            .header("Cache-Control", "no-cache")

        extraHeaders.forEach { (name, value) ->
            builder.header(name, value)
        }
        return builder.build()
    }

    suspend fun get(
        url: String,
        extraHeaders: Map<String, String> = emptyMap(),
        acceptJson: Boolean = false,
        followRedirects: Boolean = true,
        maxBodyBytes: Int = DEFAULT_MAX_BODY_BYTES
    ): CnHttpResponse {
        val request = buildRequest(url, extraHeaders, acceptJson)
        val activeClient = if (followRedirects) client else noRedirectClient
        return execute(activeClient, request, maxBodyBytes)
    }

    private suspend fun execute(
        activeClient: OkHttpClient,
        request: Request,
        maxBodyBytes: Int
    ): CnHttpResponse = suspendCancellableCoroutine { cont ->
        val call = activeClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val result = response.use { res ->
                        val bodyText = readBoundedUtf8(res, maxBodyBytes)
                        CnHttpResponse(
                            statusCode = res.code,
                            finalUrl = res.request.url.toString(),
                            locationHeader = res.header("Location"),
                            retryAfterHeader = res.header("Retry-After"),
                            body = bodyText
                        )
                    }
                    if (cont.isActive) {
                        cont.resume(result)
                    }
                } catch (t: Throwable) {
                    if (cont.isActive) {
                        cont.resumeWithException(t)
                    }
                }
            }
        })
    }

    private fun readBoundedUtf8(response: Response, maxBodyBytes: Int): String {
        val source = response.body?.source() ?: return ""
        val cap = maxBodyBytes.coerceAtLeast(1).toLong()
        val buffer = Buffer()
        var total = 0L
        while (total < cap) {
            val read = source.read(buffer, minOf(8192L, cap - total))
            if (read == -1L) break
            total += read
        }
        return buffer.readUtf8()
    }

    companion object {
        const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val ACCEPT_HTML =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        const val ACCEPT_JSON = "application/json, text/plain, */*"
        const val ACCEPT_LANGUAGE_ZH = "zh-CN,zh;q=0.9,en;q=0.8"

        const val DEFAULT_CONNECT_TIMEOUT_MS = 3_000L
        const val DEFAULT_READ_TIMEOUT_MS = 4_000L
        const val DEFAULT_CALL_TIMEOUT_MS = 4_500L
        const val DEFAULT_MAX_BODY_BYTES = 512 * 1024
    }
}
