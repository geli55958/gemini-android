package com.geminidesktop.android.data.api

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine

/**
 * Creates a platform-configured Ktor [HttpClient] (OkHttp on Android, Darwin on iOS).
 *
 * When [readTimeoutMs] == 0, the engine allows long-lived SSE streaming responses without
 * premature read timeouts. When [bypassProxy] is true, system HTTP proxies are bypassed
 * (used by domestic blindspot search engines).
 */
expect fun createPlatformHttpClient(
    connectTimeoutMs: Long = 30_000L,
    readTimeoutMs: Long = 0L,
    writeTimeoutMs: Long = 60_000L,
    callTimeoutMs: Long? = null,
    followRedirects: Boolean = true,
    bypassProxy: Boolean = false,
    engineOverride: HttpClientEngine? = null,
    block: HttpClientConfig<*>.() -> Unit = {}
): HttpClient
