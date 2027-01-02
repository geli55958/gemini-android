package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MemoryCategory(val label: String) {
    @SerialName("profile") PROFILE("个人画像"),
    @SerialName("preference") PREFERENCE("偏好习惯"),
    @SerialName("project") PROJECT("项目目标"),
    @SerialName("fact") FACT("重要事实")
}

@Serializable
data class MemoryEntry(
    val id: String,
    val category: MemoryCategory = MemoryCategory.FACT,
    val content: String,
    val enabled: Boolean = true,
    val sourceConversationId: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class GlobalMemorySettings(
    val enabled: Boolean = true,
    val autoExtract: Boolean = true,
    val crossChatRecallEnabled: Boolean = true,
    val maxRecallSnippets: Int = DEFAULT_MAX_RECALL_SNIPPETS,
    val maxMemoryEntriesInPrompt: Int = DEFAULT_MAX_MEMORY_ENTRIES_IN_PROMPT
) {
    val normalizedMaxRecallSnippets: Int
        get() = maxRecallSnippets.coerceIn(MIN_RECALL_SNIPPETS, MAX_RECALL_SNIPPETS)

    val normalizedMaxMemoryEntries: Int
        get() = maxMemoryEntriesInPrompt.coerceIn(MIN_MEMORY_ENTRIES_IN_PROMPT, MAX_MEMORY_ENTRIES_IN_PROMPT)

    companion object {
        const val MIN_RECALL_SNIPPETS = 1
        const val MAX_RECALL_SNIPPETS = 8
        const val DEFAULT_MAX_RECALL_SNIPPETS = 4
        const val MIN_MEMORY_ENTRIES_IN_PROMPT = 5
        const val MAX_MEMORY_ENTRIES_IN_PROMPT = 50
        const val DEFAULT_MAX_MEMORY_ENTRIES_IN_PROMPT = 30
    }
}

data class RecalledHistorySnippet(
    val conversationId: String,
    val conversationTitle: String,
    val messageId: String,
    val snippet: String,
    val updatedAt: Long,
    val score: Double
)
