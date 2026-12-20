package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MessageRole {
    @SerialName("user") USER,
    @SerialName("assistant") ASSISTANT,
    @SerialName("system") SYSTEM
}

@Serializable
enum class MessageStatus {
    @SerialName("streaming") STREAMING,
    @SerialName("completed") COMPLETED,
    @SerialName("aborted") ABORTED,
    @SerialName("error") ERROR
}

@Serializable
data class TokenUsage(
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val thinkingTokens: Int? = null,
    val totalTokens: Int? = null
)

@Serializable
data class MessageVersion(
    val id: String,
    val content: String,
    val thinkingContent: String? = null,
    val thinkingDurationMs: Long? = null,
    val responseDurationMs: Long? = null,
    val thoughtSignature: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val providerId: String? = null,
    val modelId: String? = null,
    val status: MessageStatus = MessageStatus.COMPLETED,
    val errorMessage: String? = null,
    val usage: TokenUsage? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val apiContent: String? = null,
    val cnSearchMeta: CnSearchMeta? = null
) {
    val effectiveApiContent: String
        get() = apiContent?.takeIf { it.isNotBlank() } ?: content
}

@Serializable
data class Message(
    val id: String,
    val conversationId: String,
    val parentMessageId: String? = null,
    val parentVersionId: String? = null,
    val role: MessageRole,
    val versions: List<MessageVersion>,
    val activeVersionIndex: Int = 0,
    val createdAt: Long
) {
    fun activeVersion(): MessageVersion =
        versions.getOrElse(activeVersionIndex) { versions.last() }
}

@Serializable
data class ConversationSummary(
    val id: String,
    val title: String,
    val pinned: Boolean = false,
    val notebookId: String? = null,
    val providerId: String? = null,
    val modelId: String? = null,
    val messageCount: Int = 0,
    val hasAttachments: Boolean = false,
    val lastMessagePreview: String = "",
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class Conversation(
    val schemaVersion: Int = 1,
    val id: String,
    val title: String,
    val pinned: Boolean = false,
    val notebookId: String? = null,
    val providerId: String? = null,
    val modelId: String? = null,
    val messageCount: Int = 0,
    val hasAttachments: Boolean = false,
    val lastMessagePreview: String = "",
    val systemPromptOverride: String? = null,
    val messages: List<Message> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toSummary(): ConversationSummary = ConversationSummary(
        id = id,
        title = title,
        pinned = pinned,
        notebookId = notebookId,
        providerId = providerId,
        modelId = modelId,
        messageCount = messageCount,
        hasAttachments = hasAttachments,
        lastMessagePreview = lastMessagePreview,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
