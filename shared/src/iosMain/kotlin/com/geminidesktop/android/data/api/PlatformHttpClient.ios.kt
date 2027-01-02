package com.geminidesktop.android.data.api

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin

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
    return HttpClient(Darwin) {
        this.followRedirects = followRedirects
        expectSuccess = false
        engine {
            configureRequest {
                setAllowsCellularAccess(true)
                val reqTimeoutSec = if (readTimeoutMs > 0L) {
                    (readTimeoutMs / 1000.0).coerceAtLeast(1.0)
                } else {
                    600.0
                }
                setTimeoutInterval(reqTimeoutSec)
            }
            configureSession {
                if (bypassProxy) {
                    connectionProxyDictionary = emptyMap<Any?, Any>()
                }
                if (callTimeoutMs != null && callTimeoutMs > 0L) {
                    timeoutIntervalForResource = (callTimeoutMs / 1000.0).coerceAtLeast(1.0)
                }
            }
        }
        block()
    }
}
