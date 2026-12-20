package com.geminidesktop.android.data.search.cn

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class CnHttpClientTest {

    @Test
    fun buildsAntiRiskDesktopHeadersAndRespectsExtraHeaders() {
        val client = CnHttpClient()
        val htmlReq = client.buildRequest("https://cn.bing.com/search?q=test")
        assertEquals(CnHttpClient.DESKTOP_CHROME_UA, htmlReq.header("User-Agent"))
        assertEquals(CnHttpClient.ACCEPT_HTML, htmlReq.header("Accept"))
        assertEquals(CnHttpClient.ACCEPT_LANGUAGE_ZH, htmlReq.header("Accept-Language"))
        assertEquals("no-cache", htmlReq.header("Cache-Control"))

        val jsonReq = client.buildRequest(
            url = "https://api.bilibili.com/x/web-interface/search/all/v2?keyword=test",
            extraHeaders = mapOf("Referer" to "https://www.bilibili.com"),
            acceptJson = true
        )
        assertEquals(CnHttpClient.ACCEPT_JSON, jsonReq.header("Accept"))
        assertEquals("https://www.bilibili.com", jsonReq.header("Referer"))
    }

    @Test
    fun getCapturesStatusHeadersCookiesAndEnforcesMaxBodyBytes() = runBlocking {
        val capturedCookies = CopyOnWriteArrayList<String?>()
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            try {
                repeat(3) {
                    server.accept().use { socket ->
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        var cookieHeader: String? = null
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Cookie:", ignoreCase = true)) {
                                cookieHeader = line.substringAfter(':').trim()
                            }
                        }
                        capturedCookies.add(cookieHeader)
                        val body = "A".repeat(2048)
                        val rawResponse = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: text/html; charset=utf-8\r\n")
                            append("Content-Length: ").append(body.length).append("\r\n")
                            append("Set-Cookie: SNUID=XYZ999; Path=/\r\n")
                            append("Retry-After: 90\r\n")
                            append("Connection: close\r\n\r\n")
                            append(body)
                        }
                        socket.getOutputStream().write(rawResponse.toByteArray(Charsets.UTF_8))
                        socket.getOutputStream().flush()
                    }
                }
            } catch (_: IOException) {
                // Socket closed on shutdown
            }
        }

        try {
            val port = server.localPort
            val http = CnHttpClient()

            val first = http.get("http://127.0.0.1:$port/step1", maxBodyBytes = 128)
            assertEquals(200, first.statusCode)
            assertEquals("90", first.retryAfterHeader)
            assertEquals(128, first.body.length)
            assertNull(capturedCookies[0])

            val second = http.get("http://127.0.0.1:$port/step2", maxBodyBytes = 64)
            assertEquals(64, second.body.length)
            assertEquals("SNUID=XYZ999", capturedCookies[1])

            http.get("http://localhost:$port/step3", maxBodyBytes = 64)
            assertNull(capturedCookies[2])
        } finally {
            server.close()
            serverThread.join(1_000)
        }
    }

    @Test
    fun noRedirectModePreservesLocationWithoutFollowing() = runBlocking {
        val mockBase = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .header("Location", "https://weixin.sogou.com/antispider/?from=test")
                    .body("".toResponseBody("text/html".toMediaType()))
                    .build()
            })
            .build()

        val http = CnHttpClient(baseClient = mockBase)
        val res = http.get("https://wx.sogou.com/link?url=abc", followRedirects = false)
        assertEquals(302, res.statusCode)
        assertEquals("https://weixin.sogou.com/antispider/?from=test", res.locationHeader)
    }

    @Test
    fun cancellingCoroutineCancelsUnderlyingOkHttpCall() = runBlocking {
        val started = CountDownLatch(1)
        val callCanceled = AtomicBoolean(false)

        val mockBase = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                started.countDown()
                val deadline = System.currentTimeMillis() + 5_000L
                while (System.currentTimeMillis() < deadline) {
                    if (chain.call().isCanceled()) {
                        callCanceled.set(true)
                        throw IOException("Canceled")
                    }
                    Thread.sleep(15)
                }
                throw IOException("Timeout waiting for cancel")
            })
            .build()

        val http = CnHttpClient(baseClient = mockBase)
        val job = async(Dispatchers.IO) {
            http.get("https://cn.bing.com/search?q=slow")
        }

        assertTrue(started.await(2, TimeUnit.SECONDS))
        job.cancel()
        var threwCancellation = false
        try {
            job.await()
        } catch (_: CancellationException) {
            threwCancellation = true
        }
        assertTrue(threwCancellation)
        delay(60)
        assertTrue(callCanceled.get())
        assertNotNull(http.cookieJar)
    }
}
