package com.geminidesktop.android.data.memory

import com.geminidesktop.android.data.api.OpenAIClient
import com.geminidesktop.android.data.api.OpenAiNonStreamingRequest
import com.geminidesktop.android.domain.model.MemoryCategory
import com.geminidesktop.android.domain.model.MemoryEntry
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.protocol.ThinkTagParser
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.AppIdGenerator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

fun interface GeminiMemoryAdapter {
    suspend fun generateText(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        userPrompt: String,
        customHeaders: Map<String, String>?
    ): Result<String>
}

@Serializable
data class MemoryOperation(
    val action: String, // "ADD", "UPDATE", "DELETE"
    val id: String? = null,
    val category: String? = null,
    val content: String? = null
)

data class MemoryExtractionResult(
    val added: Int = 0,
    val updated: Int = 0,
    val deleted: Int = 0,
    val updatedMemories: List<MemoryEntry> = emptyList()
) {
    val hasChanges: Boolean
        get() = added > 0 || updated > 0 || deleted > 0
}

/**
 * Asynchronously distills enduring user facts, preferences, and ongoing projects from
 * completed conversation turns into structured [MemoryEntry] items, supporting both
 * Gemini Native and OpenAI-Compatible endpoints with strict Fail-Open semantics.
 */
class MemoryExtractor(
    private val openAiClient: OpenAIClient,
    private val geminiAdapter: GeminiMemoryAdapter? = null
) {
    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun extractOperations(
        provider: ProviderConfig,
        apiKey: String?,
        modelId: String,
        existingMemories: List<MemoryEntry>,
        userMessage: String,
        assistantReply: String?
    ): List<MemoryOperation> {
        val cleanUser = userMessage.trim()
        if (cleanUser.length < MIN_USER_MESSAGE_CHARS) return emptyList()

        val prompt = buildExtractionPrompt(
            existingMemories = existingMemories,
            userMessage = cleanUser,
            assistantReply = assistantReply
        )

        val result = when (provider.protocol) {
            ProviderProtocol.OPENAI_COMPATIBLE -> {
                openAiClient.generateNonStreaming(
                    OpenAiNonStreamingRequest(
                        baseUrl = provider.baseUrl,
                        apiKey = apiKey,
                        customHeaders = provider.customHeaders,
                        modelId = modelId,
                        systemInstruction = SYSTEM_PROMPT,
                        userPrompt = prompt,
                        temperature = 0.1,
                        maxOutputTokens = 512
                    )
                )
            }

            ProviderProtocol.GEMINI_NATIVE -> {
                val adapter = geminiAdapter
                val key = apiKey?.trim().orEmpty()
                if (adapter != null && key.isNotEmpty()) {
                    adapter.generateText(
                        baseUrl = provider.baseUrl,
                        apiKey = key,
                        modelId = modelId,
                        systemInstruction = SYSTEM_PROMPT,
                        userPrompt = prompt,
                        customHeaders = provider.customHeaders
                    )
                } else {
                    Result.failure(IllegalStateException("Gemini memory adapter unavailable"))
                }
            }
        }

        val raw = result.getOrNull() ?: return emptyList()
        return parseOperations(raw)
    }

    fun parseOperations(raw: String): List<MemoryOperation> {
        if (raw.isBlank()) return emptyList()

        // Strip inline <think>...</think> blocks first
        val thinkParser = ThinkTagParser()
        val parsed = thinkParser.feed(raw)
        val flushed = thinkParser.flush()
        var cleaned = (parsed.textDelta + flushed.textDelta).trim()

        // Strip optional markdown code fences
        cleaned = cleaned
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
            .trim()

        // Locate JSON array substring
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val jsonArrayText = cleaned.substring(start, end + 1)

        return runCatching {
            lenientJson.decodeFromString<List<MemoryOperation>>(jsonArrayText)
        }.getOrDefault(emptyList())
    }

    fun applyOperations(
        existing: List<MemoryEntry>,
        operations: List<MemoryOperation>,
        conversationId: String?,
        nowMs: Long = AppClock.nowEpochMillis()
    ): MemoryExtractionResult {
        if (operations.isEmpty()) {
            return MemoryExtractionResult(updatedMemories = existing)
        }

        val mutable = existing.toMutableList()
        var added = 0
        var updated = 0
        var deleted = 0

        for (op in operations.take(MAX_OPS_PER_TURN)) {
            when (op.action.trim().uppercase()) {
                "ADD" -> {
                    val content = normalizeContent(op.content) ?: continue
                    val duplicateIdx = mutable.indexOfFirst {
                        it.content.equals(content, ignoreCase = true)
                    }
                    if (duplicateIdx >= 0) {
                        val old = mutable[duplicateIdx]
                        mutable[duplicateIdx] = old.copy(
                            category = parseCategory(op.category, fallback = old.category),
                            updatedAt = nowMs
                        )
                        updated++
                    } else {
                        mutable.add(
                            0,
                            MemoryEntry(
                                id = AppIdGenerator.shortId("mem"),
                                category = parseCategory(op.category, fallback = MemoryCategory.FACT),
                                content = content,
                                enabled = true,
                                sourceConversationId = conversationId,
                                createdAt = nowMs,
                                updatedAt = nowMs
                            )
                        )
                        added++
                    }
                }

                "UPDATE" -> {
                    val targetId = op.id?.trim().takeIf { !it.isNullOrEmpty() } ?: continue
                    val content = normalizeContent(op.content) ?: continue
                    val idx = mutable.indexOfFirst { it.id == targetId }
                    if (idx >= 0) {
                        val old = mutable[idx]
                        mutable[idx] = old.copy(
                            category = parseCategory(op.category, fallback = old.category),
                            content = content,
                            sourceConversationId = conversationId ?: old.sourceConversationId,
                            updatedAt = nowMs
                        )
                        updated++
                    }
                }

                "DELETE" -> {
                    val targetId = op.id?.trim().takeIf { !it.isNullOrEmpty() } ?: continue
                    val removed = mutable.removeAll { it.id == targetId }
                    if (removed) deleted++
                }
            }
        }

        val capped = mutable
            .sortedByDescending { it.updatedAt }
            .take(MAX_STORED_MEMORIES)

        return MemoryExtractionResult(
            added = added,
            updated = updated,
            deleted = deleted,
            updatedMemories = capped
        )
    }

    private fun buildExtractionPrompt(
        existingMemories: List<MemoryEntry>,
        userMessage: String,
        assistantReply: String?
    ): String = buildString {
        appendLine("Existing saved memories:")
        if (existingMemories.isEmpty()) {
            appendLine("(none)")
        } else {
            existingMemories.take(40).forEach { mem ->
                appendLine("- id=${mem.id} | category=${mem.category.name.lowercase()} | content=${mem.content}")
            }
        }
        appendLine()
        appendLine("Latest conversation turn:")
        appendLine("User: ${userMessage.take(1200)}")
        if (!assistantReply.isNullOrBlank()) {
            appendLine("Assistant: ${assistantReply.trim().take(600)}")
        }
    }

    private fun normalizeContent(raw: String?): String? {
        val cleaned = raw
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(MAX_MEMORY_CONTENT_CHARS)
            .orEmpty()
        return cleaned.takeIf { it.length >= 2 }
    }

    private fun parseCategory(raw: String?, fallback: MemoryCategory): MemoryCategory {
        return when (raw?.trim()?.lowercase()) {
            "profile" -> MemoryCategory.PROFILE
            "preference" -> MemoryCategory.PREFERENCE
            "project" -> MemoryCategory.PROJECT
            "fact" -> MemoryCategory.FACT
            else -> fallback
        }
    }

    companion object {
        const val MIN_USER_MESSAGE_CHARS = 4
        const val MAX_MEMORY_CONTENT_CHARS = 160
        const val MAX_OPS_PER_TURN = 5
        const val MAX_STORED_MEMORIES = 100

        private const val SYSTEM_PROMPT = """You are a precise long-term memory manager for a personal AI assistant.
Inspect the user's latest message (and assistant reply) against existing saved memories.
Extract ONLY enduring, reusable personal facts about the user:
- profile: identity, role, devices, study/work background
- preference: response style, language, tools, habits, explicit likes/dislikes
- project: ongoing projects, goals, recurring topics
- fact: durable personal facts or explicit "remember/forget" requests

Do NOT save transient questions, one-off coding errors, generic world knowledge, passwords, or API keys.
If nothing enduring needs to be added, updated, or deleted, output an empty JSON array: []

Output ONLY a valid JSON array of operations with no markdown or extra text. Each element must be one of:
{"action":"ADD","category":"profile|preference|project|fact","content":"concise single-sentence memory in the user's language"}
{"action":"UPDATE","id":"existing_id","category":"profile|preference|project|fact","content":"updated concise memory"}
{"action":"DELETE","id":"existing_id"}"""
    }
}
