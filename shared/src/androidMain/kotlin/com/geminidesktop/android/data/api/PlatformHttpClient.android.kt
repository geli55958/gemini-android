package com.geminidesktop.android.data.api

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.net.Proxy
import java.util.concurrent.TimeUnit

actual fun createPlatformHttpClient(
    connectTimeoutMs: Long,
    readTimeoutMs: Long,
    writeTimeoutMs: Long,
    callTimeoutMs: Long?,
    followRedirects: Boolean,
    bypassProxy: Boolean,
    engineOverride: HttpClientEngine?,
    block: HttpClientConfig<*>.() -> Unit
): HttpClient {
    if (engineOverride != null) {
        return HttpClient(engineOverride) {
            this.followRedirects = followRedirects
            expectSuccess = false
            block()
        }
    }
    return HttpClient(OkHttp) {
        this.followRedirects = followRedirects
        expectSuccess = false
        engine {
            config {
                connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                writeTimeout(writeTimeoutMs, TimeUnit.MILLISECONDS)
                if (callTimeoutMs != null) {
                    callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
                }
                followRedirects(followRedirects)
                followSslRedirects(followRedirects)
                if (bypassProxy) {
                    proxy(Proxy.NO_PROXY)
                    retryOnConnectionFailure(false)
                }
            }
        }
        block()
    }
}
