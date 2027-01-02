package com.geminidesktop.android.data.update

import com.geminidesktop.android.domain.update.UpdateHttpClient
import com.geminidesktop.android.domain.update.UpdateHttpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Android/OkHttp implementation of [UpdateHttpClient] for anonymous GitHub Releases API requests.
 */
class OkHttpUpdateHttpClient(
    baseClient: OkHttpClient
) : UpdateHttpClient {

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override suspend fun get(url: String, headers: Map<String, String>): UpdateHttpResponse =
        withContext(Dispatchers.IO) {
            val reqBuilder = Request.Builder()
                .url(url)
                .get()
            for ((k, v) in headers) {
                reqBuilder.header(k, v)
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val bodyString = if (resp.code == 304) "" else resp.body?.string().orEmpty()
                val etag = resp.header("ETag")?.trim()?.takeIf { it.isNotEmpty() }
                val remaining = resp.header("X-RateLimit-Remaining")?.trim()?.toIntOrNull()
                UpdateHttpResponse(
                    statusCode = resp.code,
                    body = bodyString,
                    etag = etag,
                    rateLimitRemaining = remaining,
                    errorMessage = if (resp.isSuccessful || resp.code == 304) null else resp.message
                )
            }
        }
}
