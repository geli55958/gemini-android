package com.geminidesktop.android.data.api

import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.domain.model.GeminiRemoteFileRef
import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.ModelCapabilities
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.StreamChunkEvent
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.domain.model.TokenUsage
import com.geminidesktop.android.domain.protocol.SseParser
import com.geminidesktop.android.domain.protocol.UrlNormalizer
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppClock
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class GeminiChatTurn(
    val role: MessageRole,
    val text: String,
    val attachments: List<Attachment> = emptyList(),
    val thoughtSignature: String? = null
)

data class GeminiChatRequest(
    val requestId: String,
    val providerId: String,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val turns: List<GeminiChatTurn>,
    val systemInstruction: String? = null,
    val temperature: Double? = null,
    val topP: Double? = null,
    val maxOutputTokens: Int? = null,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val customHeaders: Map<String, String>? = null
)

data class GeminiConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val modelCount: Int = 0,
    val errorCode: String? = null,
    val errorMessage: String? = null
)

/**
 * KMP Gemini Native REST & SSE streaming client backed by Ktor [HttpClient].
 * Uses `preparePost(...).execute { response.bodyAsChannel() }` for true zero-buffering
 * line-by-line SSE streaming fed into [SseParser].
 */
class GeminiClient(
    private val httpClient: HttpClient = defaultHttpClient(),
    private val filesApi: GeminiFilesApi = GeminiFilesApi(httpClient),
    private val json: Json = defaultJson()
) {
    companion object {
        fun defaultHttpClient(): HttpClient = createPlatformHttpClient(
            connectTimeoutMs = 30_000L,
            readTimeoutMs = 0L,
            writeTimeoutMs = 60_000L
        )

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

        fun normalizeErrorCode(statusCode: Int?, isNetworkError: Boolean = false): String = when {
            isNetworkError -> "PROVIDER_NETWORK_ERROR"
            statusCode == 401 || statusCode == 403 -> "PROVIDER_AUTH_ERROR"
            statusCode == 404 -> "MODEL_NOT_FOUND"
            statusCode == 429 -> "PROVIDER_RATE_LIMIT"
            else -> "PROVIDER_HTTP_ERROR"
        }

        fun thinkingBudgetFor(mode: ThinkingMode): Int = when (mode) {
            ThinkingMode.NONE -> 0
            ThinkingMode.MINIMAL -> 512
            ThinkingMode.LOW -> 1024
            ThinkingMode.MEDIUM -> 8192
            ThinkingMode.HIGH, ThinkingMode.XHIGH, ThinkingMode.MAX -> 24576
        }

        fun thinkingLevelFor(mode: ThinkingMode, modelId: String): String =
            ThinkingPolicy.coerceForModel(mode, modelId).geminiApiLevel

        fun inferModelCapabilities(
            modelId: String,
            inputTokenLimit: Int? = null,
            outputTokenLimit: Int? = null
        ): ModelCapabilities = ThinkingPolicy.inferGeminiCapabilities(
            modelId = modelId,
            inputTokenLimit = inputTokenLimit,
            outputTokenLimit = outputTokenLimit
        )
    }

    fun streamChat(
        request: GeminiChatRequest,
        readRawBytes: suspend (Attachment) -> ByteArray? = { null },
        readExtractedText: suspend (Attachment) -> String? = { it.extractedTextPreview },
        onRemoteFileUploaded: suspend (Attachment, GeminiRemoteFileRef) -> Unit = { _, _ -> }
    ): Flow<StreamChunkEvent> = flow {
        emit(StreamChunkEvent.Status(request.requestId, StreamPhase.CONNECTING))

        val contents = try {
            buildContents(
                request = request,
                readRawBytes = readRawBytes,
                readExtractedText = readExtractedText,
                onRemoteFileUploaded = onRemoteFileUploaded,
                onUploading = { name ->
                    emit(StreamChunkEvent.Status(request.requestId, StreamPhase.UPLOADING, "Uploading $name"))
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiApiException) {
            emit(
                StreamChunkEvent.Error(
                    requestId = request.requestId,
                    message = "[${e.errorCode}] ${e.message}",
                    statusCode = e.statusCode
                )
            )
            return@flow
        } catch (e: Exception) {
            emit(
                StreamChunkEvent.Error(
                    requestId = request.requestId,
                    message = "[PROVIDER_NETWORK_ERROR] ${e.message ?: "Network error during upload"}"
                )
            )
            return@flow
        }

        val url = UrlNormalizer.geminiStreamGenerateUrl(request.baseUrl, request.modelId)
        var effectiveThinkingMode = ThinkingPolicy.coerceForModel(request.thinkingMode, request.modelId)
        var includeThinking = !(effectiveThinkingMode == ThinkingMode.NONE &&
            !ThinkingPolicy.supportsGeminiThinkingBudgetZero(request.modelId))
        var downgradedThinkingLevel = false
        var retriedWithoutThinking = false

        while (true) {
            currentCoroutineContext().ensureActive()
            val payload = buildGeneratePayload(
                modelId = request.modelId,
                contents = contents,
                systemInstruction = request.systemInstruction,
                temperature = request.temperature,
                topP = request.topP,
                maxOutputTokens = request.maxOutputTokens,
                thinkingMode = effectiveThinkingMode,
                includeThinking = includeThinking,
                includeThoughts = true
            )

            var retryNeeded = false
            try {
                httpClient.preparePost(url) {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "text/event-stream")
                    header("x-goog-api-key", request.apiKey)
                    request.customHeaders?.forEach { (k, v) ->
                        if (k.isNotBlank()) header(k.trim(), v)
                    }
                    setBody(payload.toString())
                }.execute { response ->
                    val statusCode = response.status.value
                    if (!response.status.isSuccess()) {
                        val errBody = response.bodyAsText()
                        if (statusCode == 400 && includeThinking) {
                            if (!downgradedThinkingLevel &&
                                (errBody.contains("xhigh", ignoreCase = true) ||
                                    errBody.contains("minimal", ignoreCase = true) ||
                                    errBody.contains("thinkingLevel", ignoreCase = true) ||
                                    errBody.contains("thinking_level", ignoreCase = true))
                            ) {
                                if (effectiveThinkingMode == ThinkingMode.XHIGH) {
                                    downgradedThinkingLevel = true
                                    effectiveThinkingMode = ThinkingMode.HIGH
                                    retryNeeded = true
                                    return@execute
                                }
                                if (effectiveThinkingMode == ThinkingMode.MINIMAL) {
                                    downgradedThinkingLevel = true
                                    effectiveThinkingMode = ThinkingMode.LOW
                                    retryNeeded = true
                                    return@execute
                                }
                            }
                            if (!retriedWithoutThinking &&
                                (errBody.contains("thinkingConfig", ignoreCase = true) ||
                                    errBody.contains("thinkingLevel", ignoreCase = true) ||
                                    errBody.contains("thinking_level", ignoreCase = true) ||
                                    errBody.contains("thinkingBudget", ignoreCase = true) ||
                                    errBody.contains("thinking_budget", ignoreCase = true))
                            ) {
                                retriedWithoutThinking = true
                                includeThinking = false
                                retryNeeded = true
                                return@execute
                            }
                        }
                        val code = normalizeErrorCode(statusCode)
                        val detail = extractErrorMessage(errBody).ifBlank { "HTTP $statusCode" }
                        emit(
                            StreamChunkEvent.Error(
                                requestId = request.requestId,
                                message = "[$code] $detail",
                                statusCode = statusCode
                            )
                        )
                        return@execute
                    }

                    val parser = SseParser()
                    val channel = response.bodyAsChannel()
                    var thinkingStartMs: Long? = null
                    var thinkingEndMs: Long? = null
                    var responseStartMs: Long? = null
                    var inThinkingPhase = false
                    var inStreamingPhase = false

                    suspend fun handleEventData(data: String) {
                        val trimmed = data.trim()
                        if (trimmed.isEmpty() || trimmed == "[DONE]") return
                        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
                            ?: return

                        val candidates = root["candidates"]?.jsonArray
                        val firstCandidate = candidates?.firstOrNull()?.jsonObject
                        val parts = firstCandidate?.get("content")?.jsonObject?.get("parts")?.jsonArray

                        parts?.forEach { partEl ->
                            val part = partEl.jsonObject
                            val signature = part["thoughtSignature"]?.jsonPrimitive?.contentOrNull
                            if (!signature.isNullOrBlank()) {
                                emit(StreamChunkEvent.ThoughtSignature(request.requestId, signature))
                            }
                            val text = part["text"]?.jsonPrimitive?.contentOrNull
                            val isThought = part["thought"]?.jsonPrimitive?.booleanOrNull == true
                            if (!text.isNullOrEmpty()) {
                                val now = AppClock.nowEpochMillis()
                                if (isThought) {
                                    if (thinkingStartMs == null) thinkingStartMs = now
                                    thinkingEndMs = now
                                    if (!inThinkingPhase) {
                                        inThinkingPhase = true
                                        emit(StreamChunkEvent.Status(request.requestId, StreamPhase.THINKING))
                                    }
                                    emit(StreamChunkEvent.ThinkingDelta(request.requestId, text))
                                } else {
                                    if (responseStartMs == null) responseStartMs = now
                                    if (!inStreamingPhase) {
                                        inStreamingPhase = true
                                        emit(StreamChunkEvent.Status(request.requestId, StreamPhase.STREAMING))
                                    }
                                    emit(StreamChunkEvent.TextDelta(request.requestId, text))
                                }
                            }
                        }

                        val usageObj = root["usageMetadata"]?.jsonObject
                        if (usageObj != null) {
                            emit(
                                StreamChunkEvent.Usage(
                                    requestId = request.requestId,
                                    usage = TokenUsage(
                                        promptTokens = usageObj["promptTokenCount"]?.jsonPrimitive?.intOrNull,
                                        completionTokens = usageObj["candidatesTokenCount"]?.jsonPrimitive?.intOrNull,
                                        thinkingTokens = usageObj["thoughtsTokenCount"]?.jsonPrimitive?.intOrNull,
                                        totalTokens = usageObj["totalTokenCount"]?.jsonPrimitive?.intOrNull
                                    )
                                )
                            )
                        }
                    }

                    while (!channel.isClosedForRead) {
                        currentCoroutineContext().ensureActive()
                        val line = channel.readUTF8Line() ?: break
                        val events = parser.feed("$line\n")
                        for (ev in events) {
                            handleEventData(ev.data)
                        }
                    }
                    for (ev in parser.flush()) {
                        handleEventData(ev.data)
                    }

                    val now = AppClock.nowEpochMillis()
                    val tStart = thinkingStartMs
                    val tEnd = thinkingEndMs
                    val rStart = responseStartMs
                    val thinkingDuration = if (tStart != null && tEnd != null) {
                        (tEnd - tStart).coerceAtLeast(0L)
                    } else null
                    val responseDuration = if (rStart != null) {
                        (now - rStart).coerceAtLeast(0L)
                    } else null

                    emit(
                        StreamChunkEvent.Done(
                            requestId = request.requestId,
                            status = MessageStatus.COMPLETED,
                            thinkingDurationMs = thinkingDuration,
                            responseDurationMs = responseDuration
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(
                    StreamChunkEvent.Error(
                        requestId = request.requestId,
                        message = "[PROVIDER_NETWORK_ERROR] ${e.message ?: "Network error"}"
                    )
                )
                return@flow
            }

            if (!retryNeeded) {
                return@flow
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateNonStreaming(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        prompt: String,
        systemInstruction: String? = null,
        temperature: Double? = 0.4,
        maxOutputTokens: Int? = 256,
        customHeaders: Map<String, String>? = null
    ): String = withContext(Dispatchers.IO) {
        val url = UrlNormalizer.geminiGenerateUrl(baseUrl, modelId)
        val contents = buildJsonArray {
            add(
                buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        add(buildJsonObject { put("text", prompt) })
                    }
                }
            )
        }
        val usesThinkingLevel = ThinkingPolicy.usesGeminiThinkingLevel(modelId)
        val effectiveMaxTokens = if (ThinkingPolicy.isGemini4(modelId) && maxOutputTokens != null) {
            maxOf(maxOutputTokens, 256)
        } else {
            maxOutputTokens
        }
        val payload = buildGeneratePayload(
            modelId = modelId,
            contents = contents,
            systemInstruction = systemInstruction,
            temperature = temperature,
            topP = null,
            maxOutputTokens = effectiveMaxTokens,
            thinkingMode = ThinkingMode.LOW,
            includeThinking = usesThinkingLevel,
            includeThoughts = false
        )

        val response = httpClient.post(url) {
            contentType(ContentType.Application.Json)
            header("x-goog-api-key", apiKey)
            customHeaders?.forEach { (k, v) ->
                if (k.isNotBlank()) header(k.trim(), v)
            }
            setBody(payload.toString())
        }
        val respBody = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val code = normalizeErrorCode(response.status.value)
            throw GeminiApiException(
                errorCode = code,
                statusCode = response.status.value,
                message = "[$code] ${extractErrorMessage(respBody).ifBlank { "HTTP ${response.status.value}" }}"
            )
        }
        val root = json.parseToJsonElement(respBody).jsonObject
        val parts = root["candidates"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?: return@withContext ""
        buildString {
            parts.forEach { el ->
                val part = el.jsonObject
                val isThought = part["thought"]?.jsonPrimitive?.booleanOrNull == true
                if (!isThought) {
                    append(part["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                }
            }
        }.trim()
    }

    suspend fun listModels(
        baseUrl: String,
        apiKey: String,
        providerId: String = "",
        customHeaders: Map<String, String>? = null
    ): List<ModelConfig> = withContext(Dispatchers.IO) {
        val url = UrlNormalizer.geminiModelsUrl(baseUrl)
        val response = httpClient.get(url) {
            header("x-goog-api-key", apiKey)
            customHeaders?.forEach { (k, v) ->
                if (k.isNotBlank()) header(k.trim(), v)
            }
        }
        val respBody = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val code = normalizeErrorCode(response.status.value)
            throw GeminiApiException(
                errorCode = code,
                statusCode = response.status.value,
                message = "[$code] ${extractErrorMessage(respBody).ifBlank { "HTTP ${response.status.value}" }}"
            )
        }
        val root = json.parseToJsonElement(respBody).jsonObject
        val modelsArr = root["models"]?.jsonArray ?: return@withContext emptyList()
        modelsArr.mapNotNull { el ->
            val obj = el.jsonObject
            val methods = obj["supportedGenerationMethods"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            if (methods != null && methods.none { it.equals("generateContent", ignoreCase = true) }) {
                return@mapNotNull null
            }
            val rawName = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val modelId = rawName.removePrefix("models/")
            val displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull ?: modelId
            val inputLimit = obj["inputTokenLimit"]?.jsonPrimitive?.intOrNull
            val outputLimit = obj["outputTokenLimit"]?.jsonPrimitive?.intOrNull
            ModelConfig(
                id = modelId,
                displayName = displayName,
                providerId = providerId,
                enabled = true,
                isCustom = false,
                capabilities = inferModelCapabilities(modelId, inputLimit, outputLimit)
            )
        }
    }

    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        customHeaders: Map<String, String>? = null
    ): GeminiConnectionTestResult = withContext(Dispatchers.IO) {
        val startMs = AppClock.nowEpochMillis()
        try {
            val models = listModels(
                baseUrl = baseUrl,
                apiKey = apiKey,
                customHeaders = customHeaders
            )
            GeminiConnectionTestResult(
                ok = true,
                latencyMs = (AppClock.nowEpochMillis() - startMs).coerceAtLeast(0L),
                modelCount = models.size
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiApiException) {
            GeminiConnectionTestResult(
                ok = false,
                latencyMs = (AppClock.nowEpochMillis() - startMs).coerceAtLeast(0L),
                errorCode = e.errorCode,
                errorMessage = e.message
            )
        } catch (e: Exception) {
            GeminiConnectionTestResult(
                ok = false,
                latencyMs = (AppClock.nowEpochMillis() - startMs).coerceAtLeast(0L),
                errorCode = "PROVIDER_NETWORK_ERROR",
                errorMessage = e.message ?: "Network error"
            )
        }
    }

    private suspend fun buildContents(
        request: GeminiChatRequest,
        readRawBytes: suspend (Attachment) -> ByteArray?,
        readExtractedText: suspend (Attachment) -> String?,
        onRemoteFileUploaded: suspend (Attachment, GeminiRemoteFileRef) -> Unit,
        onUploading: suspend (String) -> Unit
    ): JsonArray {
        val contentList = mutableListOf<JsonObject>()
        for (turn in request.turns) {
            if (turn.role == MessageRole.SYSTEM) continue
            val roleStr = when (turn.role) {
                MessageRole.USER -> "user"
                MessageRole.ASSISTANT -> "model"
                MessageRole.SYSTEM -> continue
            }

            val parts = mutableListOf<JsonObject>()
            for (attachment in turn.attachments) {
                val part = buildAttachmentPart(
                    request = request,
                    attachment = attachment,
                    readRawBytes = readRawBytes,
                    readExtractedText = readExtractedText,
                    onRemoteFileUploaded = onRemoteFileUploaded,
                    onUploading = onUploading
                )
                if (part != null) parts.add(part)
            }

            if (turn.text.isNotEmpty() || parts.isEmpty()) {
                parts.add(
                    buildJsonObject {
                        put("text", turn.text)
                        if (turn.role == MessageRole.ASSISTANT && !turn.thoughtSignature.isNullOrBlank()) {
                            put("thoughtSignature", turn.thoughtSignature)
                        }
                    }
                )
            }

            contentList.add(
                buildJsonObject {
                    put("role", roleStr)
                    put("parts", JsonArray(parts))
                }
            )
        }
        return JsonArray(contentList)
    }

    private suspend fun buildAttachmentPart(
        request: GeminiChatRequest,
        attachment: Attachment,
        readRawBytes: suspend (Attachment) -> ByteArray?,
        readExtractedText: suspend (Attachment) -> String?,
        onRemoteFileUploaded: suspend (Attachment, GeminiRemoteFileRef) -> Unit,
        onUploading: suspend (String) -> Unit
    ): JsonObject? {
        val isNativeBinaryKind = when (attachment.kind) {
            AttachmentKind.IMAGE,
            AttachmentKind.PDF,
            AttachmentKind.AUDIO,
            AttachmentKind.VIDEO -> true
            else -> false
        }

        if (isNativeBinaryKind) {
            val useFilesApi = attachment.kind != AttachmentKind.IMAGE &&
                attachment.sizeBytes > Limits.GEMINI_INLINE_MAX_BYTES

            if (useFilesApi) {
                val existingRef = attachment.geminiRemoteRefs
                    ?.firstOrNull { it.providerId == request.providerId && GeminiFilesApi.isRefValid(it) }
                val ref = if (existingRef != null) {
                    existingRef
                } else {
                    val raw = readRawBytes(attachment)
                    if (raw != null) {
                        onUploading(attachment.name)
                        val uploaded = filesApi.uploadBytes(
                            providerId = request.providerId,
                            baseUrl = request.baseUrl,
                            apiKey = request.apiKey,
                            bytes = raw,
                            mimeType = attachment.mimeType,
                            displayName = attachment.name,
                            customHeaders = request.customHeaders
                        )
                        onRemoteFileUploaded(attachment, uploaded)
                        uploaded
                    } else {
                        null
                    }
                }
                if (ref != null) {
                    return buildJsonObject {
                        putJsonObject("fileData") {
                            put("mimeType", ref.mimeType)
                            put("fileUri", ref.fileUri)
                        }
                    }
                }
            } else {
                val raw = readRawBytes(attachment)
                if (raw != null && raw.size.toLong() <= Limits.GEMINI_INLINE_MAX_BYTES) {
                    val encoded = AppBase64.encodeToString(raw)
                    return buildJsonObject {
                        putJsonObject("inlineData") {
                            put("mimeType", attachment.mimeType)
                            put("data", encoded)
                        }
                    }
                }
            }
        }

        val extracted = readExtractedText(attachment)?.trim().orEmpty()
        if (extracted.isEmpty()) return null
        val format = attachment.extension.ifBlank { attachment.kind.name.lowercase() }
        val formatted = "<file name=\"${attachment.name}\" format=\"$format\">\n$extracted\n</file>"
        return buildJsonObject {
            put("text", formatted)
        }
    }

    private fun buildGeneratePayload(
        modelId: String,
        contents: JsonArray,
        systemInstruction: String?,
        temperature: Double?,
        topP: Double?,
        maxOutputTokens: Int?,
        thinkingMode: ThinkingMode,
        includeThinking: Boolean,
        includeThoughts: Boolean = true
    ): JsonObject = buildJsonObject {
        if (!systemInstruction.isNullOrBlank()) {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", systemInstruction) })
                }
            }
        }
        put("contents", contents)

        val omitSampling = ThinkingPolicy.isGemini4(modelId)
        val effectiveTemp = if (omitSampling) null else temperature
        val effectiveTopP = if (omitSampling) null else topP

        if (effectiveTemp != null || effectiveTopP != null || maxOutputTokens != null || includeThinking) {
            putJsonObject("generationConfig") {
                if (effectiveTemp != null) put("temperature", effectiveTemp)
                if (effectiveTopP != null) put("topP", effectiveTopP)
                if (maxOutputTokens != null) put("maxOutputTokens", maxOutputTokens)
                if (includeThinking) {
                    putJsonObject("thinkingConfig") {
                        if (includeThoughts && thinkingMode != ThinkingMode.NONE) {
                            put("includeThoughts", true)
                        }
                        if (ThinkingPolicy.usesGeminiThinkingLevel(modelId)) {
                            put("thinkingLevel", thinkingLevelFor(thinkingMode, modelId))
                        } else {
                            put("thinkingBudget", thinkingBudgetFor(thinkingMode))
                        }
                    }
                }
            }
        }
    }

    private fun extractErrorMessage(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return runCatching {
            val root = json.parseToJsonElement(rawBody).jsonObject
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                ?: rawBody.take(300)
        }.getOrElse { rawBody.take(300) }
    }
}
