package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SearchScope {
    @SerialName("all") ALL,
    @SerialName("conversations") CONVERSATIONS,
    @SerialName("messages") MESSAGES,
    @SerialName("notebooks") NOTEBOOKS,
    @SerialName("sources-notes") SOURCES_NOTES
}

@Serializable
enum class SearchHitKind {
    @SerialName("conversation") CONVERSATION,
    @SerialName("message") MESSAGE,
    @SerialName("notebook") NOTEBOOK,
    @SerialName("source") SOURCE,
    @SerialName("note") NOTE
}

@Serializable
data class SearchHit(
    val id: String,
    val kind: SearchHitKind,
    val title: String,
    val snippet: String,
    val conversationId: String? = null,
    val messageId: String? = null,
    val notebookId: String? = null,
    val sourceId: String? = null,
    val noteId: String? = null,
    val updatedAt: Long
)
