package com.geminidesktop.android.data.search.cn

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CnHttpClientTest {

    @Test
    fun buildsAntiRiskDesktopHeadersAndRespectsExtraHeaders() {
        val client = CnHttpClient()
        val htmlHeaders = client.buildHeaders()
        assertEquals(CnHttpClient.DESKTOP_CHROME_UA, htmlHeaders[HttpHeaders.UserAgent])
        assertEquals(CnHttpClient.ACCEPT_HTML, htmlHeaders[HttpHeaders.Accept])
        assertEquals(CnHttpClient.ACCEPT_LANGUAGE_ZH, htmlHeaders[HttpHeaders.AcceptLanguage])
        assertEquals("no-cache", htmlHeaders[HttpHeaders.CacheControl])

        val jsonHeaders = client.buildHeaders(
            extraHeaders = mapOf("Referer" to "https://www.bilibili.com"),
            acceptJson = true
        )
        assertEquals(CnHttpClient.ACCEPT_JSON, jsonHeaders[HttpHeaders.Accept])
        assertEquals("https://www.bilibili.com", jsonHeaders["Referer"])
    }

    @Test
    fun getCapturesStatusHeadersCookiesAndEnforcesMaxBodyBytes() = runTest {
        val capturedCookies = mutableListOf<String?>()
        val engine = MockEngine { request ->
            capturedCookies.add(request.headers[HttpHeaders.Cookie])
            val body = "A".repeat(2048)
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("text/html; charset=utf-8"),
                    HttpHeaders.SetCookie to listOf("SNUID=XYZ999; Path=/"),
                    HttpHeaders.RetryAfter to listOf("90")
                )
            )
        }

        val http = CnHttpClient(engineOverride = engine)

        val first = http.get("http://127.0.0.1:8080/step1", maxBodyBytes = 128)
        assertEquals(200, first.statusCode)
        assertEquals("90", first.retryAfterHeader)
        assertEquals(128, first.body.length)
        assertNull(capturedCookies[0])

        val second = http.get("http://127.0.0.1:8080/step2", maxBodyBytes = 64)
        assertEquals(64, second.body.length)
        assertEquals("SNUID=XYZ999", capturedCookies[1])

        http.get("http://localhost:8080/step3", maxBodyBytes = 64)
        assertNull(capturedCookies[2])
    }

    @Test
    fun noRedirectModePreservesLocationWithoutFollowing() = runTest {
        val engine = MockEngine { _ ->
            respond(
                content = "",
                status = HttpStatusCode.Found,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("text/html"),
                    HttpHeaders.Location to listOf("https://weixin.sogou.com/antispider/?from=test")
                )
            )
        }

        val http = CnHttpClient(engineOverride = engine)
        val res = http.get("https://wx.sogou.com/link?url=abc", followRedirects = false)
        assertEquals(302, res.statusCode)
        assertEquals("https://weixin.sogou.com/antispider/?from=test", res.locationHeader)
    }

    @Test
    fun cancellingCoroutineCancelsUnderlyingKtorRequest() = runTest {
        withContext(Dispatchers.Default) {
            val started = CompletableDeferred<Unit>()
            var requestCanceled = false

            val engine = MockEngine { _ ->
                started.complete(Unit)
                try {
                    delay(10_000L)
                } catch (e: CancellationException) {
                    requestCanceled = true
                    throw e
                }
                respond(content = "late", status = HttpStatusCode.OK)
            }

            val http = CnHttpClient(engineOverride = engine)
            val job = async {
                http.get("https://cn.bing.com/search?q=slow")
            }

            started.await()
            job.cancel()
            var threwCancellation = false
            try {
                job.await()
            } catch (_: CancellationException) {
                threwCancellation = true
            }
            assertTrue(threwCancellation)
            delay(50L)
            assertTrue(requestCanceled)
            assertNotNull(http.cookieJar)
        }
    }
}
