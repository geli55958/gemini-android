package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.data.api.createPlatformHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable
import okio.Buffer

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
 * Dedicated KMP anti-risk HTTP client for domestic blindspot search engines backed by Ktor.
 *
 * Kept strictly separate from `GeminiClient` / `OpenAIClient`:
 * - Short connect/read/call timeouts so pre-search never stalls TTFT.
 * - Bypasses HTTP system proxies on both Android (OkHttp `Proxy.NO_PROXY`) and iOS (Darwin empty proxy dictionary).
 * - Uses [DomainCookieJar] so each engine's guest cookies stay isolated by domain group.
 * - Reads bounded UTF-8 response bodies via streaming [ByteReadChannel].
 */
class CnHttpClient(
    val cookieJar: DomainCookieJar = DomainCookieJar(),
    connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    readTimeoutMs: Long = DEFAULT_READ_TIMEOUT_MS,
    callTimeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS,
    engineOverride: HttpClientEngine? = null
) {
    private val client: HttpClient = createPlatformHttpClient(
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs,
        writeTimeoutMs = connectTimeoutMs,
        callTimeoutMs = callTimeoutMs,
        followRedirects = true,
        bypassProxy = true,
        engineOverride = engineOverride
    ) {
        install(HttpCookies) {
            storage = cookieJar
        }
    }

    private val noRedirectClient: HttpClient = createPlatformHttpClient(
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs,
        writeTimeoutMs = connectTimeoutMs,
        callTimeoutMs = callTimeoutMs,
        followRedirects = false,
        bypassProxy = true,
        engineOverride = engineOverride
    ) {
        install(HttpCookies) {
            storage = cookieJar
        }
    }

    fun clearCookies() {
        cookieJar.clearAll()
    }

    fun buildHeaders(
        extraHeaders: Map<String, String> = emptyMap(),
        acceptJson: Boolean = false
    ): Map<String, String> = buildMap {
        put(HttpHeaders.UserAgent, DESKTOP_CHROME_UA)
        put(HttpHeaders.Accept, if (acceptJson) ACCEPT_JSON else ACCEPT_HTML)
        put(HttpHeaders.AcceptLanguage, ACCEPT_LANGUAGE_ZH)
        put(HttpHeaders.CacheControl, "no-cache")
        extraHeaders.forEach { (k, v) -> put(k, v) }
    }

    suspend fun get(
        url: String,
        extraHeaders: Map<String, String> = emptyMap(),
        acceptJson: Boolean = false,
        followRedirects: Boolean = true,
        maxBodyBytes: Int = DEFAULT_MAX_BODY_BYTES
    ): CnHttpResponse {
        val activeClient = if (followRedirects) client else noRedirectClient
        val headers = buildHeaders(extraHeaders, acceptJson)
        return activeClient.prepareGet(url) {
            headers.forEach { (name, value) ->
                header(name, value)
            }
        }.execute { response ->
            val bodyText = readBoundedUtf8(response.bodyAsChannel(), maxBodyBytes)
            CnHttpResponse(
                statusCode = response.status.value,
                finalUrl = response.request.url.toString(),
                locationHeader = response.headers[HttpHeaders.Location],
                retryAfterHeader = response.headers[HttpHeaders.RetryAfter],
                body = bodyText
            )
        }
    }

    private suspend fun readBoundedUtf8(
        channel: io.ktor.utils.io.ByteReadChannel,
        maxBodyBytes: Int
    ): String {
        val cap = maxBodyBytes.coerceAtLeast(1)
        val buffer = Buffer()
        val chunk = ByteArray(8192)
        var total = 0
        while (total < cap && !channel.isClosedForRead) {
            val toRead = minOf(chunk.size, cap - total)
            val read = channel.readAvailable(chunk, 0, toRead)
            if (read <= 0) break
            buffer.write(chunk, 0, read)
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
