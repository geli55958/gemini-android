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
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiClientsTest {

    private data class MockRouteResponse(
        val statusCode: Int,
        val contentType: String = "application/json",
        val headers: Map<String, String> = emptyMap(),
        val body: String = ""
    )

    private fun HttpRequestData.bodyText(): String = when (val b = body) {
        is OutgoingContent.ByteArrayContent -> b.bytes().decodeToString()
        else -> ""
    }

    private fun clientForRoutes(
        routes: Map<String, (HttpRequestData) -> MockRouteResponse>
    ): HttpClient {
        val engine = MockEngine { req ->
            val path = req.url.encodedPath
            val handler = routes[path]
                ?: routes.entries.firstOrNull { path.startsWith(it.key) }?.value
            val resp = handler?.invoke(req)
                ?: MockRouteResponse(404, body = """{"error":"not found"}""")
            val hdrs = buildList {
                add(HttpHeaders.ContentType to listOf(resp.contentType))
                resp.headers.forEach { (k, v) -> add(k to listOf(v)) }
            }
            respond(
                content = resp.body,
                status = HttpStatusCode.fromValue(resp.statusCode),
                headers = headersOf(*hdrs.toTypedArray())
            )
        }
        return HttpClient(engine) { expectSuccess = false }
    }

    private val baseUrl = "https://mock.api.local"

    @Test
    fun geminiClient_streamsThinkingAndTextAndHandles400ThinkingFallback() = runTest {
        var callCount = 0
        val http = clientForRoutes(
            mapOf(
                "/v1beta/models/gemini-2.5-flash:streamGenerateContent" to { req ->
                    callCount++
                    if (callCount == 1 && req.bodyText().contains("thinkingConfig")) {
                        MockRouteResponse(
                            statusCode = 400,
                            body = """{"error":{"code":400,"message":"thinkingConfig is not supported"}}"""
                        )
                    } else {
                        val sse = buildString {
                            append("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Let me think\",\"thought\":true}]}}]}\n\n")
                            append("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Final answer\"}]}}],\"usageMetadata\":{\"promptTokenCount\":10,\"candidatesTokenCount\":5,\"totalTokenCount\":15}}\n\n")
                        }
                        MockRouteResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
                    }
                }
            )
        )
        val geminiClient = GeminiClient(http, GeminiFilesApi(http))

        val events = geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-1",
                providerId = "p1",
                baseUrl = baseUrl,
                apiKey = "test-key",
                modelId = "gemini-2.5-flash",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.MEDIUM
            )
        ).toList()

        assertEquals(2, callCount)
        assertTrue(events.filterIsInstance<StreamChunkEvent.ThinkingDelta>().any { it.delta == "Let me think" })
        assertTrue(events.filterIsInstance<StreamChunkEvent.TextDelta>().any { it.delta == "Final answer" })
        assertTrue(events.filterIsInstance<StreamChunkEvent.Usage>().any { it.usage.totalTokens == 15 })
        assertTrue(events.filterIsInstance<StreamChunkEvent.Done>().isNotEmpty())
    }

    @Test
    fun geminiClient_gemini4UsesThinkingLevelXHighCoercionAndOmitsSamplingParams() = runTest {
        val capturedBodies = mutableMapOf<String, String>()
        val models = listOf("gemini-4-neon", "gemini-4-hydrogen", "gemini-4-carbon", "gemini-4-argon")
        val http = clientForRoutes(
            models.associate { modelId ->
                "/v1beta/models/$modelId:streamGenerateContent" to { req: HttpRequestData ->
                    capturedBodies[modelId] = req.bodyText()
                    val sse = "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}\n\n"
                    MockRouteResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
                }
            }
        )
        val geminiClient = GeminiClient(http, GeminiFilesApi(http))

        // Neon + XHIGH -> sends thinkingLevel XHIGH, no thinkingBudget, no temperature/topP
        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-neon",
                providerId = "p1",
                baseUrl = baseUrl,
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
                baseUrl = baseUrl,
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
                baseUrl = baseUrl,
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
                baseUrl = baseUrl,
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
        val http = clientForRoutes(
            mapOf(
                "/v1beta/models/gemini-4-neon:generateContent" to { req ->
                    capturedBody = req.bodyText()
                    MockRouteResponse(
                        statusCode = 200,
                        body = """{"candidates":[{"content":{"parts":[{"text":"Short Title"}]}}]}"""
                    )
                }
            )
        )
        val geminiClient = GeminiClient(http, GeminiFilesApi(http))

        val title = geminiClient.generateNonStreaming(
            baseUrl = baseUrl,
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
        val http = clientForRoutes(
            mapOf(
                "/v1beta/models" to { req ->
                    when (req.headers["x-goog-api-key"]) {
                        "bad-key" -> MockRouteResponse(401, body = """{"error":{"code":401,"message":"Invalid API key"}}""")
                        "rate-limit" -> MockRouteResponse(429, body = """{"error":{"code":429,"message":"Quota exceeded"}}""")
                        else -> MockRouteResponse(
                            200,
                            body = """{"models":[{"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","supportedGenerationMethods":["generateContent"]}]}"""
                        )
                    }
                }
            )
        )
        val geminiClient = GeminiClient(http, GeminiFilesApi(http))

        val models = geminiClient.listModels(baseUrl, "good-key")
        assertEquals(1, models.size)
        assertEquals("gemini-2.5-flash", models[0].id)

        val okConn = geminiClient.testConnection(baseUrl, "good-key")
        assertTrue(okConn.ok)
        assertEquals(1, okConn.modelCount)

        val authErr = geminiClient.testConnection(baseUrl, "bad-key")
        assertFalse(authErr.ok)
        assertEquals("PROVIDER_AUTH_ERROR", authErr.errorCode)

        val rateErr = geminiClient.testConnection(baseUrl, "rate-limit")
        assertFalse(rateErr.ok)
        assertEquals("PROVIDER_RATE_LIMIT", rateErr.errorCode)
    }

    @Test
    fun geminiFilesApi_resumableUploadAndActivePoll() = runTest {
        var pollCount = 0
        val http = clientForRoutes(
            mapOf(
                "/upload/v1beta/files" to {
                    MockRouteResponse(
                        statusCode = 200,
                        headers = mapOf("X-Goog-Upload-URL" to "$baseUrl/upload-session/abc")
                    )
                },
                "/upload-session/abc" to {
                    MockRouteResponse(
                        statusCode = 200,
                        body = """{"file":{"name":"files/test123","uri":"https://generativelanguage.googleapis.com/v1beta/files/test123","mimeType":"application/pdf","state":"PROCESSING"}}"""
                    )
                },
                "/v1beta/files/test123" to {
                    pollCount++
                    val state = if (pollCount >= 2) "ACTIVE" else "PROCESSING"
                    MockRouteResponse(
                        statusCode = 200,
                        body = """{"name":"files/test123","uri":"https://generativelanguage.googleapis.com/v1beta/files/test123","mimeType":"application/pdf","state":"$state"}"""
                    )
                }
            )
        )

        val api = GeminiFilesApi(http)
        val ref = api.uploadBytes(
            providerId = "p1",
            baseUrl = baseUrl,
            apiKey = "test-key",
            bytes = "PDF_DATA".encodeToByteArray(),
            mimeType = "application/pdf",
            displayName = "doc.pdf"
        )
        assertEquals("files/test123", ref.fileName)
        assertTrue(pollCount >= 2)
    }

    @Test
    fun openAiClient_streamsReasoningContentAndThinkTagsAndKeylessOllama() = runTest {
        var receivedAuthHeader: String? = "UNSET"
        val http = clientForRoutes(
            mapOf(
                "/v1/chat/completions" to { req ->
                    receivedAuthHeader = req.headers[HttpHeaders.Authorization]
                    when (receivedAuthHeader) {
                        "Bearer bad-key" -> MockRouteResponse(401, body = """{"error":{"message":"Unauthorized"}}""")
                        "Bearer rate-key" -> MockRouteResponse(429, body = """{"error":{"message":"Rate limit"}}""")
                        else -> {
                            val sse = buildString {
                                append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Step 1\"}}]}\n\n")
                                append("data: {\"choices\":[{\"delta\":{\"content\":\"<think>Step 2</think>Hello Ollama\"}}]}\n\n")
                                append("data: [DONE]\n\n")
                            }
                            MockRouteResponse(200, contentType = "text/event-stream", body = sse)
                        }
                    }
                }
            )
        )
        val openAiClient = OpenAIClient(http)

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
                baseUrl = baseUrl,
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

        val err401 = openAiClient.streamChat(
            OpenAiStreamRequest(
                requestId = "oa-401",
                baseUrl = baseUrl,
                apiKey = "bad-key",
                modelId = "gpt-4o",
                branchItems = listOf(item)
            )
        ).toList().filterIsInstance<StreamChunkEvent.Error>().first()
        assertEquals(401, err401.statusCode)

        val err429 = openAiClient.streamChat(
            OpenAiStreamRequest(
                requestId = "oa-429",
                baseUrl = baseUrl,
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
        val http = clientForRoutes(
            listOf("gemini-4-helium", "gemini-2.5-flash", "gemini-2.0-flash").associate { modelId ->
                "/v1beta/models/$modelId:streamGenerateContent" to { req: HttpRequestData ->
                    capturedBodies[modelId] = req.bodyText()
                    val sse = "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}\n\n"
                    MockRouteResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
                }
            }
        )
        val geminiClient = GeminiClient(http, GeminiFilesApi(http))

        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-helium-min",
                providerId = "p1",
                baseUrl = baseUrl,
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

        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-helium-xhigh",
                providerId = "p1",
                baseUrl = baseUrl,
                apiKey = "test-key",
                modelId = "gemini-4-helium",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.XHIGH
            )
        ).toList()
        assertTrue(capturedBodies["gemini-4-helium"].orEmpty().contains("\"thinkingLevel\":\"XHIGH\""))

        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-25flash-none",
                providerId = "p1",
                baseUrl = baseUrl,
                apiKey = "test-key",
                modelId = "gemini-2.5-flash",
                turns = listOf(GeminiChatTurn(MessageRole.USER, "Hi")),
                thinkingMode = ThinkingMode.NONE
            )
        ).toList()
        val flash25Body = capturedBodies["gemini-2.5-flash"].orEmpty()
        assertTrue(flash25Body.contains("\"thinkingBudget\":0"))
        assertFalse(flash25Body.contains("includeThoughts"))

        geminiClient.streamChat(
            GeminiChatRequest(
                requestId = "req-20flash-high",
                providerId = "p1",
                baseUrl = baseUrl,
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
        val http = clientForRoutes(
            mapOf(
                "/v1/chat/completions" to { req ->
                    capturedBodies += req.bodyText()
                    val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"OK\"}}]}\n\ndata: [DONE]\n\n"
                    MockRouteResponse(statusCode = 200, contentType = "text/event-stream", body = sse)
                }
            )
        )
        val openAiClient = OpenAIClient(http)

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
                    baseUrl = baseUrl,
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
