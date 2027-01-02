package com.geminidesktop.android.data.api

import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.ModelCapabilities
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.StreamChunkEvent
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.domain.model.TokenUsage
import com.geminidesktop.android.domain.protocol.ResolvedBranchItem
import com.geminidesktop.android.domain.protocol.SseParser
import com.geminidesktop.android.domain.protocol.ThinkTagParser
import com.geminidesktop.android.domain.protocol.UrlNormalizer
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppClock
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

data class ConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val modelCount: Int? = null,
    val message: String? = null,
    val errorCode: String? = null,
    val statusCode: Int? = null
)

data class ResolvedAttachmentContent(
    val bytes: ByteArray? = null,
    val extractedText: String? = null
)

data class OpenAiStreamRequest(
    val requestId: String,
    val baseUrl: String,
    val apiKey: String? = null,
    val customHeaders: Map<String, String>? = null,
    val modelId: String,
    val capabilities: ModelCapabilities = ModelCapabilities(),
    val systemInstruction: String? = null,
    val branchItems: List<ResolvedBranchItem>,
    val temperature: Double = 0.7,
    val topP: Double = 0.95,
    val maxOutputTokens: Int? = null,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val attachmentResolver: suspend (Attachment) -> ResolvedAttachmentContent? = { null }
)

data class OpenAiNonStreamingRequest(
    val baseUrl: String,
    val apiKey: String? = null,
    val customHeaders: Map<String, String>? = null,
    val modelId: String,
    val systemInstruction: String? = null,
    val userPrompt: String,
    val temperature: Double = 0.3,
    val maxOutputTokens: Int = 64
)

/**
 * OpenAI-Compatible REST & SSE client supporting OpenAI, DeepSeek, OpenRouter,
 * Groq, Together, Ollama, LM Studio, and custom proxies.
 */
class OpenAIClient(
    baseClient: OkHttpClient = OkHttpClient(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
) {
    private val streamingClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val standardClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        const val ERROR_AUTH = "PROVIDER_AUTH_ERROR"
        const val ERROR_RATE_LIMIT = "PROVIDER_RATE_LIMIT"
        const val ERROR_MODEL_NOT_FOUND = "MODEL_NOT_FOUND"
        const val ERROR_NETWORK = "PROVIDER_NETWORK_ERROR"
        const val ERROR_HTTP = "PROVIDER_HTTP_ERROR"
    }

    fun streamChat(request: OpenAiStreamRequest): Flow<StreamChunkEvent> = flow {
        val url = UrlNormalizer.openAiChatCompletionsUrl(request.baseUrl)
        emit(StreamChunkEvent.Status(request.requestId, StreamPhase.CONNECTING))

        val messagesJson = buildMessagesArray(
            systemInstruction = request.systemInstruction,
            branchItems = request.branchItems,
            capabilities = request.capabilities,
            attachmentResolver = request.attachmentResolver
        )

        val reasoningEffort = mapThinkingModeToReasoningEffort(request.thinkingMode, request.modelId)
        var includeStreamOptions = true
        var includeReasoningEffort = reasoningEffort != null
        var retriedFallback = false

        while (true) {
            currentCoroutineContext().ensureActive()
            val payload = buildChatPayload(
                modelId = request.modelId,
                messages = messagesJson,
                stream = true,
                includeStreamOptions = includeStreamOptions,
                temperature = request.temperature,
                topP = request.topP,
                maxTokens = request.maxOutputTokens,
                reasoningEffort = if (includeReasoningEffort) reasoningEffort else null
            )

            val httpRequest = buildPostRequest(
                url = url,
                apiKey = request.apiKey,
                customHeaders = request.customHeaders,
                bodyJson = payload.toString(),
                acceptSse = true
            )

            val call = streamingClient.newCall(httpRequest)
            try {
                val response = call.execute()
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val errorBody = resp.body?.string().orEmpty()
                        if (resp.code == 400 && !retriedFallback && (includeStreamOptions || includeReasoningEffort)) {
                            val lower = errorBody.lowercase()
                            val rejectsOptional = lower.contains("stream_options") ||
                                lower.contains("reasoning_effort") ||
                                lower.contains("reasoning") ||
                                lower.contains("effort") ||
                                lower.contains("xhigh") ||
                                lower.contains("minimal") ||
                                lower.contains("unknown") ||
                                lower.contains("unrecognized") ||
                                lower.contains("unsupported") ||
                                lower.contains("extra_forbidden")
                            if (rejectsOptional) {
                                retriedFallback = true
                                includeStreamOptions = false
                                includeReasoningEffort = false
                                return@use
                            }
                        }

                        val (code, message) = normalizeHttpError(resp.code, errorBody)
                        emit(
                            StreamChunkEvent.Error(
                                requestId = request.requestId,
                                message = "[$code] $message",
                                statusCode = resp.code
                            )
                        )
                        return@flow
                    }

                    val body = resp.body
                    if (body == null) {
                        emit(
                            StreamChunkEvent.Error(
                                requestId = request.requestId,
                                message = "[$ERROR_NETWORK] 响应体为空",
                                statusCode = resp.code
                            )
                        )
                        return@flow
                    }

                    val sseParser = SseParser()
                    val thinkTagParser = ThinkTagParser()
                    val streamStartMs = AppClock.nowEpochMillis()
                    var thinkingStartMs: Long? = null
                    var thinkingEndMs: Long? = null
                    var textStartMs: Long? = null
                    var currentPhase = StreamPhase.CONNECTING

                    suspend fun emitThinking(delta: String) {
                        if (delta.isEmpty()) return
                        val now = AppClock.nowEpochMillis()
                        if (thinkingStartMs == null) thinkingStartMs = now
                        thinkingEndMs = now
                        if (currentPhase != StreamPhase.THINKING) {
                            currentPhase = StreamPhase.THINKING
                            emit(StreamChunkEvent.Status(request.requestId, StreamPhase.THINKING))
                        }
                        emit(StreamChunkEvent.ThinkingDelta(request.requestId, delta))
                    }

                    suspend fun emitText(delta: String) {
                        if (delta.isEmpty()) return
                        val now = AppClock.nowEpochMillis()
                        if (textStartMs == null) {
                            textStartMs = now
                            if (thinkingStartMs != null && thinkingEndMs == null) {
                                thinkingEndMs = now
                            }
                        }
                        if (currentPhase != StreamPhase.STREAMING) {
                            currentPhase = StreamPhase.STREAMING
                            emit(StreamChunkEvent.Status(request.requestId, StreamPhase.STREAMING))
                        }
                        emit(StreamChunkEvent.TextDelta(request.requestId, delta))
                    }

                    suspend fun handleSseData(rawData: String): Boolean {
                        val trimmed = rawData.trim()
                        if (trimmed.isEmpty()) return false
                        if (trimmed == "[DONE]") return true

                        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
                            ?: return false

                        // Check inline error object in SSE payload
                        root["error"]?.let { errEl ->
                            val errMsg = (errEl as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                                ?: errEl.toString()
                            emit(
                                StreamChunkEvent.Error(
                                    requestId = request.requestId,
                                    message = "[$ERROR_HTTP] $errMsg"
                                )
                            )
                            return true
                        }

                        // Parse usage if present
                        root["usage"]?.let { usageEl ->
                            if (usageEl is JsonObject) {
                                parseUsage(usageEl)?.let { usage ->
                                    emit(StreamChunkEvent.Usage(request.requestId, usage))
                                }
                            }
                        }

                        val choices = root["choices"] as? JsonArray ?: return false
                        val firstChoice = choices.firstOrNull() as? JsonObject ?: return false
                        val delta = firstChoice["delta"] as? JsonObject ?: return false

                        // 1. Structured reasoning delta (DeepSeek / OpenRouter / vLLM / Ollama)
                        val structuredReasoning = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
                            ?: delta["reasoning"]?.jsonPrimitive?.contentOrNull
                        if (!structuredReasoning.isNullOrEmpty()) {
                            emitThinking(structuredReasoning)
                        }

                        // 2. Content delta -> feed through ThinkTagParser for inline <think>...</think>
                        val contentDelta = delta["content"]?.jsonPrimitive?.contentOrNull
                        if (!contentDelta.isNullOrEmpty()) {
                            val parsed = thinkTagParser.feed(contentDelta)
                            if (parsed.thinkingDelta.isNotEmpty()) {
                                emitThinking(parsed.thinkingDelta)
                            }
                            if (parsed.textDelta.isNotEmpty()) {
                                emitText(parsed.textDelta)
                            }
                        }

                        return false
                    }

                    val reader = body.charStream()
                    val charBuf = CharArray(2048)
                    var doneReceived = false

                    while (!doneReceived) {
                        currentCoroutineContext().ensureActive()
                        val count = reader.read(charBuf)
                        if (count == -1) break
                        val chunk = String(charBuf, 0, count)
                        val events = sseParser.feed(chunk)
                        for (ev in events) {
                            if (handleSseData(ev.data)) {
                                doneReceived = true
                                break
                            }
                        }
                    }

                    if (!doneReceived) {
                        for (ev in sseParser.flush()) {
                            if (handleSseData(ev.data)) break
                        }
                    }

                    val flushedThink = thinkTagParser.flush()
                    if (flushedThink.thinkingDelta.isNotEmpty()) {
                        emitThinking(flushedThink.thinkingDelta)
                    }
                    if (flushedThink.textDelta.isNotEmpty()) {
                        emitText(flushedThink.textDelta)
                    }

                    val endMs = AppClock.nowEpochMillis()
                    val thinkingDuration = thinkingStartMs?.let { start ->
                        ((thinkingEndMs ?: endMs) - start).coerceAtLeast(0L)
                    }
                    val responseDuration = (endMs - (textStartMs ?: streamStartMs)).coerceAtLeast(0L)

                    emit(
                        StreamChunkEvent.Done(
                            requestId = request.requestId,
                            status = MessageStatus.COMPLETED,
                            thinkingDurationMs = thinkingDuration,
                            responseDurationMs = responseDuration
                        )
                    )
                    return@flow
                }
            } catch (ce: CancellationException) {
                call.cancel()
                throw ce
            } catch (ioe: IOException) {
                emit(
                    StreamChunkEvent.Error(
                        requestId = request.requestId,
                        message = "[$ERROR_NETWORK] 网络连接异常：${ioe.message ?: "请检查网络或接口地址"}"
                    )
                )
                return@flow
            } catch (t: Throwable) {
                emit(
                    StreamChunkEvent.Error(
                        requestId = request.requestId,
                        message = "[$ERROR_HTTP] ${t.message ?: "未知错误"}"
                    )
                )
                return@flow
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateNonStreaming(request: OpenAiNonStreamingRequest): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = UrlNormalizer.openAiChatCompletionsUrl(request.baseUrl)
                val messages = buildJsonArray {
                    if (!request.systemInstruction.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", request.systemInstruction.trim())
                        })
                    }
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", request.userPrompt)
                    })
                }
                val payload = buildChatPayload(
                    modelId = request.modelId,
                    messages = messages,
                    stream = false,
                    includeStreamOptions = false,
                    temperature = request.temperature,
                    topP = null,
                    maxTokens = request.maxOutputTokens,
                    reasoningEffort = null
                )

                val httpRequest = buildPostRequest(
                    url = url,
                    apiKey = request.apiKey,
                    customHeaders = request.customHeaders,
                    bodyJson = payload.toString(),
                    acceptSse = false
                )

                standardClient.newCall(httpRequest).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val (code, msg) = normalizeHttpError(resp.code, bodyStr)
                        throw IOException("[$code] $msg")
                    }
                    val root = json.parseToJsonElement(bodyStr).jsonObject
                    val content = root["choices"]
                        ?.jsonArray
                        ?.firstOrNull()
                        ?.jsonObject
                        ?.get("message")
                        ?.jsonObject
                        ?.get("content")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        .orEmpty()

                    // Strip any inline <think>...</think> blocks for non-streaming text output
                    val parser = ThinkTagParser()
                    val parsed = parser.feed(content)
                    val flushed = parser.flush()
                    (parsed.textDelta + flushed.textDelta).trim()
                }
            }
        }

    suspend fun listModels(
        baseUrl: String,
        apiKey: String? = null,
        providerId: String = "",
        customHeaders: Map<String, String>? = null
    ): Result<List<ModelConfig>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = UrlNormalizer.openAiModelsUrl(baseUrl)
            val httpRequest = buildGetRequest(url, apiKey, customHeaders)
            standardClient.newCall(httpRequest).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val (code, msg) = normalizeHttpError(resp.code, bodyStr)
                    throw IOException("[$code] $msg")
                }
                val root = json.parseToJsonElement(bodyStr).jsonObject
                val dataArray = root["data"] as? JsonArray ?: JsonArray(emptyList())
                dataArray.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (id.isNullOrEmpty()) return@mapNotNull null
                    ModelConfig(
                        id = id,
                        displayName = id,
                        providerId = providerId,
                        enabled = true,
                        isCustom = false,
                        capabilities = inferOpenAiCapabilities(id)
                    )
                }.sortedBy { it.id }
            }
        }
    }

    suspend fun testConnection(
        baseUrl: String,
        apiKey: String? = null,
        customHeaders: Map<String, String>? = null
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val startMs = AppClock.nowEpochMillis()
        try {
            val url = UrlNormalizer.openAiModelsUrl(baseUrl)
            val httpRequest = buildGetRequest(url, apiKey, customHeaders)
            standardClient.newCall(httpRequest).execute().use { resp ->
                val latency = (AppClock.nowEpochMillis() - startMs).coerceAtLeast(0L)
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val (code, msg) = normalizeHttpError(resp.code, bodyStr)
                    return@withContext ConnectionTestResult(
                        ok = false,
                        latencyMs = latency,
                        message = msg,
                        errorCode = code,
                        statusCode = resp.code
                    )
                }
                val modelCount = runCatching {
                    val root = json.parseToJsonElement(bodyStr).jsonObject
                    (root["data"] as? JsonArray)?.size ?: 0
                }.getOrDefault(0)
                ConnectionTestResult(
                    ok = true,
                    latencyMs = latency,
                    modelCount = modelCount,
                    message = "连接成功，发现 $modelCount 个模型",
                    statusCode = resp.code
                )
            }
        } catch (ioe: IOException) {
            val latency = (AppClock.nowEpochMillis() - startMs).coerceAtLeast(0L)
            ConnectionTestResult(
                ok = false,
                latencyMs = latency,
                message = "网络连接失败：${ioe.message ?: "请检查地址与网络"}",
                errorCode = ERROR_NETWORK
            )
        } catch (t: Throwable) {
            val latency = (AppClock.nowEpochMillis() - startMs).coerceAtLeast(0L)
            ConnectionTestResult(
                ok = false,
                latencyMs = latency,
                message = t.message ?: "连接测试失败",
                errorCode = ERROR_HTTP
            )
        }
    }

    private suspend fun buildMessagesArray(
        systemInstruction: String?,
        branchItems: List<ResolvedBranchItem>,
        capabilities: ModelCapabilities,
        attachmentResolver: suspend (Attachment) -> ResolvedAttachmentContent?
    ): JsonArray = buildJsonArray {
        if (!systemInstruction.isNullOrBlank()) {
            add(buildJsonObject {
                put("role", "system")
                put("content", systemInstruction.trim())
            })
        }

        for (item in branchItems) {
            val role = when (item.message.role) {
                MessageRole.USER -> "user"
                MessageRole.ASSISTANT -> "assistant"
                MessageRole.SYSTEM -> "system"
            }
            val version = item.activeVersion
            val attachments = version.attachments

            if (item.message.role == MessageRole.USER && attachments.isNotEmpty()) {
                val contentParts = mutableListOf<JsonObject>()
                val textBuffer = StringBuilder()

                if (version.effectiveApiContent.isNotBlank()) {
                    textBuffer.append(version.effectiveApiContent)
                }

                for (att in attachments) {
                    val resolved = attachmentResolver(att)
                    when (att.kind) {
                        AttachmentKind.IMAGE -> {
                            if (capabilities.vision && resolved?.bytes != null) {
                                if (textBuffer.isNotEmpty()) {
                                    contentParts.add(buildJsonObject {
                                        put("type", "text")
                                        put("text", textBuffer.toString())
                                    })
                                    textBuffer.setLength(0)
                                }
                                val b64 = AppBase64.encodeToString(resolved.bytes)
                                val mime = att.mimeType.ifBlank { "image/png" }
                                contentParts.add(buildJsonObject {
                                    put("type", "image_url")
                                    put("image_url", buildJsonObject {
                                        put("url", "data:$mime;base64,$b64")
                                    })
                                })
                            } else if (!capabilities.vision) {
                                appendBlock(
                                    textBuffer,
                                    "[提示：当前模型不支持视觉识别，已跳过图片附件 ${att.name}]"
                                )
                            } else {
                                appendBlock(
                                    textBuffer,
                                    "[提示：无法读取图片附件 ${att.name} 的二进制数据]"
                                )
                            }
                        }

                        AttachmentKind.AUDIO -> {
                            appendBlock(
                                textBuffer,
                                "[提示：当前 OpenAI 兼容接口暂不支持直接处理音频附件 ${att.name}，请切换至支持原生音频的 Gemini 模型]"
                            )
                        }

                        AttachmentKind.VIDEO -> {
                            appendBlock(
                                textBuffer,
                                "[提示：当前 OpenAI 兼容接口暂不支持直接处理视频附件 ${att.name}，请切换至支持原生视频的 Gemini 模型]"
                            )
                        }

                        else -> {
                            val extracted = resolved?.extractedText?.takeIf { it.isNotBlank() }
                                ?: att.extractedTextPreview?.takeIf { it.isNotBlank() }
                            if (extracted != null) {
                                val fmt = att.extension.ifBlank { att.mimeType }
                                appendBlock(
                                    textBuffer,
                                    "<file name=\"${att.name}\" format=\"$fmt\">\n$extracted\n</file>"
                                )
                            } else {
                                appendBlock(
                                    textBuffer,
                                    "[提示：附件 ${att.name} 未提取到可用文本内容]"
                                )
                            }
                        }
                    }
                }

                if (textBuffer.isNotEmpty()) {
                    contentParts.add(buildJsonObject {
                        put("type", "text")
                        put("text", textBuffer.toString())
                    })
                }

                add(buildJsonObject {
                    put("role", role)
                    if (contentParts.all { it["type"]?.jsonPrimitive?.contentOrNull == "text" }) {
                        val merged = contentParts.joinToString("\n\n") {
                            it["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        }
                        put("content", merged)
                    } else {
                        put("content", JsonArray(contentParts))
                    }
                })
            } else {
                add(buildJsonObject {
                    put("role", role)
                    put("content", version.effectiveApiContent)
                })
            }
        }
    }

    private fun buildChatPayload(
        modelId: String,
        messages: JsonArray,
        stream: Boolean,
        includeStreamOptions: Boolean,
        temperature: Double,
        topP: Double?,
        maxTokens: Int?,
        reasoningEffort: String?
    ): JsonObject = buildJsonObject {
        put("model", modelId)
        put("messages", messages)
        put("stream", stream)
        if (stream && includeStreamOptions) {
            put("stream_options", buildJsonObject {
                put("include_usage", true)
            })
        }
        put("temperature", temperature)
        if (topP != null) {
            put("top_p", topP)
        }
        if (maxTokens != null && maxTokens > 0) {
            put("max_tokens", maxTokens)
        }
        if (!reasoningEffort.isNullOrBlank()) {
            put("reasoning_effort", reasoningEffort)
        }
    }

    private fun buildPostRequest(
        url: String,
        apiKey: String?,
        customHeaders: Map<String, String>?,
        bodyJson: String,
        acceptSse: Boolean
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
        if (acceptSse) {
            builder.header("Accept", "text/event-stream")
        }
        applyAuthAndCustomHeaders(builder, apiKey, customHeaders)
        return builder.build()
    }

    private fun buildGetRequest(
        url: String,
        apiKey: String?,
        customHeaders: Map<String, String>?
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
        applyAuthAndCustomHeaders(builder, apiKey, customHeaders)
        return builder.build()
    }

    private fun applyAuthAndCustomHeaders(
        builder: Request.Builder,
        apiKey: String?,
        customHeaders: Map<String, String>?
    ) {
        // Cleanly omit Authorization header when apiKey is blank (keyless Ollama / LM Studio)
        val trimmedKey = apiKey?.trim()
        if (!trimmedKey.isNullOrEmpty()) {
            builder.header("Authorization", "Bearer $trimmedKey")
        }
        customHeaders?.forEach { (k, v) ->
            val key = k.trim()
            val value = v.trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                builder.header(key, value)
            }
        }
    }

    private fun mapThinkingModeToReasoningEffort(mode: ThinkingMode, modelId: String): String? {
        val supported = ThinkingPolicy.supportedModesFor(modelId)
        if (supported == listOf(ThinkingMode.NONE)) return null
        return ThinkingPolicy.coerceForModel(mode, modelId).wireValue
    }

    private fun parseUsage(usageObj: JsonObject): TokenUsage? {
        val prompt = usageObj["prompt_tokens"]?.jsonPrimitive?.intOrNull
        val completion = usageObj["completion_tokens"]?.jsonPrimitive?.intOrNull
        val total = usageObj["total_tokens"]?.jsonPrimitive?.intOrNull
        val thinking = (usageObj["completion_tokens_details"] as? JsonObject)
            ?.get("reasoning_tokens")
            ?.jsonPrimitive
            ?.intOrNull
        if (prompt == null && completion == null && total == null && thinking == null) return null
        return TokenUsage(
            promptTokens = prompt,
            completionTokens = completion,
            thinkingTokens = thinking,
            totalTokens = total
        )
    }

    private fun normalizeHttpError(statusCode: Int, errorBody: String): Pair<String, String> {
        val detail = extractErrorMessage(errorBody)
        return when (statusCode) {
            401, 403 -> ERROR_AUTH to (detail ?: "API Key 无效或权限不足 (HTTP $statusCode)")
            404 -> ERROR_MODEL_NOT_FOUND to (detail ?: "模型或接口路径不存在 (HTTP 404)")
            429 -> ERROR_RATE_LIMIT to (detail ?: "请求过于频繁或配额已耗尽 (HTTP 429)")
            else -> ERROR_HTTP to (detail ?: "服务返回错误 (HTTP $statusCode)")
        }
    }

    private fun extractErrorMessage(body: String): String? {
        if (body.isBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val err = root["error"]
            when (err) {
                is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> err.contentOrNull
                else -> root["message"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: body.trim().take(240)
    }

    private fun inferOpenAiCapabilities(modelId: String): ModelCapabilities {
        val lower = modelId.lowercase()
        val vision = lower.contains("gpt-4o") ||
            lower.contains("gpt-4.1") ||
            lower.contains("gpt-5") ||
            lower.contains("vision") ||
            lower.contains("claude-3") ||
            lower.contains("claude-4") ||
            lower.contains("claude-opus-4") ||
            lower.contains("claude-sonnet-4") ||
            lower.contains("gemini") ||
            lower.contains("gemini-helium") ||
            lower.contains("minimax-m4") ||
            lower.contains("grok-4") ||
            lower.contains("doubao-seed") ||
            lower.contains("vl")
        val thinking = lower.contains("o1") ||
            lower.contains("o3") ||
            lower.contains("o4") ||
            lower.contains("r1") ||
            lower.contains("reasoner") ||
            lower.contains("thinking") ||
            lower.contains("qwq") ||
            lower.contains("qwen3") ||
            lower.contains("gpt-5") ||
            lower.contains("claude-opus-4") ||
            lower.contains("claude-sonnet-4") ||
            lower.contains("minimax-m4") ||
            lower.contains("deepseek-v4") ||
            lower.contains("deepseek-flash") ||
            lower.contains("glm-5") ||
            lower.contains("kimi-k3") ||
            lower.contains("grok-4") ||
            lower.contains("doubao-seed") ||
            lower.contains("gemini-2.5") ||
            lower.contains("gemini-3") ||
            lower.contains("gemini-4") ||
            lower.contains("gemini-helium")
        return ModelCapabilities(
            vision = vision,
            thinking = thinking
        )
    }

    private fun appendBlock(sb: StringBuilder, block: String) {
        if (sb.isNotEmpty()) sb.append("\n\n")
        sb.append(block)
    }
}
