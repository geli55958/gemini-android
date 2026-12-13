package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class NotebookSourceOrigin {
    @SerialName("file") FILE,
    @SerialName("text") TEXT,
    @SerialName("note") NOTE
}

@Serializable
enum class NotebookInstructionPreset {
    @SerialName("default") DEFAULT,
    @SerialName("tutor") TUTOR,
    @SerialName("reviewer") REVIEWER,
    @SerialName("custom") CUSTOM
}

@Serializable
enum class NotebookNoteOrigin {
    @SerialName("manual") MANUAL,
    @SerialName("ai-reply") AI_REPLY
}

@Serializable
data class SourceMessageRef(
    val conversationId: String,
    val messageId: String,
    val versionId: String
)

@Serializable
data class NotebookSource(
    val id: String,
    val notebookId: String,
    val origin: NotebookSourceOrigin,
    val title: String,
    val enabled: Boolean = true,
    val parseStatus: AttachmentExtractionStatus = AttachmentExtractionStatus.READY,
    val attachment: Attachment? = null,
    val inlineText: String? = null,
    val promotedFromNoteId: String? = null,
    val charCount: Int = 0,
    val estimatedTokens: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class NotebookNote(
    val id: String,
    val notebookId: String,
    val title: String,
    val content: String,
    val origin: NotebookNoteOrigin = NotebookNoteOrigin.MANUAL,
    val sourceMessageRef: SourceMessageRef? = null,
    val promotedSourceId: String? = null,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class NotebookSummary(
    val id: String,
    val title: String,
    val icon: String = "book-open",
    val color: String? = null,
    val pinned: Boolean = false,
    val sourceCount: Int = 0,
    val enabledSourceCount: Int = 0,
    val noteCount: Int = 0,
    val conversationCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class Notebook(
    val schemaVersion: Int = 1,
    val id: String,
    val title: String,
    val icon: String = "book-open",
    val color: String? = null,
    val pinned: Boolean = false,
    val description: String = "",
    val instructionPreset: NotebookInstructionPreset = NotebookInstructionPreset.DEFAULT,
    val instructions: String = "",
    val strictGrounding: Boolean = false,
    val defaultProviderId: String? = null,
    val defaultModelId: String? = null,
    val sources: List<NotebookSource> = emptyList(),
    val notes: List<NotebookNote> = emptyList(),
    val conversationIds: List<String> = emptyList(),
    val sourceCount: Int = 0,
    val enabledSourceCount: Int = 0,
    val noteCount: Int = 0,
    val conversationCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toSummary(): NotebookSummary = NotebookSummary(
        id = id,
        title = title,
        icon = icon,
        color = color,
        pinned = pinned,
        sourceCount = sources.size,
        enabledSourceCount = sources.count { it.enabled },
        noteCount = notes.size,
        conversationCount = conversationIds.size,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
