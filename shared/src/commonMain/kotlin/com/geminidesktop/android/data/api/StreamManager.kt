package com.geminidesktop.android.data.api

import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.MemoryEntry
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.ModelCapabilities
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.StreamChunkEvent
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.domain.protocol.BranchResolver
import com.geminidesktop.android.domain.protocol.ContextBuilder
import com.geminidesktop.android.domain.protocol.ResolvedBranchItem
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.ConcurrentMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Clean storage/vault gateway so [StreamManager] has zero hard coupling to
 * storage implementations while resolving providers, keys, conversations,
 * notebooks, and attachment blobs.
 */
interface StreamDataGateway {
    suspend fun getProvider(providerId: String): ProviderConfig?
    suspend fun getApiKey(apiKeyRef: String): String?
    suspend fun getConversation(conversationId: String): Conversation?
    suspend fun getNotebook(notebookId: String): Notebook?
    suspend fun getAppSettings(): AppSettings
    suspend fun readAttachmentBytes(blobSha256: String): ByteArray?
    suspend fun readAttachmentExtractedText(blobSha256: String): String?
    suspend fun listEnabledMemories(): List<MemoryEntry> = emptyList()
}

data class UnifiedStreamRequest(
    val requestId: String,
    val conversationId: String,
    val messageId: String,
    val versionId: String,
    val provider: ProviderConfig,
    val apiKey: String?,
    val model: ModelConfig,
    val systemInstruction: String?,
    val branchItems: List<ResolvedBranchItem>,
    val temperature: Double,
    val topP: Double,
    val maxOutputTokens: Int?,
    val thinkingMode: ThinkingMode,
    val attachmentResolver: suspend (Attachment) -> ResolvedAttachmentContent?
)

fun interface GeminiStreamAdapter {
    fun streamChat(request: UnifiedStreamRequest): Flow<StreamChunkEvent>
}

data class StreamStartParams(
    val requestId: String,
    val conversationId: String,
    val messageId: String,
    val versionId: String,
    val providerId: String,
    val modelId: String,
    val excludeAssistantMessageId: String? = null
)

/**
 * Unified streaming orchestrator managing active coroutine [Job]s by `requestId`
 * and `conversationId`, resolving conversation branches via [BranchResolver],
 * assembling notebook/system context via [ContextBuilder], and routing to either
 * Gemini Native or OpenAI-Compatible clients.
 */
class StreamManager(
    private val openAiClient: OpenAIClient,
    private val dataGateway: StreamDataGateway,
    private val geminiAdapter: GeminiStreamAdapter? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private data class ActiveStream(
        val requestId: String,
        val conversationId: String,
        val job: Job
    )

    private val activeStreams = ConcurrentMap<String, ActiveStream>()

    fun startStream(
        params: StreamStartParams,
        onEvent: suspend (StreamChunkEvent) -> Unit
    ): Job {
        cancelStream(params.requestId)

        val job = scope.launch {
            val streamStartMs = AppClock.nowEpochMillis()
            var thinkingStartMs: Long? = null
            var thinkingEndMs: Long? = null
            var textStartMs: Long? = null
            var terminalEmitted = false

            try {
                onEvent(
                    StreamChunkEvent.Start(
                        requestId = params.requestId,
                        conversationId = params.conversationId,
                        messageId = params.messageId,
                        versionId = params.versionId
                    )
                )
                onEvent(StreamChunkEvent.Status(params.requestId, StreamPhase.CONNECTING))

                val provider = dataGateway.getProvider(params.providerId)
                if (provider == null) {
                    terminalEmitted = true
                    onEvent(
                        StreamChunkEvent.Error(
                            requestId = params.requestId,
                            message = "[PROVIDER_NOT_FOUND] 未找到对应的模型服务商配置"
                        )
                    )
                    return@launch
                }

                val apiKey = if (provider.apiKeyRef.isNotBlank()) {
                    dataGateway.getApiKey(provider.apiKeyRef)
                } else {
                    null
                }

                if (provider.protocol == ProviderProtocol.GEMINI_NATIVE && apiKey.isNullOrBlank()) {
                    terminalEmitted = true
                    onEvent(
                        StreamChunkEvent.Error(
                            requestId = params.requestId,
                            message = "[${OpenAIClient.ERROR_AUTH}] Gemini 服务商未配置 API Key"
                        )
                    )
                    return@launch
                }

                val conversation = dataGateway.getConversation(params.conversationId)
                if (conversation == null) {
                    terminalEmitted = true
                    onEvent(
                        StreamChunkEvent.Error(
                            requestId = params.requestId,
                            message = "[CONVERSATION_NOT_FOUND] 未找到当前对话"
                        )
                    )
                    return@launch
                }

                val settings = dataGateway.getAppSettings()
                val notebook: Notebook? = conversation.notebookId?.let { nbId ->
                    dataGateway.getNotebook(nbId)
                }

                // Pre-resolve enabled notebook source texts so ContextBuilder's synchronous resolver has full text
                val preloadedSourceTexts = mutableMapOf<String, String>()
                if (notebook != null) {
                    for (src in notebook.sources) {
                        if (!src.enabled) continue
                        val sha = src.attachment?.blobSha256
                        val fullText = when {
                            !src.inlineText.isNullOrBlank() -> src.inlineText
                            !sha.isNullOrBlank() -> dataGateway.readAttachmentExtractedText(sha)
                                ?: src.attachment.extractedTextPreview
                            else -> src.attachment?.extractedTextPreview
                        }
                        if (!fullText.isNullOrBlank()) {
                            preloadedSourceTexts[src.id] = fullText
                        }
                    }
                }

                val enabledMemories = if (settings.memory.enabled) {
                    dataGateway.listEnabledMemories()
                } else {
                    emptyList()
                }

                val builtContext = ContextBuilder.buildSystemInstruction(
                    globalSystemPrompt = settings.generation.globalSystemPrompt,
                    conversationSystemPromptOverride = conversation.systemPromptOverride,
                    notebook = notebook,
                    sourceTextResolver = { source ->
                        preloadedSourceTexts[source.id]
                            ?: source.inlineText
                            ?: source.attachment?.extractedTextPreview
                    },
                    memories = enabledMemories,
                    maxMemoryEntries = settings.memory.normalizedMaxMemoryEntries
                )
                val effectiveSystemInstruction = ContextBuilder.appendCnBlindspotInstruction(
                    base = builtContext.systemInstruction,
                    isGeminiNative = provider.protocol == ProviderProtocol.GEMINI_NATIVE
                )

                val activeBranch = BranchResolver.resolveActiveBranch(conversation.messages)
                    .filter { item ->
                        params.excludeAssistantMessageId == null ||
                            item.message.id != params.excludeAssistantMessageId
                    }

                val modelConfig = provider.models.firstOrNull { it.id == params.modelId }
                    ?: ModelConfig(
                        id = params.modelId,
                        displayName = params.modelId,
                        providerId = provider.id,
                        capabilities = ModelCapabilities()
                    )

                val effectiveThinkingMode = ThinkingPolicy.coerceForModel(
                    mode = settings.generation.thinkingMode,
                    modelId = modelConfig.id
                )

                val attachmentResolver: suspend (Attachment) -> ResolvedAttachmentContent? = { att ->
                    val bytes = dataGateway.readAttachmentBytes(att.blobSha256)
                    val text = dataGateway.readAttachmentExtractedText(att.blobSha256)
                        ?: att.extractedTextPreview
                    ResolvedAttachmentContent(bytes = bytes, extractedText = text)
                }

                val unifiedRequest = UnifiedStreamRequest(
                    requestId = params.requestId,
                    conversationId = params.conversationId,
                    messageId = params.messageId,
                    versionId = params.versionId,
                    provider = provider,
                    apiKey = apiKey,
                    model = modelConfig,
                    systemInstruction = effectiveSystemInstruction,
                    branchItems = activeBranch,
                    temperature = settings.generation.temperature,
                    topP = settings.generation.topP,
                    maxOutputTokens = settings.generation.maxOutputTokens
                        ?: modelConfig.capabilities.maxOutputTokens,
                    thinkingMode = effectiveThinkingMode,
                    attachmentResolver = attachmentResolver
                )

                val upstreamFlow: Flow<StreamChunkEvent> = when (provider.protocol) {
                    ProviderProtocol.OPENAI_COMPATIBLE -> {
                        openAiClient.streamChat(
                            OpenAiStreamRequest(
                                requestId = unifiedRequest.requestId,
                                baseUrl = provider.baseUrl,
                                apiKey = apiKey,
                                customHeaders = provider.customHeaders,
                                modelId = modelConfig.id,
                                capabilities = modelConfig.capabilities,
                                systemInstruction = unifiedRequest.systemInstruction,
                                branchItems = unifiedRequest.branchItems,
                                temperature = unifiedRequest.temperature,
                                topP = unifiedRequest.topP,
                                maxOutputTokens = unifiedRequest.maxOutputTokens,
                                thinkingMode = unifiedRequest.thinkingMode,
                                attachmentResolver = unifiedRequest.attachmentResolver
                            )
                        )
                    }

                    ProviderProtocol.GEMINI_NATIVE -> {
                        val adapter = geminiAdapter
                        if (adapter == null) {
                            terminalEmitted = true
                            onEvent(
                                StreamChunkEvent.Error(
                                    requestId = params.requestId,
                                    message = "[GEMINI_ADAPTER_MISSING] Gemini 流式客户端尚未装配"
                                )
                            )
                            return@launch
                        }
                        adapter.streamChat(unifiedRequest)
                    }
                }

                upstreamFlow.collect { event ->
                    val now = AppClock.nowEpochMillis()
                    when (event) {
                        is StreamChunkEvent.ThinkingDelta -> {
                            if (thinkingStartMs == null) thinkingStartMs = now
                            thinkingEndMs = now
                            onEvent(event)
                        }

                        is StreamChunkEvent.TextDelta -> {
                            if (textStartMs == null) {
                                textStartMs = now
                                if (thinkingStartMs != null && thinkingEndMs == null) {
                                    thinkingEndMs = now
                                }
                            }
                            onEvent(event)
                        }

                        is StreamChunkEvent.Done -> {
                            terminalEmitted = true
                            val computedThinking = event.thinkingDurationMs ?: thinkingStartMs?.let { s ->
                                ((thinkingEndMs ?: now) - s).coerceAtLeast(0L)
                            }
                            val computedResponse = event.responseDurationMs
                                ?: (now - (textStartMs ?: streamStartMs)).coerceAtLeast(0L)
                            onEvent(
                                event.copy(
                                    thinkingDurationMs = computedThinking,
                                    responseDurationMs = computedResponse
                                )
                            )
                        }

                        is StreamChunkEvent.Error -> {
                            terminalEmitted = true
                            onEvent(event)
                        }

                        else -> onEvent(event)
                    }
                }

                if (!terminalEmitted) {
                    val now = AppClock.nowEpochMillis()
                    val computedThinking = thinkingStartMs?.let { s ->
                        ((thinkingEndMs ?: now) - s).coerceAtLeast(0L)
                    }
                    val computedResponse = (now - (textStartMs ?: streamStartMs)).coerceAtLeast(0L)
                    onEvent(
                        StreamChunkEvent.Done(
                            requestId = params.requestId,
                            status = MessageStatus.COMPLETED,
                            thinkingDurationMs = computedThinking,
                            responseDurationMs = computedResponse
                        )
                    )
                }
            } catch (ce: CancellationException) {
                if (!terminalEmitted) {
                    val now = AppClock.nowEpochMillis()
                    val computedThinking = thinkingStartMs?.let { s ->
                        ((thinkingEndMs ?: now) - s).coerceAtLeast(0L)
                    }
                    val computedResponse = (now - (textStartMs ?: streamStartMs)).coerceAtLeast(0L)
                    runCatching {
                        onEvent(
                            StreamChunkEvent.Done(
                                requestId = params.requestId,
                                status = MessageStatus.ABORTED,
                                thinkingDurationMs = computedThinking,
                                responseDurationMs = computedResponse
                            )
                        )
                    }
                }
                throw ce
            } catch (t: Throwable) {
                if (!terminalEmitted) {
                    onEvent(
                        StreamChunkEvent.Error(
                            requestId = params.requestId,
                            message = t.message ?: "流式请求发生未知错误"
                        )
                    )
                }
            } finally {
                activeStreams.remove(params.requestId)
            }
        }

        activeStreams[params.requestId] = ActiveStream(
            requestId = params.requestId,
            conversationId = params.conversationId,
            job = job
        )
        return job
    }

    fun cancelStream(requestId: String): Boolean {
        val entry = activeStreams.remove(requestId) ?: return false
        entry.job.cancel()
        return true
    }

    fun cancelConversationStreams(conversationId: String): Int {
        val matching = activeStreams.valuesSnapshot().filter { it.conversationId == conversationId }
        var count = 0
        for (entry in matching) {
            if (activeStreams.remove(entry.requestId) != null) {
                entry.job.cancel()
                count++
            }
        }
        return count
    }

    fun cancelAllStreams() {
        val snapshot = activeStreams.valuesSnapshot()
        activeStreams.clear()
        for (entry in snapshot) {
            entry.job.cancel()
        }
    }

    fun isStreaming(conversationId: String): Boolean =
        activeStreams.valuesSnapshot().any { it.conversationId == conversationId && it.job.isActive }

    fun activeRequestIds(): Set<String> = activeStreams.keysSnapshot()
}
