package com.geminidesktop.android.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.geminidesktop.android.data.api.StreamManager
import com.geminidesktop.android.data.api.StreamStartParams
import com.geminidesktop.android.data.api.TitleGenerator
import com.geminidesktop.android.data.search.cn.CnBlindspotSearchCoordinator
import com.geminidesktop.android.data.search.cn.CnPreSearchPipeline
import com.geminidesktop.android.data.memory.CrossChatRecallPipeline
import com.geminidesktop.android.data.memory.MemoryExtractor
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.data.storage.SearchEngine
import com.geminidesktop.android.di.AppContainer
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.ConversationSummary
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.NotebookSummary
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.StreamChunkEvent
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.domain.model.TokenUsage
import com.geminidesktop.android.domain.protocol.BranchResolver
import com.geminidesktop.android.domain.protocol.ResolvedBranchItem
import com.geminidesktop.android.ui.drawer.DrawerChatFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.AppIdGenerator
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ErrorBannerState(
    val message: String,
    val statusCode: Int? = null
)

data class ChatUiState(
    val isWorkspaceLoaded: Boolean = false,
    val conversations: List<ConversationSummary> = emptyList(),
    val activeConversation: Conversation? = null,
    val activeBranch: List<ResolvedBranchItem> = emptyList(),
    val notebooks: List<NotebookSummary> = emptyList(),
    val providers: List<ProviderConfig> = emptyList(),
    val activeProviderId: String? = null,
    val activeModelId: String? = null,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val settings: AppSettings = AppSettings(),
    val draftText: String = "",
    val pendingAttachments: List<Attachment> = emptyList(),
    val streamPhase: StreamPhase = StreamPhase.IDLE,
    val streamingMessageId: String? = null,
    val activeRequestId: String? = null,
    val drawerOpen: Boolean = false,
    val drawerFilter: DrawerChatFilter = DrawerChatFilter.ALL,
    val cnSearchNotice: String? = null,
    val errorBanner: ErrorBannerState? = null
) {
    val activeBranchMessages: List<Message>
        get() = activeBranch.map { it.message }

    val cnSearchMode: CnSearchMode
        get() = settings.cnSearch.mode

    val isStreaming: Boolean
        get() = streamPhase == StreamPhase.CONNECTING ||
            streamPhase == StreamPhase.SEARCHING ||
            streamPhase == StreamPhase.UPLOADING ||
            streamPhase == StreamPhase.THINKING ||
            streamPhase == StreamPhase.STREAMING

    val canSend: Boolean
        get() = !isStreaming && (draftText.isNotBlank() || pendingAttachments.isNotEmpty())

    val hasConfiguredProvider: Boolean
        get() = providers.any { provider ->
            provider.enabled &&
                provider.models.any { it.enabled } &&
                (provider.hasApiKey || provider.protocol == ProviderProtocol.OPENAI_COMPATIBLE)
        }

    val activeModelDisplayName: String
        get() {
            val provider = providers.firstOrNull { it.id == activeProviderId }
            val model = provider?.models?.firstOrNull { it.id == activeModelId }
            val raw = model?.effectiveDisplayName?.takeIf { it.isNotBlank() }
                ?: activeModelId?.takeIf { it.isNotBlank() }
                ?: "Gemini"
            return com.geminidesktop.android.domain.model.normalizeModelDisplayName(raw)
        }

    val effectiveThinkingMode: ThinkingMode
        get() = ThinkingPolicy.coerceForModel(thinkingMode, activeModelId)

    val supportedThinkingModes: List<ThinkingMode>
        get() = ThinkingPolicy.supportedModesFor(activeModelId)
}

/**
 * Primary chat state holder managing conversations, branching, streaming with 16ms delta batching,
 * title auto-generation, model/thinking selection, and drawer actions.
 */
class ChatViewModel(
    private val repository: LocalRepository,
    private val streamManager: StreamManager,
    private val titleGenerator: TitleGenerator,
    private val cnSearchCoordinator: CnBlindspotSearchCoordinator = CnBlindspotSearchCoordinator(),
    private val searchEngine: SearchEngine = SearchEngine(repository),
    private val memoryExtractor: MemoryExtractor? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val crossChatRecallPipeline = CrossChatRecallPipeline(searchEngine)

    private val cnPreSearchPipeline = CnPreSearchPipeline { rawQuery, cnConfig ->
        cnSearchCoordinator.search(
            rawUserInput = rawQuery,
            enabledEngines = cnConfig.enabledEngineSet,
            totalTimeoutMsOverride = cnConfig.normalizedTimeoutMs
        )
    }
    private var activePipelineJob: Job? = null

    // 16ms delta batching buffer for smooth 60fps streaming updates
    private val deltaMutex = Mutex()
    private val pendingTextDelta = StringBuilder()
    private val pendingThinkingDelta = StringBuilder()
    private var pendingThoughtSignature: String? = null
    private var pendingUsage: TokenUsage? = null
    private var flushJob: Job? = null

    private data class WorkspaceSnapshot(
        val settings: AppSettings,
        val providers: List<ProviderConfig>,
        val conversations: List<ConversationSummary>,
        val notebooks: List<NotebookSummary>,
        val activeConversation: Conversation?
    )

    init {
        refreshWorkspace()
    }

    fun refreshWorkspace() {
        viewModelScope.launch {
            val currentActiveId = _uiState.value.activeConversation?.id
            val snapshot = runCatching {
                withContext(Dispatchers.IO) {
                    val settings = repository.getSettings()
                    val providers = repository.listProviders()
                    val conversations = repository.listConversations()
                    val notebooks = repository.listNotebooks()
                    val reloadedActive = if (currentActiveId != null) {
                        repository.getConversation(currentActiveId)
                    } else {
                        null
                    }
                    WorkspaceSnapshot(
                        settings = settings,
                        providers = providers,
                        conversations = conversations,
                        notebooks = notebooks,
                        activeConversation = reloadedActive
                    )
                }
            }.getOrNull()

            if (snapshot == null) {
                _uiState.update { state -> state.copy(isWorkspaceLoaded = true) }
                return@launch
            }

            val (resolvedProviderId, resolvedModelId) = resolveProviderAndModel(
                providers = snapshot.providers,
                preferredProviderId = snapshot.activeConversation?.providerId ?: snapshot.settings.activeProviderId,
                preferredModelId = snapshot.activeConversation?.modelId ?: snapshot.settings.activeModelId
            )

            _uiState.update { state ->
                state.copy(
                    isWorkspaceLoaded = true,
                    settings = snapshot.settings,
                    providers = snapshot.providers,
                    conversations = snapshot.conversations,
                    notebooks = snapshot.notebooks,
                    activeConversation = snapshot.activeConversation,
                    activeBranch = snapshot.activeConversation?.let { BranchResolver.resolveActiveBranch(it.messages) }.orEmpty(),
                    activeProviderId = resolvedProviderId,
                    activeModelId = resolvedModelId,
                    thinkingMode = ThinkingPolicy.coerceForModel(
                        mode = snapshot.settings.generation.thinkingMode,
                        modelId = resolvedModelId
                    )
                )
            }
        }
    }

    fun setDrawerOpen(open: Boolean) {
        _uiState.update { it.copy(drawerOpen = open) }
    }

    fun syncSettingsImmediate(settings: AppSettings) {
        _uiState.update { it.copy(settings = settings) }
    }

    fun setDrawerFilter(filter: DrawerChatFilter) {
        _uiState.update { it.copy(drawerFilter = filter) }
    }

    fun updateDraftText(text: String) {
        _uiState.update { it.copy(draftText = text) }
    }

    fun addPendingAttachments(attachments: List<Attachment>) {
        if (attachments.isEmpty()) return
        _uiState.update { state ->
            val existingIds = state.pendingAttachments.mapTo(mutableSetOf()) { it.id }
            val merged = state.pendingAttachments + attachments.filterNot { it.id in existingIds }
            state.copy(pendingAttachments = merged)
        }
    }

    fun removePendingAttachment(attachmentId: String) {
        _uiState.update { state ->
            state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.id == attachmentId })
        }
    }

    fun dismissErrorBanner() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun selectModelAndThinking(
        providerId: String? = null,
        modelId: String? = null,
        thinkingMode: ThinkingMode? = null
    ) {
        val current = _uiState.value
        val nextProviderId = providerId ?: current.activeProviderId
        val nextModelId = modelId ?: current.activeModelId
        val nextThinking = ThinkingPolicy.coerceForModel(
            mode = thinkingMode ?: current.thinkingMode,
            modelId = nextModelId
        )

        _uiState.update { state ->
            state.copy(
                activeProviderId = nextProviderId,
                activeModelId = nextModelId,
                thinkingMode = nextThinking,
                settings = state.settings.copy(
                    activeProviderId = nextProviderId,
                    activeModelId = nextModelId,
                    generation = state.settings.generation.copy(thinkingMode = nextThinking)
                )
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            repository.updateSettings { s ->
                s.copy(
                    activeProviderId = nextProviderId,
                    activeModelId = nextModelId,
                    generation = s.generation.copy(thinkingMode = nextThinking)
                )
            }
            val activeId = current.activeConversation?.id
            if (activeId != null && (providerId != null || modelId != null)) {
                repository.updateConversation(activeId) { conv ->
                    conv.copy(
                        providerId = nextProviderId,
                        modelId = nextModelId
                    )
                }
            }
        }
    }

    fun renameModel(providerId: String, modelId: String, customDisplayName: String?) {
        val normalized = customDisplayName?.trim()?.takeIf { it.isNotEmpty() }
        val now = AppClock.nowEpochMillis()
        _uiState.update { state ->
            state.copy(
                providers = state.providers.map { provider ->
                    if (provider.id != providerId) {
                        provider
                    } else {
                        provider.copy(
                            models = provider.models.map { model ->
                                if (model.id == modelId) {
                                    model.copy(customDisplayName = normalized)
                                } else {
                                    model
                                }
                            },
                            updatedAt = now
                        )
                    }
                }
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.getProvider(providerId) ?: return@launch
            val updated = existing.copy(
                models = existing.models.map { model ->
                    if (model.id == modelId) {
                        model.copy(customDisplayName = normalized)
                    } else {
                        model
                    }
                },
                updatedAt = now
            )
            repository.saveProvider(updated)
            val refreshed = repository.listProviders()
            _uiState.update { it.copy(providers = refreshed) }
        }
    }

    fun newChat(notebookId: String? = null) {
        stopGeneration()
        _uiState.update { state ->
            state.copy(
                activeConversation = null,
                activeBranch = emptyList(),
                draftText = "",
                pendingAttachments = emptyList(),
                errorBanner = null,
                drawerOpen = false
            )
        }
        if (notebookId != null) {
            viewModelScope.launch {
                val state = _uiState.value
                val created = withContext(Dispatchers.IO) {
                    repository.createConversation(
                        title = "新对话",
                        notebookId = notebookId,
                        providerId = state.activeProviderId,
                        modelId = state.activeModelId
                    )
                }
                val conversations = withContext(Dispatchers.IO) { repository.listConversations() }
                _uiState.update {
                    it.copy(
                        conversations = conversations,
                        activeConversation = created,
                        activeBranch = emptyList()
                    )
                }
            }
        }
    }

    fun selectConversation(conversationId: String) {
        if (_uiState.value.activeConversation?.id == conversationId) {
            _uiState.update { it.copy(drawerOpen = false) }
            return
        }
        stopGeneration()
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repository.getConversation(conversationId) }
                ?: return@launch
            val branch = BranchResolver.resolveActiveBranch(loaded.messages)
            _uiState.update { state ->
                val (provId, modId) = resolveProviderAndModel(
                    providers = state.providers,
                    preferredProviderId = loaded.providerId ?: state.activeProviderId,
                    preferredModelId = loaded.modelId ?: state.activeModelId
                )
                state.copy(
                    activeConversation = loaded,
                    activeBranch = branch,
                    activeProviderId = provId,
                    activeModelId = modId,
                    thinkingMode = ThinkingPolicy.coerceForModel(state.thinkingMode, modId),
                    errorBanner = null,
                    drawerOpen = false
                )
            }
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.updateConversation(conversationId) { it.copy(title = trimmed) }
            }
            val list = withContext(Dispatchers.IO) { repository.listConversations() }
            _uiState.update { state ->
                state.copy(
                    conversations = list,
                    activeConversation = if (state.activeConversation?.id == conversationId) {
                        updated ?: state.activeConversation
                    } else {
                        state.activeConversation
                    }
                )
            }
        }
    }

    fun togglePinConversation(conversationId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.updateConversation(conversationId) { it.copy(pinned = !it.pinned) }
            }
            val list = withContext(Dispatchers.IO) { repository.listConversations() }
            _uiState.update { state ->
                state.copy(
                    conversations = list,
                    activeConversation = if (state.activeConversation?.id == conversationId) {
                        updated ?: state.activeConversation
                    } else {
                        state.activeConversation
                    }
                )
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        if (_uiState.value.activeConversation?.id == conversationId) {
            stopGeneration()
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.deleteConversation(conversationId) }
            val list = withContext(Dispatchers.IO) { repository.listConversations() }
            _uiState.update { state ->
                val wasActive = state.activeConversation?.id == conversationId
                state.copy(
                    conversations = list,
                    activeConversation = if (wasActive) null else state.activeConversation,
                    activeBranch = if (wasActive) emptyList() else state.activeBranch,
                    errorBanner = if (wasActive) null else state.errorBanner
                )
            }
        }
    }

    fun togglePinNotebook(notebookId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.updateNotebook(notebookId) { it.copy(pinned = !it.pinned) }
            }
            val notebooks = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { it.copy(notebooks = notebooks) }
        }
    }

    fun renameNotebook(notebookId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.updateNotebook(notebookId) { it.copy(title = trimmed) }
            }
            val notebooks = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { it.copy(notebooks = notebooks) }
        }
    }

    fun deleteNotebook(notebookId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.deleteNotebook(notebookId) }
            val notebooks = withContext(Dispatchers.IO) { repository.listNotebooks() }
            _uiState.update { it.copy(notebooks = notebooks) }
        }
    }

    fun sendMessage() {
        val state = _uiState.value
        val text = state.draftText.trim()
        val attachments = state.pendingAttachments
        if (state.isStreaming || (text.isEmpty() && attachments.isEmpty())) return

        val providerId = state.activeProviderId
        val modelId = state.activeModelId
        if (providerId.isNullOrBlank() || modelId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    errorBanner = ErrorBannerState(
                        message = "请先在设置中配置至少一个可用的模型服务商和 API Key。",
                        statusCode = 401
                    )
                )
            }
            return
        }

        // Clear composer immediately for responsive UX
        _uiState.update {
            it.copy(
                draftText = "",
                pendingAttachments = emptyList(),
                errorBanner = null
            )
        }

        viewModelScope.launch {
            val now = AppClock.nowEpochMillis()
            val isNewConversation = state.activeConversation == null
            var conversation = state.activeConversation ?: withContext(Dispatchers.IO) {
                repository.createConversation(
                    title = titleGenerator.fallbackTitle(text.ifBlank { attachments.firstOrNull()?.name.orEmpty() }),
                    providerId = providerId,
                    modelId = modelId
                )
            }

            val currentBranch = BranchResolver.resolveActiveBranch(conversation.messages)
            val parentItem = currentBranch.lastOrNull()

            val userMsgId = AppIdGenerator.randomUuid()
            val userVerId = AppIdGenerator.randomUuid()
            val userMessage = Message(
                id = userMsgId,
                conversationId = conversation.id,
                parentMessageId = parentItem?.message?.id,
                parentVersionId = parentItem?.activeVersion?.id,
                role = MessageRole.USER,
                versions = listOf(
                    MessageVersion(
                        id = userVerId,
                        content = text,
                        attachments = attachments,
                        status = MessageStatus.COMPLETED,
                        createdAt = now,
                        updatedAt = now
                    )
                ),
                activeVersionIndex = 0,
                createdAt = now
            )

            val assistantMsgId = AppIdGenerator.randomUuid()
            val assistantVerId = AppIdGenerator.randomUuid()
            val assistantMessage = Message(
                id = assistantMsgId,
                conversationId = conversation.id,
                parentMessageId = userMsgId,
                parentVersionId = userVerId,
                role = MessageRole.ASSISTANT,
                versions = listOf(
                    MessageVersion(
                        id = assistantVerId,
                        content = "",
                        providerId = providerId,
                        modelId = modelId,
                        status = MessageStatus.STREAMING,
                        createdAt = now + 1,
                        updatedAt = now + 1
                    )
                ),
                activeVersionIndex = 0,
                createdAt = now + 1
            )

            conversation = withContext(Dispatchers.IO) {
                repository.appendMessage(conversation.id, userMessage)
                repository.appendMessage(conversation.id, assistantMessage)
            } ?: return@launch

            val list = withContext(Dispatchers.IO) { repository.listConversations() }
            _uiState.update { s ->
                s.copy(
                    conversations = list,
                    activeConversation = conversation,
                    activeBranch = BranchResolver.resolveActiveBranch(conversation.messages)
                )
            }

            startAssistantStream(
                conversationId = conversation.id,
                assistantMessageId = assistantMsgId,
                assistantVersionId = assistantVerId,
                providerId = providerId,
                modelId = modelId,
                shouldAutoTitle = isNewConversation && state.settings.generation.autoGenerateTitle,
                firstUserMessage = text,
                targetUserMessageId = userMsgId,
                targetUserVersionId = userVerId,
                targetUserText = text,
                targetUserHasAttachments = attachments.isNotEmpty(),
                runCnPreSearch = true
            )
        }
    }

    fun editAndResend(messageId: String, newContent: String) {
        val trimmed = newContent.trim()
        val state = _uiState.value
        val conversation = state.activeConversation ?: return
        if (trimmed.isEmpty() || state.isStreaming) return

        val providerId = state.activeProviderId ?: return
        val modelId = state.activeModelId ?: return

        viewModelScope.launch {
            val now = AppClock.nowEpochMillis()
            val targetMsg = conversation.messages.firstOrNull { it.id == messageId } ?: return@launch
            val prevAttachments = targetMsg.activeVersion().attachments
            val newUserVersionId = AppIdGenerator.randomUuid()
            val newUserVersion = MessageVersion(
                id = newUserVersionId,
                content = trimmed,
                attachments = prevAttachments,
                status = MessageStatus.COMPLETED,
                createdAt = now,
                updatedAt = now
            )

            val assistantMsgId = AppIdGenerator.randomUuid()
            val assistantVerId = AppIdGenerator.randomUuid()
            val assistantMessage = Message(
                id = assistantMsgId,
                conversationId = conversation.id,
                parentMessageId = messageId,
                parentVersionId = newUserVersionId,
                role = MessageRole.ASSISTANT,
                versions = listOf(
                    MessageVersion(
                        id = assistantVerId,
                        content = "",
                        providerId = providerId,
                        modelId = modelId,
                        status = MessageStatus.STREAMING,
                        createdAt = now + 1,
                        updatedAt = now + 1
                    )
                ),
                activeVersionIndex = 0,
                createdAt = now + 1
            )

            val updated = withContext(Dispatchers.IO) {
                repository.addVersion(conversation.id, messageId, newUserVersion, setActive = true)
                repository.appendMessage(conversation.id, assistantMessage)
            } ?: return@launch

            val list = withContext(Dispatchers.IO) { repository.listConversations() }
            _uiState.update { s ->
                s.copy(
                    conversations = list,
                    activeConversation = updated,
                    activeBranch = BranchResolver.resolveActiveBranch(updated.messages),
                    errorBanner = null
                )
            }

            startAssistantStream(
                conversationId = updated.id,
                assistantMessageId = assistantMsgId,
                assistantVersionId = assistantVerId,
                providerId = providerId,
                modelId = modelId,
                shouldAutoTitle = false,
                firstUserMessage = trimmed,
                targetUserMessageId = messageId,
                targetUserVersionId = newUserVersionId,
                targetUserText = trimmed,
                targetUserHasAttachments = prevAttachments.isNotEmpty(),
                runCnPreSearch = true
            )
        }
    }

    fun regenerate(assistantMessageId: String) {
        val state = _uiState.value
        val conversation = state.activeConversation ?: return
        if (state.isStreaming) return

        val providerId = state.activeProviderId ?: return
        val modelId = state.activeModelId ?: return

        viewModelScope.launch {
            val now = AppClock.nowEpochMillis()
            val parentAssistant = conversation.messages.firstOrNull { it.id == assistantMessageId }
            val previousAssistantMeta = parentAssistant?.activeVersion()?.cnSearchMeta
            val parentUserMsg = parentAssistant?.parentMessageId?.let { pid ->
                conversation.messages.firstOrNull { it.id == pid }
            }
            val parentUserVer = parentUserMsg?.let { uMsg ->
                parentAssistant.parentVersionId?.let { vid ->
                    uMsg.versions.firstOrNull { it.id == vid }
                } ?: uMsg.activeVersion()
            }
            val parentAlreadyHasApiContent = parentUserVer?.apiContent != null

            val newVerId = AppIdGenerator.randomUuid()
            val newVersion = MessageVersion(
                id = newVerId,
                content = "",
                providerId = providerId,
                modelId = modelId,
                status = MessageStatus.STREAMING,
                createdAt = now,
                updatedAt = now,
                cnSearchMeta = if (parentAlreadyHasApiContent) previousAssistantMeta else null
            )

            val updated = withContext(Dispatchers.IO) {
                repository.addVersion(conversation.id, assistantMessageId, newVersion, setActive = true)
            } ?: return@launch

            _uiState.update { s ->
                s.copy(
                    activeConversation = updated,
                    activeBranch = BranchResolver.resolveActiveBranch(updated.messages),
                    errorBanner = null
                )
            }

            val shouldRunPreSearch = !parentAlreadyHasApiContent &&
                parentUserMsg != null &&
                parentUserVer != null &&
                parentUserMsg.role == MessageRole.USER

            startAssistantStream(
                conversationId = updated.id,
                assistantMessageId = assistantMessageId,
                assistantVersionId = newVerId,
                providerId = providerId,
                modelId = modelId,
                shouldAutoTitle = false,
                firstUserMessage = "",
                targetUserMessageId = if (shouldRunPreSearch) parentUserMsg.id else null,
                targetUserVersionId = if (shouldRunPreSearch) parentUserVer.id else null,
                targetUserText = if (shouldRunPreSearch) parentUserVer.content else "",
                targetUserHasAttachments = if (shouldRunPreSearch) parentUserVer.attachments.isNotEmpty() else false,
                runCnPreSearch = shouldRunPreSearch
            )
        }
    }

    fun switchVersion(messageId: String, versionIndex: Int) {
        val conversation = _uiState.value.activeConversation ?: return
        if (_uiState.value.isStreaming) return

        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.switchVersion(conversation.id, messageId, versionIndex)
            } ?: return@launch
            _uiState.update { s ->
                s.copy(
                    activeConversation = updated,
                    activeBranch = BranchResolver.resolveActiveBranch(updated.messages)
                )
            }
        }
    }

    fun stopGeneration() {
        val pipelineJob = activePipelineJob
        activePipelineJob = null
        pipelineJob?.cancel()
        val requestId = _uiState.value.activeRequestId
        if (requestId != null) {
            streamManager.cancelStream(requestId)
        }
        _uiState.update { it.copy(cnSearchNotice = null) }
    }

    fun retryLastError() {
        val branch = _uiState.value.activeBranch
        val lastAssistant = branch.lastOrNull { it.message.role == MessageRole.ASSISTANT }
        if (lastAssistant != null) {
            regenerate(lastAssistant.message.id)
        } else {
            dismissErrorBanner()
        }
    }

    suspend fun formatConversationForShare(conversationId: String): String = withContext(Dispatchers.IO) {
        val conversation = repository.getConversation(conversationId) ?: return@withContext ""
        val branch = BranchResolver.resolveActiveBranch(conversation.messages)
        buildString {
            appendLine("# ${conversation.title}")
            appendLine()
            for (item in branch) {
                val roleLabel = when (item.message.role) {
                    MessageRole.USER -> "用户"
                    MessageRole.ASSISTANT -> "Gemini"
                    MessageRole.SYSTEM -> "系统"
                }
                appendLine("### $roleLabel")
                appendLine(item.activeVersion.content.trim())
                appendLine()
            }
        }.trim()
    }

    private fun startAssistantStream(
        conversationId: String,
        assistantMessageId: String,
        assistantVersionId: String,
        providerId: String,
        modelId: String,
        shouldAutoTitle: Boolean,
        firstUserMessage: String,
        targetUserMessageId: String? = null,
        targetUserVersionId: String? = null,
        targetUserText: String = "",
        targetUserHasAttachments: Boolean = false,
        runCnPreSearch: Boolean = false
    ) {
        activePipelineJob?.cancel()
        val requestId = AppIdGenerator.randomUuid()
        _uiState.update {
            it.copy(
                streamPhase = StreamPhase.CONNECTING,
                streamingMessageId = assistantMessageId,
                activeRequestId = requestId,
                cnSearchNotice = null,
                errorBanner = null
            )
        }

        val pipelineJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            if (runCnPreSearch && targetUserMessageId != null && targetUserVersionId != null) {
                try {
                    val currentSettings = withContext(Dispatchers.IO) {
                        repository.getSettings()
                    }
                    val recallResult = withContext(Dispatchers.IO) {
                        crossChatRecallPipeline.execute(
                            rawUserText = targetUserText,
                            excludeConversationId = conversationId,
                            memorySettings = currentSettings.memory
                        )
                    }
                    val preResult = cnPreSearchPipeline.execute(
                        rawUserText = targetUserText,
                        hasAttachments = targetUserHasAttachments,
                        cnConfig = currentSettings.cnSearch,
                        onNotice = { notice ->
                            _uiState.update { s ->
                                s.copy(
                                    streamPhase = if (notice == CnPreSearchPipeline.NOTICE_SEARCHING) {
                                        StreamPhase.SEARCHING
                                    } else {
                                        StreamPhase.CONNECTING
                                    },
                                    cnSearchNotice = notice
                                )
                            }
                        }
                    )

                    val composedApiContent = buildString {
                        if (preResult.didAttachContext && preResult.apiContent != null) {
                            append(preResult.apiContent)
                        } else if (recallResult.didRecall) {
                            append(targetUserText)
                        }
                        if (recallResult.didRecall && !recallResult.contextBlock.isNullOrBlank()) {
                            if (isNotEmpty()) append("\n\n")
                            append(recallResult.contextBlock)
                        }
                    }.takeIf { it.isNotBlank() }

                    if (composedApiContent != null) {
                        val updatedConv = withContext(Dispatchers.IO) {
                            var latest = repository.updateMessageVersion(
                                conversationId = conversationId,
                                messageId = targetUserMessageId,
                                versionId = targetUserVersionId
                            ) { ver ->
                                ver.copy(apiContent = composedApiContent)
                            }
                            if (preResult.didAttachContext && preResult.cnSearchMeta != null) {
                                latest = repository.updateMessageVersion(
                                    conversationId = conversationId,
                                    messageId = assistantMessageId,
                                    versionId = assistantVersionId
                                ) { ver ->
                                    ver.copy(cnSearchMeta = preResult.cnSearchMeta)
                                } ?: latest
                            }
                            latest
                        }
                        if (updatedConv != null) {
                            _uiState.update { s ->
                                s.copy(
                                    activeConversation = if (s.activeConversation?.id == conversationId) {
                                        updatedConv
                                    } else {
                                        s.activeConversation
                                    },
                                    activeBranch = if (s.activeConversation?.id == conversationId) {
                                        BranchResolver.resolveActiveBranch(updatedConv.messages)
                                    } else {
                                        s.activeBranch
                                    },
                                    streamPhase = StreamPhase.CONNECTING,
                                    cnSearchNotice = null
                                )
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    withContext(NonCancellable) {
                        val persisted = withContext(Dispatchers.IO) {
                            repository.updateMessageVersion(
                                conversationId = conversationId,
                                messageId = assistantMessageId,
                                versionId = assistantVersionId
                            ) { ver ->
                                ver.copy(status = MessageStatus.ABORTED)
                            }
                        }
                        _uiState.update { s ->
                            val isCurrentRequest = s.activeRequestId == requestId
                            s.copy(
                                activeConversation = if (s.activeConversation?.id == conversationId) {
                                    persisted ?: s.activeConversation
                                } else {
                                    s.activeConversation
                                },
                                activeBranch = if (s.activeConversation?.id == conversationId && persisted != null) {
                                    BranchResolver.resolveActiveBranch(persisted.messages)
                                } else {
                                    s.activeBranch
                                },
                                streamPhase = if (isCurrentRequest) StreamPhase.IDLE else s.streamPhase,
                                streamingMessageId = if (isCurrentRequest) null else s.streamingMessageId,
                                activeRequestId = if (isCurrentRequest) null else s.activeRequestId,
                                cnSearchNotice = if (isCurrentRequest) null else s.cnSearchNotice
                            )
                        }
                    }
                    throw ce
                }
            }

            // Start 16ms delta batching loop
            flushJob?.cancel()
            flushJob = viewModelScope.launch {
                while (isActive) {
                    delay(16L)
                    flushBufferedDeltas(conversationId, assistantMessageId, assistantVersionId)
                }
            }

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
                handleStreamEvent(
                    event = event,
                    conversationId = conversationId,
                    assistantMessageId = assistantMessageId,
                    assistantVersionId = assistantVersionId,
                    providerId = providerId,
                    modelId = modelId,
                    shouldAutoTitle = shouldAutoTitle,
                    firstUserMessage = firstUserMessage,
                    turnUserMessage = targetUserText
                )
            }
        }
        activePipelineJob = pipelineJob
        pipelineJob.start()
    }

    private suspend fun handleStreamEvent(
        event: StreamChunkEvent,
        conversationId: String,
        assistantMessageId: String,
        assistantVersionId: String,
        providerId: String,
        modelId: String,
        shouldAutoTitle: Boolean,
        firstUserMessage: String,
        turnUserMessage: String = ""
    ) {
        when (event) {
            is StreamChunkEvent.Start -> Unit
            is StreamChunkEvent.Status -> {
                _uiState.update { it.copy(streamPhase = event.phase) }
            }
            is StreamChunkEvent.ThinkingDelta -> {
                if (_uiState.value.cnSearchNotice != null) {
                    _uiState.update { it.copy(cnSearchNotice = null) }
                }
                deltaMutex.withLock {
                    pendingThinkingDelta.append(event.delta)
                }
            }
            is StreamChunkEvent.TextDelta -> {
                if (_uiState.value.cnSearchNotice != null) {
                    _uiState.update { it.copy(cnSearchNotice = null) }
                }
                deltaMutex.withLock {
                    pendingTextDelta.append(event.delta)
                }
            }
            is StreamChunkEvent.ThoughtSignature -> {
                deltaMutex.withLock {
                    pendingThoughtSignature = event.signature
                }
            }
            is StreamChunkEvent.Usage -> {
                deltaMutex.withLock {
                    pendingUsage = event.usage
                }
            }
            is StreamChunkEvent.Done -> {
                flushJob?.cancel()
                flushBufferedDeltas(conversationId, assistantMessageId, assistantVersionId)

                val finalVersion = _uiState.value.activeConversation
                    ?.messages?.firstOrNull { it.id == assistantMessageId }
                    ?.versions?.firstOrNull { it.id == assistantVersionId }

                val persisted = withContext(Dispatchers.IO) {
                    repository.updateMessageVersion(
                        conversationId = conversationId,
                        messageId = assistantMessageId,
                        versionId = assistantVersionId
                    ) { ver ->
                        ver.copy(
                            content = finalVersion?.content ?: ver.content,
                            thinkingContent = finalVersion?.thinkingContent ?: ver.thinkingContent,
                            thoughtSignature = finalVersion?.thoughtSignature ?: ver.thoughtSignature,
                            usage = finalVersion?.usage ?: ver.usage,
                            thinkingDurationMs = event.thinkingDurationMs ?: ver.thinkingDurationMs,
                            responseDurationMs = event.responseDurationMs ?: ver.responseDurationMs,
                            status = event.status
                        )
                    }
                }
                val list = withContext(Dispatchers.IO) { repository.listConversations() }
                _uiState.update { s ->
                    s.copy(
                        conversations = list,
                        activeConversation = if (s.activeConversation?.id == conversationId) {
                            persisted ?: s.activeConversation
                        } else {
                            s.activeConversation
                        },
                        activeBranch = if (s.activeConversation?.id == conversationId && persisted != null) {
                            BranchResolver.resolveActiveBranch(persisted.messages)
                        } else {
                            s.activeBranch
                        },
                        streamPhase = StreamPhase.IDLE,
                        streamingMessageId = null,
                        activeRequestId = null,
                        cnSearchNotice = null
                    )
                }

                if (shouldAutoTitle && event.status == MessageStatus.COMPLETED && firstUserMessage.isNotBlank()) {
                    triggerAutoTitle(
                        conversationId = conversationId,
                        providerId = providerId,
                        modelId = modelId,
                        userMessage = firstUserMessage,
                        assistantReply = finalVersion?.content
                    )
                }

                val memSettings = _uiState.value.settings.memory
                if (event.status == MessageStatus.COMPLETED &&
                    memSettings.enabled &&
                    memSettings.autoExtract &&
                    memoryExtractor != null &&
                    turnUserMessage.isNotBlank()
                ) {
                    triggerMemoryExtraction(
                        conversationId = conversationId,
                        providerId = providerId,
                        modelId = modelId,
                        userMessage = turnUserMessage,
                        assistantReply = finalVersion?.content
                    )
                }
            }
            is StreamChunkEvent.Error -> {
                flushJob?.cancel()
                flushBufferedDeltas(conversationId, assistantMessageId, assistantVersionId)

                val finalVersion = _uiState.value.activeConversation
                    ?.messages?.firstOrNull { it.id == assistantMessageId }
                    ?.versions?.firstOrNull { it.id == assistantVersionId }

                val persisted = withContext(Dispatchers.IO) {
                    repository.updateMessageVersion(
                        conversationId = conversationId,
                        messageId = assistantMessageId,
                        versionId = assistantVersionId
                    ) { ver ->
                        ver.copy(
                            content = finalVersion?.content ?: ver.content,
                            thinkingContent = finalVersion?.thinkingContent ?: ver.thinkingContent,
                            status = MessageStatus.ERROR,
                            errorMessage = event.message
                        )
                    }
                }
                val list = withContext(Dispatchers.IO) { repository.listConversations() }
                _uiState.update { s ->
                    s.copy(
                        conversations = list,
                        activeConversation = if (s.activeConversation?.id == conversationId) {
                            persisted ?: s.activeConversation
                        } else {
                            s.activeConversation
                        },
                        activeBranch = if (s.activeConversation?.id == conversationId && persisted != null) {
                            BranchResolver.resolveActiveBranch(persisted.messages)
                        } else {
                            s.activeBranch
                        },
                        streamPhase = StreamPhase.IDLE,
                        streamingMessageId = null,
                        activeRequestId = null,
                        cnSearchNotice = null,
                        errorBanner = ErrorBannerState(
                            message = event.message,
                            statusCode = event.statusCode
                        )
                    )
                }
            }
        }
    }

    private suspend fun flushBufferedDeltas(
        conversationId: String,
        assistantMessageId: String,
        assistantVersionId: String
    ) {
        val textChunk: String
        val thinkingChunk: String
        val signature: String?
        val usage: TokenUsage?

        deltaMutex.withLock {
            if (
                pendingTextDelta.isEmpty() &&
                pendingThinkingDelta.isEmpty() &&
                pendingThoughtSignature == null &&
                pendingUsage == null
            ) {
                return
            }
            textChunk = pendingTextDelta.toString()
            pendingTextDelta.clear()
            thinkingChunk = pendingThinkingDelta.toString()
            pendingThinkingDelta.clear()
            signature = pendingThoughtSignature
            pendingThoughtSignature = null
            usage = pendingUsage
            pendingUsage = null
        }

        _uiState.update { state ->
            val conv = state.activeConversation ?: return@update state
            if (conv.id != conversationId) return@update state
            val updatedMessages = conv.messages.map { msg ->
                if (msg.id != assistantMessageId) {
                    msg
                } else {
                    msg.copy(
                        versions = msg.versions.map { ver ->
                            if (ver.id != assistantVersionId) {
                                ver
                            } else {
                                ver.copy(
                                    content = ver.content + textChunk,
                                    thinkingContent = if (thinkingChunk.isNotEmpty()) {
                                        (ver.thinkingContent.orEmpty()) + thinkingChunk
                                    } else {
                                        ver.thinkingContent
                                    },
                                    thoughtSignature = signature ?: ver.thoughtSignature,
                                    usage = usage ?: ver.usage,
                                    updatedAt = AppClock.nowEpochMillis()
                                )
                            }
                        }
                    )
                }
            }
            val updatedConv = conv.copy(messages = updatedMessages)
            state.copy(
                activeConversation = updatedConv,
                activeBranch = BranchResolver.resolveActiveBranch(updatedMessages)
            )
        }
    }

    private fun triggerAutoTitle(
        conversationId: String,
        providerId: String,
        modelId: String,
        userMessage: String,
        assistantReply: String?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val provider = repository.getProvider(providerId) ?: return@launch
            val apiKey = repository.resolveApiKey(providerId)
            val generated = titleGenerator.generateTitle(
                provider = provider,
                apiKey = apiKey,
                modelId = modelId,
                userMessage = userMessage,
                assistantReply = assistantReply
            )
            if (generated.isNotBlank()) {
                val updated = repository.updateConversation(conversationId) { it.copy(title = generated) }
                val list = repository.listConversations()
                _uiState.update { s ->
                    s.copy(
                        conversations = list,
                        activeConversation = if (s.activeConversation?.id == conversationId) {
                            updated ?: s.activeConversation
                        } else {
                            s.activeConversation
                        }
                    )
                }
            }
        }
    }

    private fun triggerMemoryExtraction(
        conversationId: String,
        providerId: String,
        modelId: String,
        userMessage: String,
        assistantReply: String?
    ) {
        val extractor = memoryExtractor ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val provider = repository.getProvider(providerId) ?: return@runCatching
                val apiKey = repository.resolveApiKey(providerId)
                val existing = repository.listMemories()
                val ops = extractor.extractOperations(
                    provider = provider,
                    apiKey = apiKey,
                    modelId = modelId,
                    existingMemories = existing,
                    userMessage = userMessage,
                    assistantReply = assistantReply
                )
                if (ops.isEmpty()) return@runCatching
                val latestExisting = repository.listMemories()
                val applied = extractor.applyOperations(
                    existing = latestExisting,
                    operations = ops,
                    conversationId = conversationId
                )
                if (applied.hasChanges) {
                    repository.replaceAllMemories(applied.updatedMemories)
                }
            }
        }
    }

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
        stopGeneration()
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ChatViewModel(
                        repository = container.repository,
                        streamManager = container.streamManager,
                        titleGenerator = container.titleGenerator,
                        cnSearchCoordinator = container.cnSearchCoordinator,
                        searchEngine = container.searchEngine,
                        memoryExtractor = container.memoryExtractor
                    ) as T
                }
            }
    }
}
