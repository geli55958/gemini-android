package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.RecalledHistorySnippet
import com.geminidesktop.android.domain.model.SearchHit
import com.geminidesktop.android.domain.model.SearchHitKind
import com.geminidesktop.android.domain.model.SearchScope
import com.geminidesktop.android.domain.util.AppClock
import kotlin.math.ln

/**
 * Full-text & bilingual relevance search engine across all 5 SearchScope values
 * (ALL, CONVERSATIONS, MESSAGES, NOTEBOOKS, SOURCES_NOTES), plus cross-conversation
 * history recall for global memory.
 */
class SearchEngine(
    private val repository: LocalRepository,
    private val blobStore: BlobStore? = null
) {
    private data class ScoredHit(
        val hit: SearchHit,
        val score: Double
    )

    suspend fun search(
        query: String,
        scope: SearchScope = SearchScope.ALL,
        limit: Int = 50
    ): List<SearchHit> {
        val needle = query.trim()
        if (needle.isEmpty() || limit <= 0) return emptyList()

        val tokens = tokenizeQuery(needle)
        val scoredHits = mutableListOf<ScoredHit>()

        val includeConversations = scope == SearchScope.ALL || scope == SearchScope.CONVERSATIONS
        val includeMessages = scope == SearchScope.ALL || scope == SearchScope.MESSAGES
        val includeNotebooks = scope == SearchScope.ALL || scope == SearchScope.NOTEBOOKS
        val includeSourcesNotes = scope == SearchScope.ALL || scope == SearchScope.SOURCES_NOTES

        if (includeConversations || includeMessages) {
            val conversations = repository.loadAllConversations()
            for (conv in conversations) {
                if (includeConversations) {
                    val titleScore = scoreTextMatch(conv.title, needle, tokens, titleBoost = true)
                    if (titleScore > 0.0) {
                        scoredHits.add(
                            ScoredHit(
                                hit = SearchHit(
                                    id = "conv:${conv.id}",
                                    kind = SearchHitKind.CONVERSATION,
                                    title = conv.title,
                                    snippet = conv.lastMessagePreview.ifBlank { conv.title },
                                    conversationId = conv.id,
                                    notebookId = conv.notebookId,
                                    updatedAt = conv.updatedAt
                                ),
                                score = titleScore
                            )
                        )
                    }
                }

                if (includeMessages) {
                    for (msg in conv.messages) {
                        val active = msg.activeVersion()
                        val contentScore = scoreTextMatch(active.content, needle, tokens)
                        val thinkingScore = if (!active.thinkingContent.isNullOrBlank()) {
                            scoreTextMatch(active.thinkingContent, needle, tokens) * 0.85
                        } else {
                            0.0
                        }
                        val bestScore = maxOf(contentScore, thinkingScore)
                        if (bestScore > 0.0) {
                            val matchText = if (contentScore >= thinkingScore) {
                                active.content
                            } else {
                                active.thinkingContent.orEmpty()
                            }
                            scoredHits.add(
                                ScoredHit(
                                    hit = SearchHit(
                                        id = "msg:${conv.id}:${msg.id}",
                                        kind = SearchHitKind.MESSAGE,
                                        title = conv.title,
                                        snippet = buildSnippet(matchText, needle, tokens),
                                        conversationId = conv.id,
                                        messageId = msg.id,
                                        notebookId = conv.notebookId,
                                        updatedAt = active.updatedAt
                                    ),
                                    score = bestScore
                                )
                            )
                        }
                    }
                }
            }
        }

        if (includeNotebooks || includeSourcesNotes) {
            val notebooks = repository.loadAllNotebooks()
            for (nb in notebooks) {
                if (includeNotebooks) {
                    val titleScore = scoreTextMatch(nb.title, needle, tokens, titleBoost = true)
                    val descScore = scoreTextMatch(nb.description, needle, tokens)
                    val instrScore = scoreTextMatch(nb.instructions, needle, tokens)
                    val bestScore = maxOf(titleScore, descScore, instrScore)
                    if (bestScore > 0.0) {
                        val snippetSource = when {
                            descScore >= instrScore && descScore > 0.0 -> nb.description
                            instrScore > 0.0 -> nb.instructions
                            else -> nb.description.ifBlank { nb.title }
                        }
                        scoredHits.add(
                            ScoredHit(
                                hit = SearchHit(
                                    id = "nb:${nb.id}",
                                    kind = SearchHitKind.NOTEBOOK,
                                    title = nb.title,
                                    snippet = buildSnippet(snippetSource, needle, tokens),
                                    notebookId = nb.id,
                                    updatedAt = nb.updatedAt
                                ),
                                score = bestScore
                            )
                        )
                    }
                }

                if (includeSourcesNotes) {
                    for (src in nb.sources) {
                        val bodyText = src.inlineText
                            ?: src.attachment?.extractedTextPreview
                            ?: src.attachment?.blobSha256?.let { blobStore?.readExtractedText(it) }
                            ?: ""
                        val titleScore = scoreTextMatch(src.title, needle, tokens, titleBoost = true)
                        val bodyScore = scoreTextMatch(bodyText, needle, tokens)
                        val bestScore = maxOf(titleScore, bodyScore)
                        if (bestScore > 0.0) {
                            scoredHits.add(
                                ScoredHit(
                                    hit = SearchHit(
                                        id = "src:${nb.id}:${src.id}",
                                        kind = SearchHitKind.SOURCE,
                                        title = src.title,
                                        snippet = if (bodyScore > 0.0) {
                                            buildSnippet(bodyText, needle, tokens)
                                        } else {
                                            bodyText.take(120).ifBlank { src.title }
                                        },
                                        notebookId = nb.id,
                                        sourceId = src.id,
                                        updatedAt = src.updatedAt
                                    ),
                                    score = bestScore
                                )
                            )
                        }
                    }

                    for (note in nb.notes) {
                        val titleScore = scoreTextMatch(note.title, needle, tokens, titleBoost = true)
                        val contentScore = scoreTextMatch(note.content, needle, tokens)
                        val bestScore = maxOf(titleScore, contentScore)
                        if (bestScore > 0.0) {
                            scoredHits.add(
                                ScoredHit(
                                    hit = SearchHit(
                                        id = "note:${nb.id}:${note.id}",
                                        kind = SearchHitKind.NOTE,
                                        title = note.title,
                                        snippet = if (contentScore > 0.0) {
                                            buildSnippet(note.content, needle, tokens)
                                        } else {
                                            note.content.take(120).ifBlank { note.title }
                                        },
                                        notebookId = nb.id,
                                        noteId = note.id,
                                        updatedAt = note.updatedAt
                                    ),
                                    score = bestScore
                                )
                            )
                        }
                    }
                }
            }
        }

        return scoredHits
            .sortedWith(
                compareByDescending<ScoredHit> { it.score }
                    .thenByDescending { it.hit.updatedAt }
            )
            .take(limit)
            .map { it.hit }
    }

    /**
     * Searches past conversations (excluding [excludeConversationId]) for relevant context
     * to inject into the current model request for cross-conversation memory recall.
     */
    suspend fun recallRelevantHistory(
        query: String,
        excludeConversationId: String? = null,
        maxSnippets: Int = 4,
        maxTotalChars: Int = 2400,
        nowMs: Long = AppClock.nowEpochMillis()
    ): List<RecalledHistorySnippet> {
        val needle = query.trim()
        if (needle.length < 2 || maxSnippets <= 0 || maxTotalChars <= 0) return emptyList()

        val tokens = tokenizeQuery(needle)
        if (tokens.isEmpty() && needle.length < 2) return emptyList()

        val conversations = repository.loadAllConversations()
        val candidates = mutableListOf<RecalledHistorySnippet>()

        for (conv in conversations) {
            if (!excludeConversationId.isNullOrBlank() && conv.id == excludeConversationId) {
                continue
            }
            if (conv.messages.isEmpty()) continue

            val titleBonus = if (scoreTextMatch(conv.title, needle, tokens, titleBoost = false) > 0.0) {
                1.5
            } else {
                0.0
            }

            // Pick the best matching message per conversation to keep recalled snippets diverse
            var bestInConv: RecalledHistorySnippet? = null
            for (index in conv.messages.indices) {
                val msg = conv.messages[index]
                val active = msg.activeVersion()
                if (active.status == MessageStatus.ERROR || active.content.isBlank()) continue

                val baseScore = scoreTextMatch(active.content, needle, tokens, titleBoost = false)
                if (baseScore <= 0.0) continue

                // Gentle recency boost (newer conversations score slightly higher on ties)
                val ageDays = ((nowMs - active.updatedAt).coerceAtLeast(0L) / 86_400_000.0)
                val recencyBoost = 1.0 / (1.0 + ln(1.0 + ageDays / 7.0))
                val totalScore = baseScore + titleBonus + recencyBoost * 0.6

                if (totalScore < MIN_RECALL_SCORE) continue

                val snippetText = buildPairedExchangeSnippet(
                    messages = conv.messages,
                    matchedIndex = index,
                    needle = needle,
                    tokens = tokens
                )

                val candidate = RecalledHistorySnippet(
                    conversationId = conv.id,
                    conversationTitle = conv.title,
                    messageId = msg.id,
                    snippet = snippetText,
                    updatedAt = active.updatedAt,
                    score = totalScore
                )
                if (bestInConv == null || candidate.score > bestInConv.score) {
                    bestInConv = candidate
                }
            }

            if (bestInConv != null) {
                candidates.add(bestInConv)
            }
        }

        val sorted = candidates.sortedWith(
            compareByDescending<RecalledHistorySnippet> { it.score }
                .thenByDescending { it.updatedAt }
        )

        val selected = mutableListOf<RecalledHistorySnippet>()
        var remainingChars = maxTotalChars
        for (item in sorted) {
            if (selected.size >= maxSnippets || remainingChars <= 80) break
            val clipped = if (item.snippet.length > remainingChars) {
                item.snippet.take(remainingChars - 1).trimEnd() + "…"
            } else {
                item.snippet
            }
            selected.add(item.copy(snippet = clipped))
            remainingChars -= clipped.length
        }
        return selected
    }

    private fun buildPairedExchangeSnippet(
        messages: List<com.geminidesktop.android.domain.model.Message>,
        matchedIndex: Int,
        needle: String,
        tokens: List<String>
    ): String {
        val matched = messages[matchedIndex]
        val matchedText = buildSnippet(matched.activeVersion().content, needle, tokens, radius = 140)
        return when (matched.role) {
            MessageRole.USER -> {
                val nextAssistant = messages.getOrNull(matchedIndex + 1)
                    ?.takeIf { it.role == MessageRole.ASSISTANT }
                    ?.activeVersion()?.content?.replace(Regex("\\s+"), " ")?.trim()
                if (!nextAssistant.isNullOrBlank()) {
                    "用户: $matchedText | 助手: ${nextAssistant.take(180)}"
                } else {
                    "用户: $matchedText"
                }
            }

            MessageRole.ASSISTANT -> {
                val prevUser = messages.getOrNull(matchedIndex - 1)
                    ?.takeIf { it.role == MessageRole.USER }
                    ?.activeVersion()?.content?.replace(Regex("\\s+"), " ")?.trim()
                if (!prevUser.isNullOrBlank()) {
                    "用户: ${prevUser.take(120)} | 助手: $matchedText"
                } else {
                    "助手: $matchedText"
                }
            }

            MessageRole.SYSTEM -> matchedText
        }
    }

    /**
     * Scores how well [haystack] matches [needle] and its bilingual [tokens].
     * Returns 0.0 when there is no meaningful match.
     */
    internal fun scoreTextMatch(
        haystack: String,
        needle: String,
        tokens: List<String>,
        titleBoost: Boolean = false
    ): Double {
        if (haystack.isBlank() || needle.isBlank()) return 0.0
        val boost = if (titleBoost) 1.5 else 1.0

        // 1. Exact phrase match gets highest score
        if (containsIgnoreCase(haystack, needle)) {
            return (10.0 + tokens.size.coerceAtMost(6) * 0.5) * boost
        }

        if (tokens.isEmpty()) return 0.0

        // 2. Multi-token match (English words + CJK bigrams)
        var matchedTokens = 0
        var weightedScore = 0.0
        for (token in tokens) {
            if (containsIgnoreCase(haystack, token)) {
                matchedTokens++
                weightedScore += if (token.length >= 3) 2.2 else 1.5
            }
        }
        if (matchedTokens == 0) return 0.0

        val coverage = matchedTokens.toDouble() / tokens.size.toDouble()
        // Require either >= 2 matched tokens or high coverage for short queries
        if (tokens.size >= 3 && matchedTokens < 2 && coverage < 0.5) {
            return 0.0
        }
        return (weightedScore + coverage * 3.0) * boost
    }

    /**
     * Tokenizes a Chinese/English query into deduplicated search terms:
     * - Alphanumeric/English words (>= 2 chars, lowercased)
     * - CJK overlapping bigrams (2-char) for Chinese/Japanese/Korean phrases
     * - Filters out common stopwords
     */
    internal fun tokenizeQuery(query: String): List<String> {
        val cleaned = query.trim().lowercase()
        if (cleaned.isEmpty()) return emptyList()

        val result = LinkedHashSet<String>()

        // Extract Latin/digit words
        LATIN_WORD_REGEX.findAll(cleaned).forEach { m ->
            val word = m.value
            if (word.length >= 2 && word !in EN_STOPWORDS) {
                result.add(word)
            }
        }

        // Extract CJK segments and generate bigrams
        CJK_RUN_REGEX.findAll(cleaned).forEach { m ->
            val seg = m.value
            if (seg.length == 2) {
                if (seg !in ZH_STOPWORDS) result.add(seg)
            } else if (seg.length > 2) {
                for (i in 0 until seg.length - 1) {
                    val bigram = seg.substring(i, i + 2)
                    if (bigram !in ZH_STOPWORDS) {
                        result.add(bigram)
                    }
                }
            }
        }

        return result.toList().take(16)
    }

    private fun containsIgnoreCase(haystack: String, needle: String): Boolean {
        return haystack.indexOf(needle, ignoreCase = true) >= 0
    }

    private fun buildSnippet(
        text: String,
        needle: String,
        tokens: List<String> = emptyList(),
        radius: Int = 60
    ): String {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        var idx = normalized.indexOf(needle, ignoreCase = true)
        var matchLen = needle.length
        if (idx < 0) {
            for (token in tokens) {
                val tIdx = normalized.indexOf(token, ignoreCase = true)
                if (tIdx >= 0) {
                    idx = tIdx
                    matchLen = token.length
                    break
                }
            }
        }
        if (idx < 0) return normalized.take(radius * 2)
        val start = (idx - radius).coerceAtLeast(0)
        val end = (idx + matchLen + radius).coerceAtMost(normalized.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < normalized.length) "…" else ""
        return "$prefix${normalized.substring(start, end)}$suffix"
    }

    companion object {
        private const val MIN_RECALL_SCORE = 2.5
        private val LATIN_WORD_REGEX = Regex("[a-z0-9_+#.-]{2,}")
        private val CJK_RUN_REGEX = Regex("[\\u4e00-\\u9fff]+")

        private val EN_STOPWORDS = setOf(
            "the", "is", "are", "was", "were", "be", "been", "to", "of", "in", "on", "at",
            "for", "with", "about", "what", "how", "why", "when", "where", "who", "which",
            "this", "that", "these", "those", "and", "or", "but", "not", "can", "could",
            "should", "would", "you", "your", "my", "me", "we", "our", "it", "its", "do",
            "does", "did", "have", "has", "had", "from", "by", "as", "an", "if", "so",
            "please", "help", "tell", "give", "make", "want", "need"
        )

        private val ZH_STOPWORDS = setOf(
            "什么", "怎么", "如何", "为什么", "可以", "能否", "一下", "一个", "这个", "那个",
            "我们", "你们", "他们", "我的", "你的", "他的", "的是", "是不是", "有没有",
            "请问", "帮我", "帮忙", "告诉", "知道", "觉得", "应该", "需要", "还是", "或者",
            "因为", "所以", "但是", "如果", "就是", "已经", "现在", "之前", "以前", "之后",
            "关于", "进行", "使用", "问题", "内容", "东西", "时候", "地方", "方面"
        )
    }
}
