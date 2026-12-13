package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.model.WorkspaceBackupArchive

enum class BackupImportMode {
    MERGE,
    REPLACE
}

data class BackupImportResult(
    val providersImported: Int,
    val conversationsImported: Int,
    val notebooksImported: Int,
    val settingsRestored: Boolean
)

/**
 * Export/Import service for `WorkspaceBackupArchive` (schemaVersion = 1, 100% compatible with gemini-desktop).
 * Raw API keys are NEVER exported.
 */
class BackupService(
    private val repository: LocalRepository
) {

    suspend fun exportArchive(nowMs: Long = System.currentTimeMillis()): WorkspaceBackupArchive {
        val settings = repository.getSettings()
        val providers = repository.listProviders().map { provider ->
            provider.copy(
                hasApiKey = false,
                apiKeyPreview = ""
            )
        }
        val conversations = repository.loadAllConversations()
        val notebooks = repository.loadAllNotebooks()

        return WorkspaceBackupArchive(
            schemaVersion = Limits.SCHEMA_VERSION,
            exportedAt = nowMs,
            settings = settings,
            providers = providers,
            conversations = conversations,
            notebooks = notebooks
        )
    }

    suspend fun exportJson(nowMs: Long = System.currentTimeMillis()): String {
        val archive = exportArchive(nowMs)
        return AppJson.encodeToString(WorkspaceBackupArchive.serializer(), archive)
    }

    suspend fun importJson(
        jsonString: String,
        mode: BackupImportMode = BackupImportMode.MERGE
    ): BackupImportResult {
        val archive = AppJson.decodeFromString(WorkspaceBackupArchive.serializer(), jsonString)
        return importArchive(archive, mode)
    }

    suspend fun importArchive(
        archive: WorkspaceBackupArchive,
        mode: BackupImportMode = BackupImportMode.MERGE
    ): BackupImportResult {
        require(archive.schemaVersion == Limits.SCHEMA_VERSION) {
            "Unsupported backup schemaVersion: ${archive.schemaVersion} (expected ${Limits.SCHEMA_VERSION})"
        }

        if (mode == BackupImportMode.REPLACE) {
            repository.clearAllData(clearSecrets = false)
            repository.saveSettings(archive.settings)

            archive.providers.forEach { provider ->
                repository.saveProvider(
                    provider = provider.copy(hasApiKey = false, apiKeyPreview = ""),
                    rawApiKey = null,
                    clearApiKey = false
                )
            }
            archive.notebooks.forEach { nb ->
                repository.saveNotebook(nb)
            }
            archive.conversations.forEach { conv ->
                repository.saveConversation(conv)
            }

            return BackupImportResult(
                providersImported = archive.providers.size,
                conversationsImported = archive.conversations.size,
                notebooksImported = archive.notebooks.size,
                settingsRestored = true
            )
        }

        // MERGE mode
        val existingSettings = repository.getSettings()
        val mergedSettings = archive.settings.copy(
            activeProviderId = existingSettings.activeProviderId ?: archive.settings.activeProviderId,
            activeModelId = existingSettings.activeModelId ?: archive.settings.activeModelId
        )
        repository.saveSettings(mergedSettings)

        val existingProvidersById = repository.listProviders().associateBy { it.id }
        var providersImported = 0
        archive.providers.forEach { incoming ->
            val current = existingProvidersById[incoming.id]
            if (current == null || incoming.updatedAt >= current.updatedAt) {
                repository.saveProvider(
                    provider = incoming.copy(hasApiKey = false, apiKeyPreview = ""),
                    rawApiKey = null,
                    clearApiKey = false
                )
                providersImported++
            }
        }

        val existingNotebooksById = repository.loadAllNotebooks().associateBy { it.id }
        var notebooksImported = 0
        archive.notebooks.forEach { incoming ->
            val current = existingNotebooksById[incoming.id]
            if (current == null || incoming.updatedAt >= current.updatedAt) {
                repository.saveNotebook(incoming)
                notebooksImported++
            }
        }

        val existingConversationsById = repository.loadAllConversations().associateBy { it.id }
        var conversationsImported = 0
        archive.conversations.forEach { incoming ->
            val current = existingConversationsById[incoming.id]
            if (current == null || incoming.updatedAt >= current.updatedAt) {
                repository.saveConversation(incoming)
                conversationsImported++
            }
        }

        return BackupImportResult(
            providersImported = providersImported,
            conversationsImported = conversationsImported,
            notebooksImported = notebooksImported,
            settingsRestored = true
        )
    }
}
