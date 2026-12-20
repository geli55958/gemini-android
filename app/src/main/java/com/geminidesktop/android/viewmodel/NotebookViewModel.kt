package com.geminidesktop.android.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.geminidesktop.android.data.api.StreamManager
import com.geminidesktop.android.data.api.StreamStartParams
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.di.AppContainer
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.NotebookInstructionPreset
import com.geminidesktop.android.domain.model.NotebookNoteOrigin
import com.geminidesktop.android.domain.model.NotebookSource
import com.geminidesktop.android.domain.model.NotebookSourceOrigin
import com.geminidesktop.android.domain.model.NotebookSummary
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.SourceMessageRef
import com.geminidesktop.android.domain.model.StreamChunkEvent
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.domain.model.TokenUsage
import com.geminidesktop.android.domain.protocol.BranchResolver
import com.geminidesktop.android.domain.protocol.ResolvedBranchItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class NotebookStreamingState(
    val phase: StreamPhase = StreamPhase.IDLE,
    val streamingMessageId: String? = null,
    val activeRequestId: String? = null
) {
    val isStreaming: Boolean
        get() = phase == StreamPhase.CONNECTING ||
            phase == StreamPhase.SEARCHING ||
            phase == StreamPhase.UPLOADING ||
            phase == StreamPhase.THINKING ||
            phase == StreamPhase.STREAMING
}

data class NotebookUiState(
    val notebooks: List<NotebookSummary> = emptyList(),
    val activeNotebook: Notebook? = null,
    val activeConversation: Conversation? = null,
    val activeBranch: List<ResolvedBranchItem> = emptyList(),
    val selectedNoteId: String? = null,
    val streamingState: NotebookStreamingState = NotebookStreamingState(),
    val previewSource: NotebookSource? = null,
    val draftText: String = "",
    val providers: List<ProviderConfig> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val activeProviderId: String? = null,
    val activeModelId: String? = null,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val errorBanner: ErrorBannerState? = null
) {
    val isStreaming: Boolean
        get() = streamingState.isStreaming

    val activeBranchMessages: List<Message>
        get() = activeBranch.map { it.message }
}

/**
 * State holder for the Notebook workspace: sources, notes, grounded Q&A streaming
 * (16ms batched), citation resolution, and Markdown/ZIP export.
 */
class NotebookViewModel(
    private val repository: LocalRepository,
    private val streamManager: StreamManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(NotebookUiState())
    val uiState: StateFlow<NotebookUiState> = _uiState.asStateFlow()

    // 16ms delta batching buffer for smooth 60fps streaming updates
    private val deltaMutex = Mutex()
    private val pendingTextDelta = StringBuilder()
    private val pendingThinkingDelta = StringBuilder()
    private var pendingThoughtSignature: String? = null
    private var pendingUsage: TokenUsage? = null
    private var flushJob: Job? = null

    private val exportJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    init {
        refreshNotebooks()
    }

    fun refreshNotebooks() {
        viewModelScope.launch {
            val notebooks = withContext(Dispatchers.IO) { repository.listNotebooks() }
            val providers = withContext(Dispatchers.IO) { repository.listProviders() }
            val settings = withContext(Dispatchers.IO) { repository.getSettings() }
            val activeId = _uiState.value.activeNotebook?.id
            val reloadedNotebook = activeId?.let { id ->
                withContext(Dispatchers.IO) { repository.getNotebook(id) }
            }
            val (providerId, modelId) = resolveProviderAndModel(
                providers = providers,
                preferredProviderId = reloadedNotebook?.defaultProviderId ?: settings.activeProviderId,
                preferredModelId = reloadedNotebook?.defaultModelId ?: settings.activeModelId
            )
            _uiState.update { state ->
                state.copy(
                    notebooks = notebooks,
                    activeNotebook = reloadedNotebook ?: state.activeNotebook,
                    providers = providers,
                    settings = settings,
                    activeProviderId = providerId,
                    activeModelId = modelId,
                    thinkingMode = ThinkingPolicy.coerceForModel(settings.generation.thinkingMode, modelId)
                )
            }
        }
    }

    fun updateDraftText(text: String) {
        _uiState.update { it.copy(draftText = text) }
    }

    fun dismissErrorBanner() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun setPreviewSource(source: NotebookSource?) {
        _uiState.update { it.copy(previewSource = source) }
    }

    fun selectNote(noteId: String?) {
        _uiState.update { it.copy(selectedNoteId = noteId) }
    }

    // -------------------------------------------------------------------------
    // Notebook Lifecycle
    // -------------------------------------------------------------------------

    fun openNotebook(notebookId: String) {
        viewModelScope.launch {
            val notebook = withContext(Dispatchers.IO) { repository.getNotebook(notebookId) }
            if (notebook == null) {
                _uiState.update { it.copy(errorBanner = ErrorBannerState("未找到该笔记本")) }
                return@launch
            }
            val providers = withContext(Dispatchers.IO) { repository.listProviders() }
            val settings = withContext(Dispatchers.IO) { repository.getSettings() }
            val (providerId, modelId) = resolveProviderAndModel(
                providers = providers,
                preferredProviderId = notebook.defaultProviderId ?: settings.activeProviderId,
                preferredModelId = notebook.defaultModelId ?: settings.activeModelId
            )

            val existingConvId = notebook.conversationIds.lastOrNull()
            val activeConv = if (existingConvId != null) {
                withContext(Dispatchers.IO) { repository.getConversation(existingConvId) }
            } else {
                null
            }

            _uiState.update { state ->
                state.copy(
                    activeNotebook = notebook,
                    activeConversation = activeConv,
                    activeBranch = activeConv?.let { BranchResolver.resolveActiveBranch(it.messages) }.orEmpty(),
                    selectedNoteId = notebook.notes.firstOrNull()?.id,
                    previewSource = null,
                    providers = providers,
                    settings = settings,
                    activeProviderId = providerId,
                    activeModelId = modelId,
                    thinkingMode = ThinkingPolicy.coerceForModel(settings.generation.thinkingMode, modelId),
                    errorBanner = null
                )
            }
        }
    }

    fun closeNotebook() {
        stopGeneration()
        _uiState.update { state ->
            state.copy(
                activeNotebook = null,
                activeConversation = null,
                activeBranch = emptyList(),
                selectedNoteId = null,
                previewSource = null,
                draftText = "",
                errorBanner = null
            )
        }
    }

    fun createNotebook(
        title: String,
        icon: String = "book-open",
        preset: NotebookInstructionPreset = NotebookInstructionPreset.DEFAULT,
        strictGrounding: Boolean = false,
        description: String = "",
        onCreated: ((Notebook) -> Unit)? = null
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) {
                val base = repository.createNotebook(
                    title = cleanTitle,
                    icon = icon,
                    description = description.trim()
                )
                repository.updateNotebook(base.id) { nb ->
                    nb.copy(
                        instructionPreset = preset,
                        strictGrounding = strictGrounding
                    )
                } ?: base
            }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = created,
                    activeConversation = null,
                    activeBranch = emptyList(),
                    selectedNoteId = null
                )
            }
            onCreated?.invoke(created)
        }
    }

    fun updateNotebookMeta(
        title: String? = null,
        description: String? = null,
        icon: String? = null,
        preset: NotebookInstructionPreset? = null,
        instructions: String? = null,
        strictGrounding: Boolean? = null
    ) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.updateNotebook(nbId) { nb ->
                    nb.copy(
                        title = title?.trim()?.takeIf { it.isNotEmpty() } ?: nb.title,
                        description = description ?: nb.description,
                        icon = icon ?: nb.icon,
                        instructionPreset = preset ?: nb.instructionPreset,
                        instructions = instructions ?: nb.instructions,
                        strictGrounding = strictGrounding ?: nb.strictGrounding
                    )
                }
            }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook
                )
            }
        }
    }

    fun deleteNotebook(notebookId: String, onDeleted: (() -> Unit)? = null) {
        viewModelScope.launch {
            if (_uiState.value.activeNotebook?.id == notebookId) {
                stopGeneration()
            }
            withContext(Dispatchers.IO) { repository.deleteNotebook(notebookId) }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                val wasActive = state.activeNotebook?.id == notebookId
                state.copy(
                    notebooks = list,
                    activeNotebook = if (wasActive) null else state.activeNotebook,
                    activeConversation = if (wasActive) null else state.activeConversation,
                    activeBranch = if (wasActive) emptyList() else state.activeBranch,
                    selectedNoteId = if (wasActive) null else state.selectedNoteId,
                    previewSource = if (wasActive) null else state.previewSource
                )
            }
            onDeleted?.invoke()
        }
    }

    // -------------------------------------------------------------------------
    // Sources
    // -------------------------------------------------------------------------

    fun addFileSource(attachment: Attachment, title: String? = null) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val textLen = attachment.extractedTextPreview?.length ?: 0
            val source = NotebookSource(
                id = UUID.randomUUID().toString(),
                notebookId = nbId,
                origin = NotebookSourceOrigin.FILE,
                title = title?.trim()?.takeIf { it.isNotEmpty() } ?: attachment.name,
                enabled = true,
                parseStatus = attachment.extractionStatus,
                attachment = attachment,
                charCount = textLen,
                estimatedTokens = Limits.estimateTokens(textLen),
                createdAt = now,
                updatedAt = now
            )
            val updated = withContext(Dispatchers.IO) { repository.addSource(nbId, source) }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook
                )
            }
        }
    }

    fun addTextSource(title: String, text: String) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        val cleanTitle = title.trim().ifEmpty { "文本来源" }

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val source = NotebookSource(
                id = UUID.randomUUID().toString(),
                notebookId = nbId,
                origin = NotebookSourceOrigin.TEXT,
                title = cleanTitle,
                enabled = true,
                parseStatus = AttachmentExtractionStatus.READY,
                inlineText = cleanText,
                charCount = cleanText.length,
                estimatedTokens = Limits.estimateTokens(cleanText.length),
                createdAt = now,
                updatedAt = now
            )
            val updated = withContext(Dispatchers.IO) { repository.addSource(nbId, source) }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook
                )
            }
        }
    }

    fun toggleSource(sourceId: String, enabled: Boolean? = null) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.toggleSource(nbId, sourceId, enabled)
            }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook
                )
            }
        }
    }

    fun deleteSource(sourceId: String) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { repository.deleteSource(nbId, sourceId) }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook,
                    previewSource = if (state.previewSource?.id == sourceId) null else state.previewSource
                )
            }
        }
    }

    /**
     * Resolves a 1-based citation index `[1]`, `[2]`, ... against enabled sources in the active notebook.
     */
    fun resolveCitationSource(oneBasedIndex: Int): NotebookSource? {
        if (oneBasedIndex <= 0) return null
        val enabledSources = _uiState.value.activeNotebook?.sources?.filter { it.enabled }.orEmpty()
        return enabledSources.getOrNull(oneBasedIndex - 1)
    }

    // -------------------------------------------------------------------------
    // Notebook Chat & Streaming (16ms batched)
    // -------------------------------------------------------------------------

    fun selectOrCreateNotebookChat(conversationId: String? = null) {
        val nb = _uiState.value.activeNotebook ?: return
        viewModelScope.launch {
            val state = _uiState.value
            val conv = if (!conversationId.isNullOrBlank()) {
                withContext(Dispatchers.IO) { repository.getConversation(conversationId) }
            } else {
                val existingId = nb.conversationIds.lastOrNull()
                existingId?.let { withContext(Dispatchers.IO) { repository.getConversation(it) } }
            } ?: withContext(Dispatchers.IO) {
                repository.createConversation(
                    title = "${nb.title} · 对话",
                    notebookId = nb.id,
                    providerId = state.activeProviderId,
                    modelId = state.activeModelId
                )
            }
            val reloadedNb = withContext(Dispatchers.IO) { repository.getNotebook(nb.id) }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { s ->
                s.copy(
                    notebooks = list,
                    activeNotebook = reloadedNb ?: s.activeNotebook,
                    activeConversation = conv,
                    activeBranch = BranchResolver.resolveActiveBranch(conv.messages)
                )
            }
        }
    }

    fun sendNotebookMessage(text: String? = null) {
        val state = _uiState.value
        val nb = state.activeNotebook ?: return
        if (state.isStreaming) return

        val prompt = (text ?: state.draftText).trim()
        if (prompt.isEmpty()) return

        val providerId = state.activeProviderId
        val modelId = state.activeModelId
        if (providerId.isNullOrBlank() || modelId.isNullOrBlank()) {
            _uiState.update {
                it.copy(errorBanner = ErrorBannerState("请先在设置中配置并启用模型服务商"))
            }
            return
        }

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val conversation = state.activeConversation ?: withContext(Dispatchers.IO) {
                repository.createConversation(
                    title = "${nb.title} · 对话",
                    notebookId = nb.id,
                    providerId = providerId,
                    modelId = modelId
                )
            }

            val parentItem = BranchResolver.resolveActiveBranch(conversation.messages).lastOrNull()
            val userVersionId = UUID.randomUUID().toString()
            val userMessageId = UUID.randomUUID().toString()
            val userMessage = Message(
                id = userMessageId,
                conversationId = conversation.id,
                role = MessageRole.USER,
                parentMessageId = parentItem?.message?.id,
                parentVersionId = parentItem?.activeVersion?.id,
                versions = listOf(
                    MessageVersion(
                        id = userVersionId,
                        content = prompt,
                        status = MessageStatus.COMPLETED,
                        createdAt = now,
                        updatedAt = now
                    )
                ),
                activeVersionIndex = 0,
                createdAt = now
            )

            val assistantVersionId = UUID.randomUUID().toString()
            val assistantMessageId = UUID.randomUUID().toString()
            val assistantMessage = Message(
                id = assistantMessageId,
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                parentMessageId = userMessageId,
                parentVersionId = userVersionId,
                versions = listOf(
                    MessageVersion(
                        id = assistantVersionId,
                        content = "",
                        modelId = modelId,
                        providerId = providerId,
                        status = MessageStatus.STREAMING,
                        createdAt = now,
                        updatedAt = now
                    )
                ),
                activeVersionIndex = 0,
                createdAt = now
            )

            val savedConv = withContext(Dispatchers.IO) {
                repository.appendMessage(conversation.id, userMessage)
                repository.appendMessage(conversation.id, assistantMessage)
            } ?: return@launch

            val reloadedNb = withContext(Dispatchers.IO) { repository.getNotebook(nb.id) }
            val requestId = UUID.randomUUID().toString()

            _uiState.update { s ->
                s.copy(
                    activeNotebook = reloadedNb ?: s.activeNotebook,
                    activeConversation = savedConv,
                    activeBranch = BranchResolver.resolveActiveBranch(savedConv.messages),
                    draftText = "",
                    streamingState = NotebookStreamingState(
                        phase = StreamPhase.CONNECTING,
                        streamingMessageId = assistantMessageId,
                        activeRequestId = requestId
                    ),
                    errorBanner = null
                )
            }

            launchStream(
                requestId = requestId,
                conversationId = savedConv.id,
                assistantMessageId = assistantMessageId,
                assistantVersionId = assistantVersionId,
                providerId = providerId,
                modelId = modelId
            )
        }
    }

    fun stopGeneration() {
        val requestId = _uiState.value.streamingState.activeRequestId ?: return
        streamManager.cancelStream(requestId)
        flushJob?.cancel()
        flushJob = null

        val convId = _uiState.value.activeConversation?.id
        val msgId = _uiState.value.streamingState.streamingMessageId
        _uiState.update { it.copy(streamingState = NotebookStreamingState()) }

        if (convId != null && msgId != null) {
            viewModelScope.launch {
                val conv = withContext(Dispatchers.IO) { repository.getConversation(convId) } ?: return@launch
                val msg = conv.messages.firstOrNull { it.id == msgId } ?: return@launch
                val verId = msg.activeVersion().id
                val updated = withContext(Dispatchers.IO) {
                    repository.updateMessageVersion(convId, msgId, verId) { v ->
                        v.copy(status = MessageStatus.ABORTED)
                    }
                }
                if (updated != null) {
                    _uiState.update { s ->
                        s.copy(
                            activeConversation = updated,
                            activeBranch = BranchResolver.resolveActiveBranch(updated.messages)
                        )
                    }
                }
            }
        }
    }

    fun regenerate(assistantMessageId: String) {
        val state = _uiState.value
        val conv = state.activeConversation ?: return
        if (state.isStreaming) return

        val providerId = state.activeProviderId ?: return
        val modelId = state.activeModelId ?: return

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val newVersionId = UUID.randomUUID().toString()
            val newVersion = MessageVersion(
                id = newVersionId,
                content = "",
                modelId = modelId,
                providerId = providerId,
                status = MessageStatus.STREAMING,
                createdAt = now,
                updatedAt = now
            )
            val updated = withContext(Dispatchers.IO) {
                repository.addVersion(conv.id, assistantMessageId, newVersion, setActive = true)
            } ?: return@launch

            val requestId = UUID.randomUUID().toString()
            _uiState.update { s ->
                s.copy(
                    activeConversation = updated,
                    activeBranch = BranchResolver.resolveActiveBranch(updated.messages),
                    streamingState = NotebookStreamingState(
                        phase = StreamPhase.CONNECTING,
                        streamingMessageId = assistantMessageId,
                        activeRequestId = requestId
                    ),
                    errorBanner = null
                )
            }

            launchStream(
                requestId = requestId,
                conversationId = updated.id,
                assistantMessageId = assistantMessageId,
                assistantVersionId = newVersionId,
                providerId = providerId,
                modelId = modelId
            )
        }
    }

    fun switchVersion(messageId: String, versionIndex: Int) {
        val convId = _uiState.value.activeConversation?.id ?: return
        if (_uiState.value.isStreaming) return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.switchVersion(convId, messageId, versionIndex)
            } ?: return@launch
            _uiState.update { s ->
                s.copy(
                    activeConversation = updated,
                    activeBranch = BranchResolver.resolveActiveBranch(updated.messages)
                )
            }
        }
    }

    private fun launchStream(
        requestId: String,
        conversationId: String,
        assistantMessageId: String,
        assistantVersionId: String,
        providerId: String,
        modelId: String
    ) {
        startBatchFlusher(conversationId, assistantMessageId, assistantVersionId)

        streamManager.startStream(
            params = StreamStartParams(
                requestId = requestId,
                conversationId = conversationId,
                messageId = assistantMessageId,
                versionId = assistantVersionId,
                providerId = providerId,
                modelId = modelId,
                excludeAssistantMessageId = assistantMessageId
            )
        ) { event ->
            when (event) {
                is StreamChunkEvent.Start -> Unit
                is StreamChunkEvent.Status -> {
                    _uiState.update { s ->
                        s.copy(streamingState = s.streamingState.copy(phase = event.phase))
                    }
                }
                is StreamChunkEvent.ThinkingDelta -> {
                    deltaMutex.withLock { pendingThinkingDelta.append(event.delta) }
                }
                is StreamChunkEvent.TextDelta -> {
                    deltaMutex.withLock { pendingTextDelta.append(event.delta) }
                }
                is StreamChunkEvent.ThoughtSignature -> {
                    deltaMutex.withLock { pendingThoughtSignature = event.signature }
                }
                is StreamChunkEvent.Usage -> {
                    deltaMutex.withLock { pendingUsage = event.usage }
                }
                is StreamChunkEvent.Done -> {
                    flushPendingDeltas(conversationId, assistantMessageId, assistantVersionId)
                    flushJob?.cancel()
                    flushJob = null
                    val finalStatus = event.status
                    val saved = withContext(Dispatchers.IO) {
                        repository.updateMessageVersion(conversationId, assistantMessageId, assistantVersionId) { v ->
                            v.copy(
                                status = finalStatus,
                                thinkingDurationMs = event.thinkingDurationMs ?: v.thinkingDurationMs,
                                responseDurationMs = event.responseDurationMs ?: v.responseDurationMs
                            )
                        }
                    }
                    _uiState.update { s ->
                        val nextConv = saved ?: s.activeConversation
                        s.copy(
                            activeConversation = nextConv,
                            activeBranch = nextConv?.let { BranchResolver.resolveActiveBranch(it.messages) }.orEmpty(),
                            streamingState = NotebookStreamingState(phase = StreamPhase.COMPLETED)
                        )
                    }
                }
                is StreamChunkEvent.Error -> {
                    flushPendingDeltas(conversationId, assistantMessageId, assistantVersionId)
                    flushJob?.cancel()
                    flushJob = null
                    val saved = withContext(Dispatchers.IO) {
                        repository.updateMessageVersion(conversationId, assistantMessageId, assistantVersionId) { v ->
                            v.copy(status = MessageStatus.ERROR, errorMessage = event.message)
                        }
                    }
                    _uiState.update { s ->
                        val nextConv = saved ?: s.activeConversation
                        s.copy(
                            activeConversation = nextConv,
                            activeBranch = nextConv?.let { BranchResolver.resolveActiveBranch(it.messages) }.orEmpty(),
                            streamingState = NotebookStreamingState(phase = StreamPhase.ERROR),
                            errorBanner = ErrorBannerState(event.message, event.statusCode)
                        )
                    }
                }
            }
        }
    }

    private fun startBatchFlusher(
        conversationId: String,
        messageId: String,
        versionId: String
    ) {
        flushJob?.cancel()
        flushJob = viewModelScope.launch {
            while (isActive) {
                delay(16L)
                flushPendingDeltas(conversationId, messageId, versionId)
            }
        }
    }

    private suspend fun flushPendingDeltas(
        conversationId: String,
        messageId: String,
        versionId: String
    ) {
        val textDelta: String
        val thinkingDelta: String
        val signature: String?
        val usage: TokenUsage?
        deltaMutex.withLock {
            textDelta = pendingTextDelta.toString()
            thinkingDelta = pendingThinkingDelta.toString()
            signature = pendingThoughtSignature
            usage = pendingUsage
            pendingTextDelta.setLength(0)
            pendingThinkingDelta.setLength(0)
            pendingThoughtSignature = null
            pendingUsage = null
        }
        if (textDelta.isEmpty() && thinkingDelta.isEmpty() && signature == null && usage == null) {
            return
        }

        _uiState.update { state ->
            val conv = state.activeConversation
            if (conv == null || conv.id != conversationId) return@update state
            val updatedMessages = conv.messages.map { msg ->
                if (msg.id != messageId) {
                    msg
                } else {
                    msg.copy(
                        versions = msg.versions.map { ver ->
                            if (ver.id != versionId) {
                                ver
                            } else {
                                ver.copy(
                                    content = ver.content + textDelta,
                                    thinkingContent = (ver.thinkingContent.orEmpty() + thinkingDelta).ifEmpty { null },
                                    thoughtSignature = signature ?: ver.thoughtSignature,
                                    usage = usage ?: ver.usage
                                )
                            }
                        }
                    )
                }
            }
            val updatedConv = conv.copy(messages = updatedMessages)
            state.copy(
                activeConversation = updatedConv,
                activeBranch = BranchResolver.resolveActiveBranch(updatedConv.messages)
            )
        }

        withContext(Dispatchers.IO) {
            repository.updateMessageVersion(conversationId, messageId, versionId) { ver ->
                ver.copy(
                    content = ver.content + textDelta,
                    thinkingContent = (ver.thinkingContent.orEmpty() + thinkingDelta).ifEmpty { null },
                    thoughtSignature = signature ?: ver.thoughtSignature,
                    usage = usage ?: ver.usage
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Notes & Promote-to-Source
    // -------------------------------------------------------------------------

    fun saveAiReplyToNote(
        notebookId: String,
        title: String,
        content: String,
        sourceMessageRef: SourceMessageRef? = null,
        onSaved: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                repository.createNote(
                    notebookId = notebookId,
                    title = title.trim().ifEmpty { "AI 回复笔记" },
                    content = content,
                    origin = NotebookNoteOrigin.AI_REPLY,
                    sourceMessageRef = sourceMessageRef
                )
            }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                val isActive = state.activeNotebook?.id == notebookId
                state.copy(
                    notebooks = list,
                    activeNotebook = if (isActive && result != null) result.first else state.activeNotebook,
                    selectedNoteId = if (isActive && result != null) result.second.id else state.selectedNoteId
                )
            }
            onSaved?.invoke()
        }
    }

    fun createNote(
        title: String,
        content: String = "",
        origin: NotebookNoteOrigin = NotebookNoteOrigin.MANUAL,
        sourceMessageRef: SourceMessageRef? = null
    ) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                repository.createNote(
                    notebookId = nbId,
                    title = title.trim().ifEmpty { "未命名笔记" },
                    content = content,
                    origin = origin,
                    sourceMessageRef = sourceMessageRef
                )
            }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = result?.first ?: state.activeNotebook,
                    selectedNoteId = result?.second?.id ?: state.selectedNoteId
                )
            }
        }
    }

    fun updateNote(
        noteId: String,
        title: String? = null,
        content: String? = null,
        pinned: Boolean? = null
    ) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.updateNote(nbId, noteId) { note ->
                    note.copy(
                        title = title ?: note.title,
                        content = content ?: note.content,
                        pinned = pinned ?: note.pinned
                    )
                }
            }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook
                )
            }
        }
    }

    fun deleteNote(noteId: String) {
        val nbId = _uiState.value.activeNotebook?.id ?: return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { repository.deleteNote(nbId, noteId) }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                val nextSelected = if (state.selectedNoteId == noteId) {
                    updated?.notes?.firstOrNull()?.id
                } else {
                    state.selectedNoteId
                }
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook,
                    selectedNoteId = nextSelected
                )
            }
        }
    }

    fun promoteOrSyncNoteToSource(noteId: String) {
        val nb = _uiState.value.activeNotebook ?: return
        val note = nb.notes.firstOrNull { it.id == noteId } ?: return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                if (note.promotedSourceId != null) {
                    repository.syncPromotedSource(nb.id, noteId)
                } else {
                    repository.promoteToSource(nb.id, noteId)?.first
                }
            }
            val list = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { state ->
                state.copy(
                    notebooks = list,
                    activeNotebook = updated ?: state.activeNotebook
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Export (Markdown & ZIP)
    // -------------------------------------------------------------------------

    suspend fun exportNotebookMarkdown(notebookId: String? = null): String? = withContext(Dispatchers.IO) {
        val nb = if (notebookId != null) {
            repository.getNotebook(notebookId)
        } else {
            _uiState.value.activeNotebook
        } ?: return@withContext null

        buildNotebookMarkdown(nb)
    }

    suspend fun exportNotebookZip(outputFile: File, notebookId: String? = null): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val nb = if (notebookId != null) {
                    repository.getNotebook(notebookId)
                } else {
                    _uiState.value.activeNotebook
                } ?: error("未找到要导出的笔记本")

                outputFile.parentFile?.mkdirs()
                ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
                    fun writeEntry(name: String, text: String) {
                        zos.putNextEntry(ZipEntry(name))
                        zos.write(text.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }

                    writeEntry("notebook.md", buildNotebookMarkdown(nb))
                    writeEntry("metadata.json", exportJson.encodeToString(nb))

                    nb.sources.forEachIndexed { idx, src ->
                        val safeName = sanitizeFilename("${idx + 1}_${src.title}")
                        val body = src.inlineText
                            ?: src.attachment?.extractedTextPreview
                            ?: "(二进制附件: ${src.attachment?.name.orEmpty()})"
                        writeEntry("sources/$safeName.md", "# ${src.title}\n\n$body\n")
                    }

                    nb.notes.forEachIndexed { idx, note ->
                        val safeName = sanitizeFilename("${idx + 1}_${note.title}")
                        writeEntry("notes/$safeName.md", "# ${note.title}\n\n${note.content}\n")
                    }
                }
                outputFile
            }
        }

    private fun buildNotebookMarkdown(nb: Notebook): String = buildString {
        appendLine("# ${nb.title}")
        if (nb.description.isNotBlank()) {
            appendLine()
            appendLine(nb.description)
        }
        appendLine()
        appendLine("## 来源 (${nb.sources.size})")
        if (nb.sources.isEmpty()) {
            appendLine("- 暂无来源")
        } else {
            nb.sources.forEachIndexed { idx, src ->
                val stateTag = if (src.enabled) "已启用" else "已停用"
                appendLine("### [${idx + 1}] ${src.title} ($stateTag)")
                val body = src.inlineText ?: src.attachment?.extractedTextPreview
                if (!body.isNullOrBlank()) {
                    appendLine(body)
                }
                appendLine()
            }
        }

        appendLine("## 笔记 (${nb.notes.size})")
        if (nb.notes.isEmpty()) {
            appendLine("- 暂无笔记")
        } else {
            nb.notes.forEach { note ->
                appendLine("### ${note.title}")
                appendLine(note.content)
                appendLine()
            }
        }
    }

    private fun sanitizeFilename(raw: String): String =
        raw.replace(Regex("[^\\w\\u4e00-\\u9fa5.-]+"), "_").take(64).ifBlank { "item" }

    private fun resolveProviderAndModel(
        providers: List<ProviderConfig>,
        preferredProviderId: String?,
        preferredModelId: String?
    ): Pair<String?, String?> {
        val enabledProviders = providers.filter { it.enabled && it.models.any { m -> m.enabled } }
        val selectedProvider = enabledProviders.firstOrNull { it.id == preferredProviderId }
            ?: enabledProviders.firstOrNull()
        val selectedModel = selectedProvider?.models?.firstOrNull { it.enabled && it.id == preferredModelId }
            ?: selectedProvider?.models?.firstOrNull { it.enabled }
        return selectedProvider?.id to selectedModel?.id
    }

    override fun onCleared() {
        super.onCleared()
        flushJob?.cancel()
        _uiState.value.streamingState.activeRequestId?.let { streamManager.cancelStream(it) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return NotebookViewModel(
                        repository = container.repository,
                        streamManager = container.streamManager
                    ) as T
                }
            }
    }
}
