package com.geminidesktop.android

import com.geminidesktop.android.data.api.GeminiChatRequest
import com.geminidesktop.android.data.api.GeminiChatTurn
import com.geminidesktop.android.data.api.GeminiClient
import com.geminidesktop.android.data.api.GeminiFilesApi
import com.geminidesktop.android.data.api.OpenAIClient
import com.geminidesktop.android.data.api.OpenAiStreamRequest
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.StreamChunkEvent
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.protocol.ResolvedBranchItem
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ApiClientsTest {

    private data class MockRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String
    )

    private data class MockResponse(
        val statusCode: Int,
        val contentType: String = "application/json",
        val headers: Map<String, String> = emptyMap(),
        val body: ByteArray = ByteArray(0)
    )

    /**
     * Lightweight pure-JDK ServerSocket HTTP/1.1 mock server (zero external deps,
     * works cleanly on Android's android.jar unit test bootclasspath).
     */
    private class LocalHttpMockServer {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        private val executor = Executors.newCachedThreadPool()
        private val routes = ConcurrentHashMap<String, (MockRequest) -> MockResponse>()

        val port: Int get() = serverSocket.localPort
        val baseUrl: String get() = "http://127.0.0.1:$port"

        fun route(pathPrefix: String, handler: (MockRequest) -> MockResponse) {
            routes[pathPrefix] = handler
        }

        fun start() {
            executor.execute {
                while (running.get()) {
                    val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                    executor.execute { handle(socket) }
                }
            }
        }

        fun stop() {
            running.set(false)
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }

        private fun handle(socket: Socket) {
            socket.use { s ->
                val input = BufferedInputStream(s.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val fullPath = parts[1]
                val pathOnly = fullPath.substringBefore('?')

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                    }
                }

                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val bodyBytes = if (contentLength > 0) {
                    val buf = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(buf, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    buf
                } else {
                    ByteArray(0)
                }

                val req = MockRequest(
                    method = method,
                    path = pathOnly,
                    headers = headers,
                    body = String(bodyBytes, StandardCharsets.UTF_8)
                )

                val handler = routes[pathOnly]
                    ?: routes.entries.firstOrNull { pathOnly.startsWith(it.key) }?.value
                val resp = handler?.invoke(req) ?: MockResponse(404, body = """{"error":"not found"}""".toByteArray())

                val out = s.getOutputStream()
                val sb = StringBuilder()
                sb.append("HTTP/1.1 ${resp.statusCode} OK\r\n")
                sb.append("Content-Type: ${resp.contentType}\r\n")
                sb.append("Content-Length: ${resp.body.size}\r\n")
                sb.append("Connection: close\r\n")
                for ((k, v) in resp.headers) {
                    sb.append("$k: $v\r\n")
                }
                sb.append("\r\n")
                out.write(sb.toString().toByteArray(StandardCharsets.ISO_8859_1))
                out.write(resp.body)
                out.flush()
            }
        }

        private fun readLine(input: BufferedInputStream): String? {
            val baos = ByteArrayOutputStream()
            var prev = -1
            while (true) {
                val b = input.read()
                if (b == -1) {
                    return if (baos.size() == 0) null else baos.toString(StandardCharsets.ISO_8859_1.name())
                }
                if (b == '\n'.code) {
                    val bytes = baos.toByteArray()
                    val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                    return String(bytes, 0, len, StandardCharsets.ISO_8859_1)
                }
                baos.write(b)
                prev = b
            }
        }
    }

    private lateinit var server: LocalHttpMockServer
    private val httpClient = OkHttpClient()
    private val geminiClient = GeminiClient(httpClient, GeminiFilesApi(httpClient))
    private val openAiClient = OpenAIClient(httpClient)

    @Before
    fun setUp() {
        server = LocalHttpMockServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun geminiClient_streamsThinkingAndTextAndHandles400ThinkingFallback() = runTest {
        val callCount = AtomicInteger(0)
        server.route("/v1beta/models/gemini-2.5-flash:streamGenerateContent") { req ->
            val n = callCount.incrementAndGet()
            if (n == 1 && req.body.contains("thinkingConfig")) {
                MockResponse(
                    statusCode = 400,
                    body = """{"error":{"code":400,"message":"thinkingConfig is not supported"}}""".toByteArray()
                )
            } else {
                val sse = buildString {
                    append("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Let me think\",\"thought\":true}]}}]}\n\n")
                    append("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Final answer\"}]}}],\"usageMetadata\":{\"promptTokenCount\":10,\"candidatesTokenCount\":5,\"totalTokenCount\":15}}\n\n")
                }.toByteArray()
                MockResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
            }
        }

        val events = geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-1",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-2.5-flash",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.MEDIUM
            )
        ).toList()

        assertEquals(2, callCount.get())
        assertTrue(events.filterIsInstance<StreamChunkEvent.ThinkingDelta>().any { it.delta == "Let me think" })
        assertTrue(events.filterIsInstance<StreamChunkEvent.TextDelta>().any { it.delta == "Final answer" })
        assertTrue(events.filterIsInstance<StreamChunkEvent.Usage>().any { it.usage.totalTokens == 15 })
        assertTrue(events.filterIsInstance<StreamChunkEvent.Done>().isNotEmpty())
    }

    @Test
    fun geminiClient_gemini4UsesThinkingLevelXHighCoercionAndOmitsSamplingParams() = runTest {
        val capturedBodies = mutableMapOf<String, String>()
        val models = listOf("gemini-4-neon", "gemini-4-hydrogen", "gemini-4-carbon", "gemini-4-argon")
        models.forEach { modelId ->
            server.route("/v1beta/models/$modelId:streamGenerateContent") { req ->
                capturedBodies[modelId] = req.body
                val sse = "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}\n\n".toByteArray()
                MockResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
            }
        }

        // Neon + XHIGH -> sends thinkingLevel XHIGH, no thinkingBudget, no temperature/topP
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-neon",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-4-neon",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                temperature = 0.7,
                topP = 0.95,
                maxOutputTokens = 8192,
                thinkingMode = ThinkingMode.XHIGH
            )
        ).toList()

        val neonBody = capturedBodies["gemini-4-neon"].orEmpty()
        assertTrue(neonBody.contains("\"thinkingLevel\":\"XHIGH\""))
        assertTrue(neonBody.contains("\"includeThoughts\":true"))
        assertFalse(neonBody.contains("thinkingBudget"))
        assertFalse(neonBody.contains("\"temperature\""))
        assertFalse(neonBody.contains("\"topP\""))

        // Hydrogen + XHIGH -> sends thinkingLevel XHIGH
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-hydrogen",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-4-hydrogen",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.XHIGH
            )
        ).toList()
        assertTrue(capturedBodies["gemini-4-hydrogen"].orEmpty().contains("\"thinkingLevel\":\"XHIGH\""))

        // Carbon + XHIGH -> coerces to HIGH (never sends XHIGH)
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-carbon",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-4-carbon",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.XHIGH
            )
        ).toList()
        val carbonBody = capturedBodies["gemini-4-carbon"].orEmpty()
        assertTrue(carbonBody.contains("\"thinkingLevel\":\"HIGH\""))
        assertFalse(carbonBody.contains("\"XHIGH\""))

        // Argon + LOW -> sends thinkingLevel LOW
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-argon",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-4-argon",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.LOW
            )
        ).toList()
        assertTrue(capturedBodies["gemini-4-argon"].orEmpty().contains("\"thinkingLevel\":\"LOW\""))
    }

    @Test
    fun geminiClient_generateNonStreamingUsesLowThinkingLevelForGemini4() = runTest {
        var capturedBody = ""
        server.route("/v1beta/models/gemini-4-neon:generateContent") { req ->
            capturedBody = req.body
            MockResponse(
                statusCode = 200,
                body = """{"candidates":[{"content":{"parts":[{"text":"Short Title"}]}}]}""".toByteArray()
            )
        }

        val title = geminiClient.generateNonStreaming(
            baseUrl = server.baseUrl,
            apiKey = "test-key",
            modelId = "gemini-4-neon",
            prompt = "Summarize",
            temperature = 0.2,
            maxOutputTokens = 48
        )
        assertEquals("Short Title", title)
        assertTrue(capturedBody.contains("\"thinkingLevel\":\"LOW\""))
        assertFalse(capturedBody.contains("includeThoughts"))
        assertFalse(capturedBody.contains("\"temperature\""))
        assertTrue(capturedBody.contains("\"maxOutputTokens\":256"))
    }

    @Test
    fun geminiClient_inferModelCapabilitiesRecognizesGemini4() {
        val caps = GeminiClient.inferModelCapabilities("gemini-4-neon")
        assertTrue(caps.thinking)
        assertTrue(caps.vision)
        assertTrue(caps.pdfNative)
        assertTrue(caps.audioNative)
        assertTrue(caps.videoNative)
    }

    @Test
    fun geminiClient_listModelsTestConnectionAndErrorCodes() = runTest {
        server.route("/v1beta/models") { req ->
            when (req.headers["x-goog-api-key"]) {
                "bad-key" -> MockResponse(401, body = """{"error":{"code":401,"message":"Invalid API key"}}""".toByteArray())
                "rate-limit" -> MockResponse(429, body = """{"error":{"code":429,"message":"Quota exceeded"}}""".toByteArray())
                else -> MockResponse(
                    200,
                    body = """{"models":[{"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","supportedGenerationMethods":["generateContent"]}]}""".toByteArray()
                )
            }
        }

        val models = geminiClient.listModels(server.baseUrl, "good-key")
        assertEquals(1, models.size)
        assertEquals("gemini-2.5-flash", models[0].id)

        val okConn = geminiClient.testConnection(server.baseUrl, "good-key")
        assertTrue(okConn.ok)
        assertEquals(1, okConn.modelCount)

        val authErr = geminiClient.testConnection(server.baseUrl, "bad-key")
        assertFalse(authErr.ok)
        assertEquals("PROVIDER_AUTH_ERROR", authErr.errorCode)

        val rateErr = geminiClient.testConnection(server.baseUrl, "rate-limit")
        assertFalse(rateErr.ok)
        assertEquals("PROVIDER_RATE_LIMIT", rateErr.errorCode)
    }

    @Test
    fun geminiFilesApi_resumableUploadAndActivePoll() = runTest {
        val pollCount = AtomicInteger(0)
        server.route("/upload/v1beta/files") {
            MockResponse(
                statusCode = 200,
                headers = mapOf("X-Goog-Upload-URL" to "${server.baseUrl}/upload-session/abc")
            )
        }
        server.route("/upload-session/abc") {
            MockResponse(
                statusCode = 200,
                body = """{"file":{"name":"files/test123","uri":"https://generativelanguage.googleapis.com/v1beta/files/test123","mimeType":"application/pdf","state":"PROCESSING"}}""".toByteArray()
            )
        }
        server.route("/v1beta/files/test123") {
            val state = if (pollCount.incrementAndGet() >= 2) "ACTIVE" else "PROCESSING"
            MockResponse(
                statusCode = 200,
                body = """{"name":"files/test123","uri":"https://generativelanguage.googleapis.com/v1beta/files/test123","mimeType":"application/pdf","state":"$state"}""".toByteArray()
            )
        }

        val api = GeminiFilesApi(httpClient)
        val ref = api.uploadBytes(
            providerId = "p1",
            baseUrl = server.baseUrl,
            apiKey = "test-key",
            bytes = "PDF_DATA".toByteArray(),
            mimeType = "application/pdf",
            displayName = "doc.pdf"
        )
        assertEquals("files/test123", ref.fileName)
        assertTrue(pollCount.get() >= 2)
    }

    @Test
    fun openAiClient_streamsReasoningContentAndThinkTagsAndKeylessOllama() = runTest {
        var receivedAuthHeader: String? = "UNSET"
        server.route("/v1/chat/completions") { req ->
            receivedAuthHeader = req.headers["authorization"]
            when (receivedAuthHeader) {
                "Bearer bad-key" -> MockResponse(401, body = """{"error":{"message":"Unauthorized"}}""".toByteArray())
                "Bearer rate-key" -> MockResponse(429, body = """{"error":{"message":"Rate limit"}}""".toByteArray())
                else -> {
                    val sse = buildString {
                        append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Step 1\"}}]}\n\n")
                        append("data: {\"choices\":[{\"delta\":{\"content\":\"<think>Step 2</think>Hello Ollama\"}}]}\n\n")
                        append("data: [DONE]\n\n")
                    }.toByteArray()
                    MockResponse(200, contentType = "text/event-stream", body = sse)
                }
            }
        }

        val ver = MessageVersion(id = "v1", content = "Hi", createdAt = 1L, updatedAt = 1L)
        val item = ResolvedBranchItem(
            message = Message(id = "m1", conversationId = "c1", role = MessageRole.USER, versions = listOf(ver), createdAt = 1L),
            activeVersion = ver,
            versionIndex = 0,
            versionCount = 1
        )

        // Keyless Ollama request
        val okEvents = openAiClient.streamChat(
            OpenAiStreamRequest(
                requestId = "oa-1",
                baseUrl = server.baseUrl,
                apiKey = null,
                modelId = "llama3",
                branchItems = listOf(item)
            )
        ).toList()

        assertEquals(null, receivedAuthHeader)
        val thinking = okEvents.filterIsInstance<StreamChunkEvent.ThinkingDelta>().joinToString("") { it.delta }
        val text = okEvents.filterIsInstance<StreamChunkEvent.TextDelta>().joinToString("") { it.delta }
        assertEquals("Step 1Step 2", thinking)
        assertEquals("Hello Ollama", text)

        // 401 & 429 error mapping
        val err401 = openAiClient.streamChat(
            OpenAiStreamRequest(
                requestId = "oa-401",
                baseUrl = server.baseUrl,
                apiKey = "bad-key",
                modelId = "gpt-4o",
                branchItems = listOf(item)
            )
        ).toList().filterIsInstance<StreamChunkEvent.Error>().first()
        assertEquals(401, err401.statusCode)

        val err429 = openAiClient.streamChat(
            OpenAiStreamRequest(
                requestId = "oa-429",
                baseUrl = server.baseUrl,
                apiKey = "rate-key",
                modelId = "gpt-4o",
                branchItems = listOf(item)
            )
        ).toList().filterIsInstance<StreamChunkEvent.Error>().first()
        assertEquals(429, err429.statusCode)
    }

    @Test
    fun geminiClient_supportsHeliumMinimalXHighAndNoneHandling() = runTest {
        val capturedBodies = mutableMapOf<String, String>()
        listOf("gemini-4-helium", "gemini-2.5-flash", "gemini-2.0-flash").forEach { modelId ->
            server.route("/v1beta/models/$modelId:streamGenerateContent") { req ->
                capturedBodies[modelId] = req.body
                val sse = "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}\n\n".toByteArray()
                MockResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
            }
        }

        // Helium + MINIMAL -> sends thinkingLevel MINIMAL and omits sampling params
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-helium-min",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-4-helium",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                temperature = 0.7,
                topP = 0.95,
                thinkingMode = ThinkingMode.MINIMAL
            )
        ).toList()
        val heliumMinBody = capturedBodies["gemini-4-helium"].orEmpty()
        assertTrue(heliumMinBody.contains("\"thinkingLevel\":\"MINIMAL\""))
        assertTrue(heliumMinBody.contains("\"includeThoughts\":true"))
        assertFalse(heliumMinBody.contains("\"temperature\""))
        assertFalse(heliumMinBody.contains("\"topP\""))

        // Helium + XHIGH -> sends thinkingLevel XHIGH
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-helium-xhigh",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-4-helium",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.XHIGH
            )
        ).toList()
        assertTrue(capturedBodies["gemini-4-helium"].orEmpty().contains("\"thinkingLevel\":\"XHIGH\""))

        // Gemini 2.5 Flash + NONE -> sends thinkingBudget 0 and omits includeThoughts
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-25flash-none",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-2.5-flash",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.NONE
            )
        ).toList()
        val flash25Body = capturedBodies["gemini-2.5-flash"].orEmpty()
        assertTrue(flash25Body.contains("\"thinkingBudget\":0"))
        assertFalse(flash25Body.contains("includeThoughts"))

        // Gemini 2.0 Flash + HIGH -> coerces to NONE and omits thinkingConfig
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-20flash-high",
                providerId = "p1",
                baseUrl = server.baseUrl,
                apiKey = "test-key",
                modelId = "gemini-2.0-flash",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.HIGH
            )
        ).toList()
        assertFalse(capturedBodies["gemini-2.0-flash"].orEmpty().contains("thinkingConfig"))
    }

    @Test
    fun openAiClient_mapsReasoningEffortForMiniMaxDeepSeekAndNonReasoningModels() = runTest {
        val capturedBodies = mutableListOf<String>()
        server.route("/v1/chat/completions") { req ->
            capturedBodies += req.body
            val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"OK\"}}]}\n\ndata: [DONE]\n\n".toByteArray()
            MockResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
        }

        val ver = MessageVersion(id = "v1", content = "Hi", createdAt = 1L, updatedAt = 1L)
        val item = ResolvedBranchItem(
            message = Message(id = "m1", conversationId = "c1", role = MessageRole.USER, versions = listOf(ver), createdAt = 1L),
            activeVersion = ver,
            versionIndex = 0,
            versionCount = 1
        )

        suspend fun send(modelId: String, mode: ThinkingMode): String {
            capturedBodies.clear()
            openAiClient.streamChat(
                OpenAiStreamRequest(
                    requestId = "oa-$modelId-${mode.wireValue}",
                    baseUrl = server.baseUrl,
                    apiKey = "test-key",
                    modelId = modelId,
                    branchItems = listOf(item),
                    thinkingMode = mode
                )
            ).toList()
            return capturedBodies.lastOrNull().orEmpty()
        }

        assertTrue(send("MiniMax-M4", ThinkingMode.XHIGH).contains("\"reasoning_effort\":\"xhigh\""))
        assertTrue(send("MiniMax-M4", ThinkingMode.MAX).contains("\"reasoning_effort\":\"max\""))

        assertTrue(send("deepseek-v4-pro", ThinkingMode.HIGH).contains("\"reasoning_effort\":\"high\""))
        assertTrue(send("deepseek-v4-pro", ThinkingMode.MAX).contains("\"reasoning_effort\":\"max\""))
        assertTrue(send("deepseek-v4-pro", ThinkingMode.NONE).contains("\"reasoning_effort\":\"none\""))
        assertTrue(send("deepseek-v4-pro", ThinkingMode.XHIGH).contains("\"reasoning_effort\":\"high\""))
        assertTrue(send("deepseek-v4-pro", ThinkingMode.MEDIUM).contains("\"reasoning_effort\":\"high\""))

        assertFalse(send("gpt-4o", ThinkingMode.HIGH).contains("reasoning_effort"))
    }
}
