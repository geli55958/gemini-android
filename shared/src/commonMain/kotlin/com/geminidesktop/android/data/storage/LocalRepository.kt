package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.ConversationSummary
import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.model.MemoryCategory
import com.geminidesktop.android.domain.model.MemoryEntry
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.NotebookNote
import com.geminidesktop.android.domain.model.NotebookNoteOrigin
import com.geminidesktop.android.domain.model.NotebookSource
import com.geminidesktop.android.domain.model.NotebookSourceOrigin
import com.geminidesktop.android.domain.model.NotebookSummary
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.SourceMessageRef
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.AppIdGenerator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import okio.FileSystem
import okio.Path
import okio.SYSTEM

@Serializable
private data class ProvidersFile(
    val schemaVersion: Int = Limits.SCHEMA_VERSION,
    val providers: List<ProviderConfig> = emptyList()
)

@Serializable
private data class ConversationsIndexFile(
    val schemaVersion: Int = Limits.SCHEMA_VERSION,
    val items: List<ConversationSummary> = emptyList()
)

@Serializable
private data class NotebooksIndexFile(
    val schemaVersion: Int = Limits.SCHEMA_VERSION,
    val items: List<NotebookSummary> = emptyList()
)

@Serializable
private data class MemoriesFile(
    val schemaVersion: Int = Limits.SCHEMA_VERSION,
    val items: List<MemoryEntry> = emptyList()
)

/**
 * Mutex-serialized atomic JSON repository for settings, providers, conversations, and notebooks.
 */
class LocalRepository(
    private val rootDir: Path,
    private val secretVault: SecretVault,
    private val blobStore: BlobStore,
    private val fileSystem: FileSystem = FileSystem.SYSTEM
) {
    private val mutex = Mutex()

    private val settingsFile: Path = rootDir / "settings.json"
    private val providersFile: Path = rootDir / "providers.json"
    private val conversationsDir: Path = rootDir / "conversations"
    private val conversationsIndexFile: Path = rootDir / "conversations_index.json"
    private val notebooksDir: Path = rootDir / "notebooks"
    private val notebooksIndexFile: Path = rootDir / "notebooks_index.json"
    private val memoriesFile: Path = rootDir / "memories.json"

    private fun ensureDirs() {
        fileSystem.createDirectories(rootDir)
        fileSystem.createDirectories(conversationsDir)
        fileSystem.createDirectories(notebooksDir)
    }

    private fun conversationFile(id: String): Path = conversationsDir / "${sanitizeId(id)}.json"

    private fun notebookFile(id: String): Path = notebooksDir / "${sanitizeId(id)}.json"

    private fun listJsonFiles(dir: Path): List<Path> =
        if (fileSystem.exists(dir)) {
            runCatching {
                fileSystem.list(dir).filter { path ->
                    fileSystem.metadataOrNull(path)?.isRegularFile == true && path.name.endsWith(".json")
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

    private fun listAllFiles(dir: Path): List<Path> =
        if (fileSystem.exists(dir)) {
            runCatching { fileSystem.list(dir) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

    private fun sanitizeId(id: String): String {
        val cleaned = id.trim()
        require(cleaned.isNotEmpty() && !cleaned.contains('/') && !cleaned.contains('\\') && !cleaned.contains("..")) {
            "Invalid entity id: $id"
        }
        return cleaned
    }

    // -------------------------------------------------------------------------
    // Settings
    // -------------------------------------------------------------------------

    suspend fun getSettings(): AppSettings = mutex.withLock {
        ensureDirs()
        AtomicFileStore.readJsonOrNull<AppSettings>(settingsFile) ?: AppSettings()
    }

    suspend fun saveSettings(settings: AppSettings): AppSettings = mutex.withLock {
        ensureDirs()
        val normalized = settings.copy(schemaVersion = Limits.SCHEMA_VERSION)
        AtomicFileStore.writeJsonAtomic(settingsFile, normalized)
        normalized
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings = mutex.withLock {
        ensureDirs()
        val current = AtomicFileStore.readJsonOrNull<AppSettings>(settingsFile) ?: AppSettings()
        val updated = transform(current).copy(schemaVersion = Limits.SCHEMA_VERSION)
        AtomicFileStore.writeJsonAtomic(settingsFile, updated)
        updated
    }

    // -------------------------------------------------------------------------
    // Providers (deriving hasApiKey + apiKeyPreview from SecretVault; zero raw keys in JSON/UI)
    // -------------------------------------------------------------------------

    suspend fun listProviders(): List<ProviderConfig> = mutex.withLock {
        ensureDirs()
        loadProvidersWithVaultStatusLocked()
    }

    suspend fun getProvider(id: String): ProviderConfig? = mutex.withLock {
        ensureDirs()
        loadProvidersWithVaultStatusLocked().firstOrNull { it.id == id }
    }

    suspend fun saveProvider(
        provider: ProviderConfig,
        rawApiKey: String? = null,
        clearApiKey: Boolean = false
    ): ProviderConfig = mutex.withLock {
        ensureDirs()
        val now = AppClock.nowEpochMillis()
        val keyRef = provider.apiKeyRef.ifBlank { "provider_${provider.id}" }

        if (clearApiKey) {
            secretVault.deleteSecret(keyRef)
        } else if (rawApiKey != null) {
            val trimmed = rawApiKey.trim()
            if (trimmed.isNotEmpty()) {
                secretVault.setSecret(keyRef, trimmed)
            }
        }

        val sanitizedForDisk = provider.copy(
            apiKeyRef = keyRef,
            hasApiKey = false,
            apiKeyPreview = "",
            updatedAt = now
        )

        val current = loadRawProvidersLocked().toMutableList()
        val existingIdx = current.indexOfFirst { it.id == provider.id }
        if (existingIdx >= 0) {
            current[existingIdx] = sanitizedForDisk
        } else {
            current.add(sanitizedForDisk)
        }
        AtomicFileStore.writeJsonAtomic(providersFile, ProvidersFile(providers = current))

        enrichProviderWithVaultStatus(sanitizedForDisk)
    }

    suspend fun deleteProvider(id: String): Boolean = mutex.withLock {
        ensureDirs()
        val current = loadRawProvidersLocked()
        val target = current.firstOrNull { it.id == id } ?: return@withLock false
        secretVault.deleteSecret(target.apiKeyRef)
        val remaining = current.filterNot { it.id == id }
        AtomicFileStore.writeJsonAtomic(providersFile, ProvidersFile(providers = remaining))
        true
    }

    /**
     * Resolves the raw API key for outbound network calls only. Never expose to UI state.
     */
    suspend fun resolveApiKey(providerId: String): String? = mutex.withLock {
        val provider = loadRawProvidersLocked().firstOrNull { it.id == providerId } ?: return@withLock null
        secretVault.getSecret(provider.apiKeyRef)
    }

    private fun loadRawProvidersLocked(): List<ProviderConfig> {
        return AtomicFileStore.readJsonOrNull<ProvidersFile>(providersFile)?.providers.orEmpty()
    }

    private suspend fun loadProvidersWithVaultStatusLocked(): List<ProviderConfig> {
        return loadRawProvidersLocked().map { enrichProviderWithVaultStatus(it) }
    }

    private suspend fun enrichProviderWithVaultStatus(provider: ProviderConfig): ProviderConfig {
        val raw = secretVault.getSecret(provider.apiKeyRef)
        val hasKey = !raw.isNullOrBlank()
        val enrichedModels = if (provider.protocol == ProviderProtocol.GEMINI_NATIVE) {
            provider.models.map { model ->
                if (!model.capabilities.thinking && ThinkingPolicy.isGemini4(model.id)) {
                    model.copy(
                        capabilities = ThinkingPolicy.inferGeminiCapabilities(
                            modelId = model.id,
                            inputTokenLimit = model.capabilities.maxContextTokens,
                            outputTokenLimit = model.capabilities.maxOutputTokens
                        )
                    )
                } else {
                    model
                }
            }
        } else {
            provider.models
        }
        return provider.copy(
            hasApiKey = hasKey,
            apiKeyPreview = if (hasKey) SecretVault.maskApiKey(raw) else "",
            models = enrichedModels
        )
    }

    // -------------------------------------------------------------------------
    // Conversations + Crash-Recovery Index
    // -------------------------------------------------------------------------

    suspend fun listConversations(): List<ConversationSummary> = mutex.withLock {
        ensureDirs()
        val index = loadOrRebuildConversationsIndexLocked()
        sortConversationSummaries(index)
    }

    suspend fun getConversation(id: String): Conversation? = mutex.withLock {
        ensureDirs()
        AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(id))
    }

    suspend fun loadAllConversations(): List<Conversation> = mutex.withLock {
        ensureDirs()
        loadAllConversationsLocked()
    }

    suspend fun createConversation(
        title: String = "新对话",
        notebookId: String? = null,
        providerId: String? = null,
        modelId: String? = null,
        systemPromptOverride: String? = null,
        id: String = AppIdGenerator.randomUuid(),
        nowMs: Long = AppClock.nowEpochMillis()
    ): Conversation = mutex.withLock {
        ensureDirs()
        val conversation = Conversation(
            schemaVersion = Limits.SCHEMA_VERSION,
            id = id,
            title = title,
            notebookId = notebookId,
            providerId = providerId,
            modelId = modelId,
            systemPromptOverride = systemPromptOverride,
            createdAt = nowMs,
            updatedAt = nowMs
        )
        saveConversationLocked(conversation)

        if (!notebookId.isNullOrBlank()) {
            val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId))
            if (nb != null && id !in nb.conversationIds) {
                saveNotebookLocked(
                    nb.copy(
                        conversationIds = nb.conversationIds + id,
                        updatedAt = nowMs
                    )
                )
            }
        }
        conversation
    }

    suspend fun saveConversation(conversation: Conversation): Conversation = mutex.withLock {
        ensureDirs()
        saveConversationLocked(conversation)
    }

    suspend fun updateConversation(
        id: String,
        transform: (Conversation) -> Conversation
    ): Conversation? = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(id))
            ?: return@withLock null
        val updated = transform(existing).copy(updatedAt = AppClock.nowEpochMillis())
        saveConversationLocked(updated)
    }

    suspend fun deleteConversation(id: String): Boolean = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(id))
        val deleted = AtomicFileStore.deleteQuietly(conversationFile(id))
        val index = loadOrRebuildConversationsIndexLocked().filterNot { it.id == id }
        saveConversationsIndexLocked(index)

        val nbId = existing?.notebookId
        if (!nbId.isNullOrBlank()) {
            val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(nbId))
            if (nb != null && id in nb.conversationIds) {
                saveNotebookLocked(
                    nb.copy(
                        conversationIds = nb.conversationIds.filterNot { it == id },
                        updatedAt = AppClock.nowEpochMillis()
                    )
                )
            }
        }
        deleted || existing != null
    }

    // -------------------------------------------------------------------------
    // Messages & Branching
    // -------------------------------------------------------------------------

    suspend fun appendMessage(conversationId: String, message: Message): Conversation? = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(conversationId))
            ?: return@withLock null
        val updated = existing.copy(
            messages = existing.messages + message,
            updatedAt = AppClock.nowEpochMillis()
        )
        saveConversationLocked(updated)
    }

    suspend fun updateMessageVersion(
        conversationId: String,
        messageId: String,
        versionId: String,
        transform: (MessageVersion) -> MessageVersion
    ): Conversation? = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(conversationId))
            ?: return@withLock null
        var changed = false
        val newMessages = existing.messages.map { msg ->
            if (msg.id != messageId) {
                msg
            } else {
                val newVersions = msg.versions.map { ver ->
                    if (ver.id == versionId) {
                        changed = true
                        transform(ver).copy(updatedAt = AppClock.nowEpochMillis())
                    } else {
                        ver
                    }
                }
                msg.copy(versions = newVersions)
            }
        }
        if (!changed) return@withLock existing
        saveConversationLocked(existing.copy(messages = newMessages, updatedAt = AppClock.nowEpochMillis()))
    }

    suspend fun addVersion(
        conversationId: String,
        messageId: String,
        version: MessageVersion,
        setActive: Boolean = true
    ): Conversation? = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(conversationId))
            ?: return@withLock null
        var changed = false
        val newMessages = existing.messages.map { msg ->
            if (msg.id != messageId) {
                msg
            } else {
                changed = true
                val newVersions = msg.versions + version
                val newActive = if (setActive) newVersions.lastIndex else msg.activeVersionIndex
                msg.copy(versions = newVersions, activeVersionIndex = newActive)
            }
        }
        if (!changed) return@withLock null
        saveConversationLocked(existing.copy(messages = newMessages, updatedAt = AppClock.nowEpochMillis()))
    }

    suspend fun switchVersion(
        conversationId: String,
        messageId: String,
        versionIndex: Int
    ): Conversation? = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(conversationId))
            ?: return@withLock null
        var changed = false
        val newMessages = existing.messages.map { msg ->
            if (msg.id != messageId) {
                msg
            } else {
                val clamped = versionIndex.coerceIn(0, (msg.versions.size - 1).coerceAtLeast(0))
                changed = true
                msg.copy(activeVersionIndex = clamped)
            }
        }
        if (!changed) return@withLock null
        saveConversationLocked(existing.copy(messages = newMessages, updatedAt = AppClock.nowEpochMillis()))
    }

    suspend fun deleteMessage(conversationId: String, messageId: String): Conversation? = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Conversation>(conversationFile(conversationId))
            ?: return@withLock null
        val newMessages = existing.messages.filterNot { it.id == messageId }
        if (newMessages.size == existing.messages.size) return@withLock existing
        saveConversationLocked(existing.copy(messages = newMessages, updatedAt = AppClock.nowEpochMillis()))
    }

    private fun saveConversationLocked(conversation: Conversation): Conversation {
        val lastContent = conversation.messages.lastOrNull()?.activeVersion()?.content.orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
        val hasAttachments = conversation.messages.any { msg ->
            msg.versions.any { it.attachments.isNotEmpty() }
        }
        val normalized = conversation.copy(
            schemaVersion = Limits.SCHEMA_VERSION,
            messageCount = conversation.messages.size,
            hasAttachments = hasAttachments,
            lastMessagePreview = lastContent
        )
        AtomicFileStore.writeJsonAtomic(conversationFile(normalized.id), normalized)

        val index = loadOrRebuildConversationsIndexLocked().toMutableList()
        val summary = normalized.toSummary()
        val idx = index.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) index[idx] = summary else index.add(summary)
        saveConversationsIndexLocked(index)
        return normalized
    }

    private fun loadOrRebuildConversationsIndexLocked(): List<ConversationSummary> {
        val existing = AtomicFileStore.readJsonOrNull<ConversationsIndexFile>(conversationsIndexFile)
        if (existing != null) {
            return existing.items
        }
        val rebuilt = loadAllConversationsLocked().map { it.toSummary() }
        saveConversationsIndexLocked(rebuilt)
        return rebuilt
    }

    private fun saveConversationsIndexLocked(items: List<ConversationSummary>) {
        AtomicFileStore.writeJsonAtomic(
            conversationsIndexFile,
            ConversationsIndexFile(items = sortConversationSummaries(items))
        )
    }

    private fun loadAllConversationsLocked(): List<Conversation> {
        return listJsonFiles(conversationsDir)
            .mapNotNull { AtomicFileStore.readJsonOrNull<Conversation>(it, fileSystem = fileSystem) }
    }

    private fun sortConversationSummaries(items: List<ConversationSummary>): List<ConversationSummary> {
        return items.sortedWith(
            compareByDescending<ConversationSummary> { it.pinned }
                .thenByDescending { it.updatedAt }
        )
    }

    // -------------------------------------------------------------------------
    // Notebooks + Crash-Recovery Index
    // -------------------------------------------------------------------------

    suspend fun listNotebooks(): List<NotebookSummary> = mutex.withLock {
        ensureDirs()
        val index = loadOrRebuildNotebooksIndexLocked()
        sortNotebookSummaries(index)
    }

    suspend fun getNotebook(id: String): Notebook? = mutex.withLock {
        ensureDirs()
        AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(id))
    }

    suspend fun loadAllNotebooks(): List<Notebook> = mutex.withLock {
        ensureDirs()
        loadAllNotebooksLocked()
    }

    suspend fun createNotebook(
        title: String,
        icon: String = "book-open",
        color: String? = null,
        description: String = "",
        id: String = AppIdGenerator.randomUuid(),
        nowMs: Long = AppClock.nowEpochMillis()
    ): Notebook = mutex.withLock {
        ensureDirs()
        val notebook = Notebook(
            schemaVersion = Limits.SCHEMA_VERSION,
            id = id,
            title = title,
            icon = icon,
            color = color,
            description = description,
            createdAt = nowMs,
            updatedAt = nowMs
        )
        saveNotebookLocked(notebook)
    }

    suspend fun saveNotebook(notebook: Notebook): Notebook = mutex.withLock {
        ensureDirs()
        saveNotebookLocked(notebook)
    }

    suspend fun updateNotebook(
        id: String,
        transform: (Notebook) -> Notebook
    ): Notebook? = mutex.withLock {
        ensureDirs()
        val existing = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(id))
            ?: return@withLock null
        val updated = transform(existing).copy(updatedAt = AppClock.nowEpochMillis())
        saveNotebookLocked(updated)
    }

    suspend fun deleteNotebook(id: String): Boolean = mutex.withLock {
        ensureDirs()
        val deleted = AtomicFileStore.deleteQuietly(notebookFile(id))
        val index = loadOrRebuildNotebooksIndexLocked().filterNot { it.id == id }
        saveNotebooksIndexLocked(index)
        deleted
    }

    // -------------------------------------------------------------------------
    // Notebook Sources
    // -------------------------------------------------------------------------

    suspend fun addSource(notebookId: String, source: NotebookSource): Notebook? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        val updated = nb.copy(
            sources = nb.sources + source.copy(notebookId = notebookId),
            updatedAt = AppClock.nowEpochMillis()
        )
        saveNotebookLocked(updated)
    }

    suspend fun toggleSource(
        notebookId: String,
        sourceId: String,
        enabled: Boolean? = null
    ): Notebook? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        var changed = false
        val now = AppClock.nowEpochMillis()
        val newSources = nb.sources.map { src ->
            if (src.id == sourceId) {
                changed = true
                src.copy(enabled = enabled ?: !src.enabled, updatedAt = now)
            } else {
                src
            }
        }
        if (!changed) return@withLock nb
        saveNotebookLocked(nb.copy(sources = newSources, updatedAt = now))
    }

    suspend fun updateSource(
        notebookId: String,
        sourceId: String,
        transform: (NotebookSource) -> NotebookSource
    ): Notebook? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        var changed = false
        val now = AppClock.nowEpochMillis()
        val newSources = nb.sources.map { src ->
            if (src.id == sourceId) {
                changed = true
                transform(src).copy(notebookId = notebookId, updatedAt = now)
            } else {
                src
            }
        }
        if (!changed) return@withLock nb
        saveNotebookLocked(nb.copy(sources = newSources, updatedAt = now))
    }

    suspend fun deleteSource(notebookId: String, sourceId: String): Notebook? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        val newSources = nb.sources.filterNot { it.id == sourceId }
        if (newSources.size == nb.sources.size) return@withLock nb
        val newNotes = nb.notes.map { note ->
            if (note.promotedSourceId == sourceId) note.copy(promotedSourceId = null) else note
        }
        saveNotebookLocked(nb.copy(sources = newSources, notes = newNotes, updatedAt = AppClock.nowEpochMillis()))
    }

    // -------------------------------------------------------------------------
    // Notebook Notes & Promote-to-Source
    // -------------------------------------------------------------------------

    suspend fun createNote(
        notebookId: String,
        title: String,
        content: String,
        origin: NotebookNoteOrigin = NotebookNoteOrigin.MANUAL,
        sourceMessageRef: SourceMessageRef? = null,
        id: String = AppIdGenerator.randomUuid(),
        nowMs: Long = AppClock.nowEpochMillis()
    ): Pair<Notebook, NotebookNote>? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        val note = NotebookNote(
            id = id,
            notebookId = notebookId,
            title = title,
            content = content,
            origin = origin,
            sourceMessageRef = sourceMessageRef,
            createdAt = nowMs,
            updatedAt = nowMs
        )
        val saved = saveNotebookLocked(nb.copy(notes = nb.notes + note, updatedAt = nowMs))
        saved to note
    }

    suspend fun updateNote(
        notebookId: String,
        noteId: String,
        transform: (NotebookNote) -> NotebookNote
    ): Notebook? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        var changed = false
        val now = AppClock.nowEpochMillis()
        val newNotes = nb.notes.map { note ->
            if (note.id == noteId) {
                changed = true
                transform(note).copy(notebookId = notebookId, updatedAt = now)
            } else {
                note
            }
        }
        if (!changed) return@withLock nb
        saveNotebookLocked(nb.copy(notes = newNotes, updatedAt = now))
    }

    suspend fun deleteNote(notebookId: String, noteId: String): Notebook? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        val newNotes = nb.notes.filterNot { it.id == noteId }
        if (newNotes.size == nb.notes.size) return@withLock nb
        saveNotebookLocked(nb.copy(notes = newNotes, updatedAt = AppClock.nowEpochMillis()))
    }

    suspend fun promoteToSource(
        notebookId: String,
        noteId: String
    ): Pair<Notebook, NotebookSource>? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        val note = nb.notes.firstOrNull { it.id == noteId } ?: return@withLock null
        val now = AppClock.nowEpochMillis()

        val existingSourceId = note.promotedSourceId
        val existingSource = existingSourceId?.let { sid -> nb.sources.firstOrNull { it.id == sid } }

        val source = if (existingSource != null) {
            existingSource.copy(
                title = note.title,
                inlineText = note.content,
                charCount = note.content.length,
                estimatedTokens = Limits.estimateTokens(note.content.length),
                updatedAt = now
            )
        } else {
            NotebookSource(
                id = AppIdGenerator.randomUuid(),
                notebookId = notebookId,
                origin = NotebookSourceOrigin.NOTE,
                title = note.title,
                enabled = true,
                parseStatus = AttachmentExtractionStatus.READY,
                inlineText = note.content,
                promotedFromNoteId = note.id,
                charCount = note.content.length,
                estimatedTokens = Limits.estimateTokens(note.content.length),
                createdAt = now,
                updatedAt = now
            )
        }

        val newSources = if (existingSource != null) {
            nb.sources.map { if (it.id == source.id) source else it }
        } else {
            nb.sources + source
        }
        val newNotes = nb.notes.map {
            if (it.id == note.id) it.copy(promotedSourceId = source.id, updatedAt = now) else it
        }
        val saved = saveNotebookLocked(nb.copy(sources = newSources, notes = newNotes, updatedAt = now))
        saved to source
    }

    suspend fun syncPromotedSource(notebookId: String, noteId: String): Notebook? = mutex.withLock {
        ensureDirs()
        val nb = AtomicFileStore.readJsonOrNull<Notebook>(notebookFile(notebookId)) ?: return@withLock null
        val note = nb.notes.firstOrNull { it.id == noteId } ?: return@withLock null
        val sourceId = note.promotedSourceId ?: return@withLock nb
        val now = AppClock.nowEpochMillis()
        var changed = false
        val newSources = nb.sources.map { src ->
            if (src.id == sourceId) {
                changed = true
                src.copy(
                    title = note.title,
                    inlineText = note.content,
                    charCount = note.content.length,
                    estimatedTokens = Limits.estimateTokens(note.content.length),
                    updatedAt = now
                )
            } else {
                src
            }
        }
        if (!changed) return@withLock nb
        saveNotebookLocked(nb.copy(sources = newSources, updatedAt = now))
    }

    private fun saveNotebookLocked(notebook: Notebook): Notebook {
        val normalized = notebook.copy(
            schemaVersion = Limits.SCHEMA_VERSION,
            sourceCount = notebook.sources.size,
            enabledSourceCount = notebook.sources.count { it.enabled },
            noteCount = notebook.notes.size,
            conversationCount = notebook.conversationIds.size
        )
        AtomicFileStore.writeJsonAtomic(notebookFile(normalized.id), normalized)

        val index = loadOrRebuildNotebooksIndexLocked().toMutableList()
        val summary = normalized.toSummary()
        val idx = index.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) index[idx] = summary else index.add(summary)
        saveNotebooksIndexLocked(index)
        return normalized
    }

    private fun loadOrRebuildNotebooksIndexLocked(): List<NotebookSummary> {
        val existing = AtomicFileStore.readJsonOrNull<NotebooksIndexFile>(notebooksIndexFile)
        if (existing != null) {
            return existing.items
        }
        val rebuilt = loadAllNotebooksLocked().map { it.toSummary() }
        saveNotebooksIndexLocked(rebuilt)
        return rebuilt
    }

    private fun saveNotebooksIndexLocked(items: List<NotebookSummary>) {
        AtomicFileStore.writeJsonAtomic(
            notebooksIndexFile,
            NotebooksIndexFile(items = sortNotebookSummaries(items))
        )
    }

    private fun loadAllNotebooksLocked(): List<Notebook> {
        return listJsonFiles(notebooksDir)
            .mapNotNull { AtomicFileStore.readJsonOrNull<Notebook>(it, fileSystem = fileSystem) }
    }

    private fun sortNotebookSummaries(items: List<NotebookSummary>): List<NotebookSummary> {
        return items.sortedWith(
            compareByDescending<NotebookSummary> { it.pinned }
                .thenByDescending { it.updatedAt }
        )
    }

    // -------------------------------------------------------------------------
    // Global Long-Term Memories
    // -------------------------------------------------------------------------

    suspend fun listMemories(): List<MemoryEntry> = mutex.withLock {
        ensureDirs()
        loadMemoriesLocked().sortedByDescending { it.updatedAt }
    }

    suspend fun listEnabledMemories(): List<MemoryEntry> = mutex.withLock {
        ensureDirs()
        loadMemoriesLocked()
            .filter { it.enabled && it.content.isNotBlank() }
            .sortedByDescending { it.updatedAt }
    }

    suspend fun saveMemory(entry: MemoryEntry): MemoryEntry = mutex.withLock {
        ensureDirs()
        val current = loadMemoriesLocked().toMutableList()
        val idx = current.indexOfFirst { it.id == entry.id }
        if (idx >= 0) {
            current[idx] = entry
        } else {
            current.add(0, entry)
        }
        saveMemoriesLocked(current)
        entry
    }

    suspend fun addMemory(
        content: String,
        category: MemoryCategory = MemoryCategory.FACT,
        sourceConversationId: String? = null,
        nowMs: Long = AppClock.nowEpochMillis()
    ): MemoryEntry = mutex.withLock {
        ensureDirs()
        val entry = MemoryEntry(
            id = "mem_${AppIdGenerator.randomUuid().replace("-", "").take(12)}",
            category = category,
            content = content.trim(),
            enabled = true,
            sourceConversationId = sourceConversationId,
            createdAt = nowMs,
            updatedAt = nowMs
        )
        val current = loadMemoriesLocked().toMutableList()
        current.add(0, entry)
        saveMemoriesLocked(current)
        entry
    }

    suspend fun updateMemory(
        id: String,
        content: String,
        category: MemoryCategory,
        nowMs: Long = AppClock.nowEpochMillis()
    ): MemoryEntry? = mutex.withLock {
        ensureDirs()
        val current = loadMemoriesLocked().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return@withLock null
        val updated = current[idx].copy(
            content = content.trim(),
            category = category,
            updatedAt = nowMs
        )
        current[idx] = updated
        saveMemoriesLocked(current)
        updated
    }

    suspend fun toggleMemory(id: String, enabled: Boolean? = null): MemoryEntry? = mutex.withLock {
        ensureDirs()
        val current = loadMemoriesLocked().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return@withLock null
        val old = current[idx]
        val updated = old.copy(
            enabled = enabled ?: !old.enabled,
            updatedAt = AppClock.nowEpochMillis()
        )
        current[idx] = updated
        saveMemoriesLocked(current)
        updated
    }

    suspend fun deleteMemory(id: String): Boolean = mutex.withLock {
        ensureDirs()
        val current = loadMemoriesLocked()
        val remaining = current.filterNot { it.id == id }
        if (remaining.size == current.size) return@withLock false
        saveMemoriesLocked(remaining)
        true
    }

    suspend fun replaceAllMemories(entries: List<MemoryEntry>): List<MemoryEntry> = mutex.withLock {
        ensureDirs()
        val sorted = entries.sortedByDescending { it.updatedAt }
        saveMemoriesLocked(sorted)
        sorted
    }

    suspend fun clearMemories() = mutex.withLock {
        ensureDirs()
        AtomicFileStore.deleteQuietly(memoriesFile)
    }

    private fun loadMemoriesLocked(): List<MemoryEntry> {
        return AtomicFileStore.readJsonOrNull<MemoriesFile>(memoriesFile)?.items.orEmpty()
    }

    private fun saveMemoriesLocked(items: List<MemoryEntry>) {
        AtomicFileStore.writeJsonAtomic(
            memoriesFile,
            MemoriesFile(items = items.sortedByDescending { it.updatedAt })
        )
    }

    // -------------------------------------------------------------------------
    // Maintenance, Blob GC & Clear All
    // -------------------------------------------------------------------------

    suspend fun collectReferencedBlobSha256s(): Set<String> = mutex.withLock {
        val hashes = mutableSetOf<String>()
        loadAllConversationsLocked().forEach { conv ->
            conv.messages.forEach { msg ->
                msg.versions.forEach { ver ->
                    ver.attachments.forEach { att ->
                        if (att.blobSha256.isNotBlank()) hashes.add(att.blobSha256)
                    }
                }
            }
        }
        loadAllNotebooksLocked().forEach { nb ->
            nb.sources.forEach { src ->
                val sha = src.attachment?.blobSha256
                if (!sha.isNullOrBlank()) hashes.add(sha)
            }
        }
        hashes
    }

    suspend fun runBlobGc(): Int {
        val referenced = collectReferencedBlobSha256s()
        return blobStore.gcUnreferenced(referenced)
    }

    suspend fun clearAllData(clearSecrets: Boolean = false) {
        mutex.withLock {
            listAllFiles(conversationsDir).forEach { AtomicFileStore.deleteQuietly(it, fileSystem) }
            listAllFiles(notebooksDir).forEach { AtomicFileStore.deleteQuietly(it, fileSystem) }
            AtomicFileStore.deleteQuietly(conversationsIndexFile, fileSystem)
            AtomicFileStore.deleteQuietly(notebooksIndexFile, fileSystem)
            AtomicFileStore.deleteQuietly(settingsFile, fileSystem)
            AtomicFileStore.deleteQuietly(providersFile, fileSystem)
            AtomicFileStore.deleteQuietly(memoriesFile, fileSystem)
        }
        blobStore.clearAll()
        if (clearSecrets) {
            secretVault.clearAll()
        }
    }
}
