package com.geminidesktop.android.data.api

import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.protocol.ThinkTagParser

fun interface GeminiTitleAdapter {
    suspend fun generateText(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        userPrompt: String,
        customHeaders: Map<String, String>?
    ): Result<String>
}

/**
 * Generates concise (<= 24 chars) Chinese/English conversation titles using either
 * Gemini Native or OpenAI-Compatible non-streaming endpoints, with graceful fallback
 * to first-line user prompt truncation.
 */
class TitleGenerator(
    private val openAiClient: OpenAIClient,
    private val geminiAdapter: GeminiTitleAdapter? = null
) {
    companion object {
        const val MAX_TITLE_LENGTH = 24
        private const val SYSTEM_PROMPT =
            "Generate a concise conversation title (at most 24 characters) in the same language as the user's message. " +
                "Output ONLY the plain title text. Do not use quotes, markdown, numbering, or trailing punctuation."
    }

    suspend fun generateTitle(
        provider: ProviderConfig,
        apiKey: String?,
        modelId: String,
        userMessage: String,
        assistantReply: String? = null
    ): String {
        val fallback = fallbackTitle(userMessage)
        if (userMessage.isBlank()) return fallback

        val prompt = buildString {
            appendLine("User message:")
            appendLine(userMessage.trim().take(600))
            if (!assistantReply.isNullOrBlank()) {
                appendLine()
                appendLine("Assistant reply:")
                appendLine(assistantReply.trim().take(400))
            }
        }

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
                        temperature = 0.2,
                        maxOutputTokens = 48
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
                    Result.failure(IllegalStateException("Gemini title adapter unavailable"))
                }
            }
        }

        val raw = result.getOrNull() ?: return fallback
        val cleaned = sanitizeTitle(raw)
        return cleaned.ifBlank { fallback }
    }

    fun sanitizeTitle(raw: String): String {
        // Strip any inline <think>...</think> blocks first
        val thinkParser = ThinkTagParser()
        val parsed = thinkParser.feed(raw)
        val flushed = thinkParser.flush()
        val withoutThink = parsed.textDelta + flushed.textDelta

        val firstLine = withoutThink
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()

        var text = firstLine
            .replace(Regex("^#+\\s*"), "")
            .replace(Regex("^[-*•]\\s*"), "")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("^(标题|Title)\\s*[:：]\\s*", RegexOption.IGNORE_CASE), "")
            .trim()

        // Strip surrounding quotes / brackets
        val quotePairs = listOf(
            '"' to '"',
            '\'' to '\'',
            '“' to '”',
            '‘' to '’',
            '《' to '》',
            '「' to '」',
            '『' to '』'
        )
        var changed = true
        while (changed && text.length >= 2) {
            changed = false
            for ((open, close) in quotePairs) {
                if (text.first() == open && text.last() == close) {
                    text = text.substring(1, text.length - 1).trim()
                    changed = true
                    break
                }
            }
        }

        // Strip trailing punctuation
        text = text.trimEnd('。', '.', '！', '!', '？', '?', '：', ':', '；', ';', '，', ',')
            .replace(Regex("\\s+"), " ")
            .trim()

        return truncateTitle(text)
    }

    fun fallbackTitle(userMessage: String): String {
        val firstLine = userMessage
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
            .replace(Regex("^#+\\s*"), "")
            .replace(Regex("[`*_~]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (firstLine.isEmpty()) return "新对话"
        return truncateTitle(firstLine)
    }

    private fun truncateTitle(text: String): String {
        if (text.length <= MAX_TITLE_LENGTH) return text
        return text.take(MAX_TITLE_LENGTH - 1).trimEnd() + "…"
    }
}
