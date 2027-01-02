package com.geminidesktop.android.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import kotlin.reflect.KClass
import com.geminidesktop.android.data.api.ConnectionTestResult
import com.geminidesktop.android.data.api.GeminiClient
import com.geminidesktop.android.data.api.OpenAIClient
import com.geminidesktop.android.data.search.cn.CnEngineDiagnostics
import com.geminidesktop.android.data.search.cn.CnEngineStatus
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.CooldownStore
import com.geminidesktop.android.data.storage.BackupImportMode
import com.geminidesktop.android.data.storage.BackupService
import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.domain.model.AppFontPreset
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.CnSearchSettings
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.GenerationDefaults
import com.geminidesktop.android.domain.model.GlobalMemorySettings
import com.geminidesktop.android.domain.model.MemoryCategory
import com.geminidesktop.android.domain.model.MemoryEntry
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.ThemeTone
import com.geminidesktop.android.domain.model.UserProfile
import com.geminidesktop.android.domain.model.snapBodyFontSizeSp
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.AppIdGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StorageStats(
    val conversationCount: Int = 0,
    val notebookCount: Int = 0,
    val providerCount: Int = 0,
    val blobCount: Int = 0,
    val blobTotalBytes: Long = 0L
)

data class SaveProviderInput(
    val id: String? = null,
    val name: String,
    val protocol: ProviderProtocol,
    val baseUrl: String,
    val enabled: Boolean = true,
    val rawApiKey: String? = null,
    val clearApiKey: Boolean = false,
    val customHeaders: Map<String, String>? = null,
    val models: List<ModelConfig> = emptyList()
)

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val providers: List<ProviderConfig> = emptyList(),
    val storageStats: StorageStats? = null,
    val testResult: ConnectionTestResult? = null,
    val isTestingConnection: Boolean = false,
    val isFetchingModels: Boolean = false,
    val cnEngineStatuses: List<CnEngineStatus> = emptyList(),
    val cnResetConfirmed: Boolean = false,
    val memories: List<MemoryEntry> = emptyList(),
    val statusMessage: String? = null
)

class SettingsViewModel(
    private val repository: LocalRepository,
    private val blobStore: BlobStore,
    private val backupService: BackupService,
    private val geminiClient: GeminiClient = GeminiClient(),
    private val openAIClient: OpenAIClient = OpenAIClient(),
    private val cnCooldownStore: CooldownStore = CooldownStore(),
    private val cnHttpClient: CnHttpClient = CnHttpClient(),
    private val onResetCnRuntime: (() -> Unit)? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            runCatching {
                val settings = repository.getSettings()
                val providers = repository.listProviders()
                val conversations = repository.listConversations()
                val notebooks = repository.listNotebooks()
                val memories = repository.listMemories()
                val blobStats = blobStore.computeStats()
                val stats = StorageStats(
                    conversationCount = conversations.size,
                    notebookCount = notebooks.size,
                    providerCount = providers.size,
                    blobCount = blobStats.blobCount,
                    blobTotalBytes = blobStats.totalBytes
                )
                _uiState.update {
                    it.copy(
                        settings = settings,
                        providers = providers,
                        storageStats = stats,
                        cnEngineStatuses = CnEngineDiagnostics.snapshot(settings.cnSearch, cnCooldownStore),
                        cnResetConfirmed = false,
                        memories = memories
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "加载设置失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun clearTestResult() {
        _uiState.update { it.copy(testResult = null) }
    }

    fun saveProvider(input: SaveProviderInput) {
        viewModelScope.launch {
            runCatching {
                val now = AppClock.nowEpochMillis()
                val existing = input.id?.let { id -> _uiState.value.providers.firstOrNull { it.id == id } }
                val providerId = existing?.id ?: AppIdGenerator.shortId("prov")
                val normalizedModels = input.models.map { model ->
                    model.copy(providerId = providerId)
                }
                val config = ProviderConfig(
                    id = providerId,
                    name = input.name.trim().ifBlank { "未命名提供方" },
                    protocol = input.protocol,
                    baseUrl = input.baseUrl.trim(),
                    enabled = input.enabled,
                    apiKeyRef = existing?.apiKeyRef ?: "provider_$providerId",
                    hasApiKey = false,
                    apiKeyPreview = "",
                    customHeaders = input.customHeaders?.takeIf { it.isNotEmpty() },
                    models = normalizedModels,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
                repository.saveProvider(
                    provider = config,
                    rawApiKey = input.rawApiKey?.trim()?.takeIf { it.isNotEmpty() },
                    clearApiKey = input.clearApiKey
                )

                val currentSettings = repository.getSettings()
                if (currentSettings.activeProviderId == null && normalizedModels.any { it.enabled }) {
                    val firstModel = normalizedModels.first { it.enabled }
                    repository.updateSettings {
                        it.copy(
                            activeProviderId = providerId,
                            activeModelId = firstModel.id
                        )
                    }
                }

                reload()
                _uiState.update { it.copy(statusMessage = "已保存提供方「${config.name}」") }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "保存提供方失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun deleteProvider(id: String) {
        viewModelScope.launch {
            runCatching {
                repository.deleteProvider(id)
                val settings = repository.getSettings()
                if (settings.activeProviderId == id) {
                    val remaining = repository.listProviders()
                    val fallbackProvider = remaining.firstOrNull { p -> p.enabled && p.models.any { it.enabled } }
                    val fallbackModel = fallbackProvider?.models?.firstOrNull { it.enabled }
                    repository.updateSettings {
                        it.copy(
                            activeProviderId = fallbackProvider?.id,
                            activeModelId = fallbackModel?.id
                        )
                    }
                }
                reload()
                _uiState.update { it.copy(statusMessage = "已删除提供方") }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "删除提供方失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun testConnection(
        protocol: ProviderProtocol,
        baseUrl: String,
        draftApiKey: String?,
        existingProviderId: String?,
        customHeaders: Map<String, String>? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true, testResult = null) }
            val result = runCatching {
                val resolvedKey = resolveEffectiveKey(draftApiKey, existingProviderId)
                when (protocol) {
                    ProviderProtocol.GEMINI_NATIVE -> {
                        if (resolvedKey.isNullOrBlank()) {
                            ConnectionTestResult(
                                ok = false,
                                latencyMs = 0L,
                                message = "Gemini 原生接口需要填写 API Key",
                                errorCode = "PROVIDER_AUTH_ERROR"
                            )
                        } else {
                            val r = geminiClient.testConnection(
                                baseUrl = baseUrl.trim(),
                                apiKey = resolvedKey,
                                customHeaders = customHeaders
                            )
                            ConnectionTestResult(
                                ok = r.ok,
                                latencyMs = r.latencyMs,
                                modelCount = r.modelCount,
                                message = if (r.ok) "连接成功，发现 ${r.modelCount} 个模型" else (r.errorMessage ?: "连接失败"),
                                errorCode = r.errorCode
                            )
                        }
                    }

                    ProviderProtocol.OPENAI_COMPATIBLE -> {
                        openAIClient.testConnection(
                            baseUrl = baseUrl.trim(),
                            apiKey = resolvedKey,
                            customHeaders = customHeaders
                        )
                    }
                }
            }.getOrElse { err ->
                ConnectionTestResult(
                    ok = false,
                    latencyMs = 0L,
                    message = err.message ?: "连接测试失败",
                    errorCode = "PROVIDER_NETWORK_ERROR"
                )
            }
            _uiState.update {
                it.copy(
                    isTestingConnection = false,
                    testResult = result
                )
            }
        }
    }

    suspend fun fetchModels(
        protocol: ProviderProtocol,
        baseUrl: String,
        draftApiKey: String?,
        existingProviderId: String?,
        customHeaders: Map<String, String>? = null
    ): Result<List<ModelConfig>> {
        _uiState.update { it.copy(isFetchingModels = true) }
        val result = runCatching {
            val resolvedKey = resolveEffectiveKey(draftApiKey, existingProviderId)
            val providerId = existingProviderId.orEmpty()
            when (protocol) {
                ProviderProtocol.GEMINI_NATIVE -> {
                    require(!resolvedKey.isNullOrBlank()) { "Gemini 原生接口需要填写 API Key" }
                    geminiClient.listModels(
                        baseUrl = baseUrl.trim(),
                        apiKey = resolvedKey,
                        providerId = providerId,
                        customHeaders = customHeaders
                    )
                }

                ProviderProtocol.OPENAI_COMPATIBLE -> {
                    openAIClient.listModels(
                        baseUrl = baseUrl.trim(),
                        apiKey = resolvedKey,
                        providerId = providerId,
                        customHeaders = customHeaders
                    ).getOrThrow()
                }
            }
        }
        _uiState.update { state ->
            state.copy(
                isFetchingModels = false,
                statusMessage = result.fold(
                    onSuccess = { list -> "已拉取 ${list.size} 个模型" },
                    onFailure = { err -> "拉取模型失败：${err.message ?: "未知错误"}" }
                )
            )
        }
        return result
    }

    private suspend fun resolveEffectiveKey(
        draftApiKey: String?,
        existingProviderId: String?
    ): String? {
        val trimmedDraft = draftApiKey?.trim()
        if (!trimmedDraft.isNullOrEmpty()) return trimmedDraft
        if (!existingProviderId.isNullOrBlank()) {
            return repository.resolveApiKey(existingProviderId)
        }
        return null
    }

    fun updateTheme(theme: ThemeMode) {
        updateSettings { it.copy(theme = theme) }
    }

    fun updateThemeTone(tone: ThemeTone) {
        updateSettings { it.copy(themeTone = tone) }
    }

    fun updateFontPreset(preset: AppFontPreset) {
        updateSettings { it.copy(fontPreset = preset) }
    }

    fun updateFontSize(fontSize: FontSizeScale) {
        val mappedSp = when (fontSize) {
            FontSizeScale.SM -> 14.5f
            FontSizeScale.MD -> 15.5f
            FontSizeScale.LG -> 17.0f
        }
        updateSettings { it.copy(fontSize = fontSize, bodyFontSizeSp = mappedSp) }
    }

    fun updateBodyFontSizeSp(sp: Float) {
        val snapped = snapBodyFontSizeSp(sp)
        val approxScale = when {
            snapped <= 15.0f -> FontSizeScale.SM
            snapped <= 16.0f -> FontSizeScale.MD
            else -> FontSizeScale.LG
        }
        updateSettings { it.copy(fontSize = approxScale, bodyFontSizeSp = snapped) }
    }

    fun updateProfile(profile: UserProfile) {
        updateSettings { it.copy(profile = profile) }
    }

    fun updateDisplayName(displayName: String) {
        val normalized = displayName.trim().ifBlank { "Gemini 用户" }
        updateSettings(successMessage = "个人资料已保存") { current ->
            current.copy(profile = current.profile.copy(displayName = normalized))
        }
    }

    fun updateAvatar(avatarDataUrl: String?) {
        val normalized = avatarDataUrl?.takeIf { it.isNotBlank() }
        val message = if (normalized == null) "已恢复默认头像" else "头像已更新"
        updateSettings(successMessage = message) { current ->
            current.copy(profile = current.profile.copy(avatarDataUrl = normalized))
        }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun updateGeneration(generation: GenerationDefaults) {
        updateSettings { it.copy(generation = generation) }
    }

    fun updateCnSearchMode(mode: CnSearchMode) {
        updateSettings { it.copy(cnSearch = it.cnSearch.copy(mode = mode)) }
    }

    fun setCnEngineEnabled(engine: CnEngineId, enabled: Boolean) {
        updateSettings { it.copy(cnSearch = it.cnSearch.withEngineEnabled(engine, enabled)) }
    }

    fun updateCnSearchTimeout(timeoutMs: Long) {
        val clamped = timeoutMs.coerceIn(CnSearchSettings.MIN_TIMEOUT_MS, CnSearchSettings.MAX_TIMEOUT_MS)
        updateSettings { it.copy(cnSearch = it.cnSearch.copy(timeoutMs = clamped)) }
    }

    fun refreshCnEngineStatuses() {
        _uiState.update { s ->
            s.copy(
                cnEngineStatuses = CnEngineDiagnostics.snapshot(s.settings.cnSearch, cnCooldownStore)
            )
        }
    }

    fun resetCnSearchState() {
        val resetAction = onResetCnRuntime
        if (resetAction != null) {
            resetAction()
        } else {
            cnCooldownStore.resetAll()
            cnHttpClient.clearCookies()
        }
        _uiState.update { s ->
            s.copy(
                cnEngineStatuses = CnEngineDiagnostics.snapshot(s.settings.cnSearch, cnCooldownStore),
                cnResetConfirmed = true,
                statusMessage = "已重置所有引擎冷却状态与 Cookie"
            )
        }
    }

    fun updateGlobalMemoryEnabled(enabled: Boolean) {
        updateSettings { it.copy(memory = it.memory.copy(enabled = enabled)) }
    }

    fun updateAutoExtractMemory(enabled: Boolean) {
        updateSettings { it.copy(memory = it.memory.copy(autoExtract = enabled)) }
    }

    fun updateCrossChatRecallEnabled(enabled: Boolean) {
        updateSettings { it.copy(memory = it.memory.copy(crossChatRecallEnabled = enabled)) }
    }

    fun updateMaxRecallSnippets(count: Int) {
        val clamped = count.coerceIn(
            GlobalMemorySettings.MIN_RECALL_SNIPPETS,
            GlobalMemorySettings.MAX_RECALL_SNIPPETS
        )
        updateSettings { it.copy(memory = it.memory.copy(maxRecallSnippets = clamped)) }
    }

    fun addMemory(content: String, category: MemoryCategory) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                repository.addMemory(content = trimmed, category = category)
                val updated = repository.listMemories()
                _uiState.update {
                    it.copy(memories = updated, statusMessage = "已添加一条长期记忆")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "添加记忆失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun updateMemory(id: String, content: String, category: MemoryCategory) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                repository.updateMemory(id = id, content = trimmed, category = category)
                val updated = repository.listMemories()
                _uiState.update {
                    it.copy(memories = updated, statusMessage = "记忆已更新")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "更新记忆失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun toggleMemory(id: String, enabled: Boolean) {
        viewModelScope.launch {
            runCatching {
                repository.toggleMemory(id = id, enabled = enabled)
                val updated = repository.listMemories()
                _uiState.update { it.copy(memories = updated) }
            }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            runCatching {
                repository.deleteMemory(id)
                val updated = repository.listMemories()
                _uiState.update {
                    it.copy(memories = updated, statusMessage = "已删除该记忆")
                }
            }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            runCatching {
                repository.clearMemories()
                _uiState.update {
                    it.copy(memories = emptyList(), statusMessage = "已清空全部长期记忆")
                }
            }
        }
    }

    private fun updateSettings(
        successMessage: String? = null,
        transform: (AppSettings) -> AppSettings
    ) {
        viewModelScope.launch {
            runCatching {
                val updated = repository.updateSettings(transform)
                _uiState.update {
                    it.copy(
                        settings = updated,
                        cnEngineStatuses = CnEngineDiagnostics.snapshot(updated.cnSearch, cnCooldownStore),
                        statusMessage = successMessage ?: it.statusMessage
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "更新设置失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    suspend fun exportBackupJson(): String {
        return backupService.exportJson()
    }

    fun importBackupJson(json: String, mode: BackupImportMode) {
        viewModelScope.launch {
            runCatching {
                val res = backupService.importJson(json, mode)
                reload()
                val modeLabel = if (mode == BackupImportMode.MERGE) "合并" else "覆盖"
                _uiState.update {
                    it.copy(
                        statusMessage = "已${modeLabel}导入：${res.providersImported} 个提供方、${res.conversationsImported} 个对话、${res.notebooksImported} 个笔记本"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "导入备份失败：${err.message ?: "JSON 格式无效"}")
                }
            }
        }
    }

    fun cleanUnreferencedBlobs() {
        viewModelScope.launch {
            runCatching {
                val removed = repository.runBlobGc()
                reload()
                _uiState.update {
                    it.copy(statusMessage = if (removed > 0) "已清理 $removed 个未引用附件缓存" else "没有需要清理的未引用附件缓存")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "清理缓存失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            runCatching {
                repository.clearAllData(clearSecrets = false)
                reload()
                _uiState.update {
                    it.copy(statusMessage = "已清空全部对话、笔记本与本地缓存")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "清空数据失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    class Factory(
        private val repository: LocalRepository,
        private val blobStore: BlobStore,
        private val backupService: BackupService,
        private val geminiClient: GeminiClient = GeminiClient(),
        private val openAIClient: OpenAIClient = OpenAIClient(),
        private val cnCooldownStore: CooldownStore = CooldownStore(),
        private val cnHttpClient: CnHttpClient = CnHttpClient(),
        private val onResetCnRuntime: (() -> Unit)? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T {
            if (modelClass == SettingsViewModel::class) {
                return SettingsViewModel(
                    repository = repository,
                    blobStore = blobStore,
                    backupService = backupService,
                    geminiClient = geminiClient,
                    openAIClient = openAIClient,
                    cnCooldownStore = cnCooldownStore,
                    cnHttpClient = cnHttpClient,
                    onResetCnRuntime = onResetCnRuntime
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
        }
    }
}
