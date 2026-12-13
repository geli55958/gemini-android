package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.model.SearchHit
import com.geminidesktop.android.domain.model.SearchHitKind
import com.geminidesktop.android.domain.model.SearchScope

/**
 * Full-text search engine across all 5 SearchScope values:
 * ALL, CONVERSATIONS, MESSAGES, NOTEBOOKS, SOURCES_NOTES.
 */
class SearchEngine(
    private val repository: LocalRepository,
    private val blobStore: BlobStore? = null
) {

    suspend fun search(
        query: String,
        scope: SearchScope = SearchScope.ALL,
        limit: Int = 50
    ): List<SearchHit> {
        val needle = query.trim()
        if (needle.isEmpty() || limit <= 0) return emptyList()

        val hits = mutableListOf<SearchHit>()

        val includeConversations = scope == SearchScope.ALL || scope == SearchScope.CONVERSATIONS
        val includeMessages = scope == SearchScope.ALL || scope == SearchScope.MESSAGES
        val includeNotebooks = scope == SearchScope.ALL || scope == SearchScope.NOTEBOOKS
        val includeSourcesNotes = scope == SearchScope.ALL || scope == SearchScope.SOURCES_NOTES

        if (includeConversations || includeMessages) {
            val conversations = repository.loadAllConversations()
            for (conv in conversations) {
                if (includeConversations && containsIgnoreCase(conv.title, needle)) {
                    hits.add(
                        SearchHit(
                            id = "conv:${conv.id}",
                            kind = SearchHitKind.CONVERSATION,
                            title = conv.title,
                            snippet = conv.lastMessagePreview.ifBlank { conv.title },
                            conversationId = conv.id,
                            notebookId = conv.notebookId,
                            updatedAt = conv.updatedAt
                        )
                    )
                }

                if (includeMessages) {
                    for (msg in conv.messages) {
                        val active = msg.activeVersion()
                        val matchText = when {
                            containsIgnoreCase(active.content, needle) -> active.content
                            !active.thinkingContent.isNullOrBlank() &&
                                containsIgnoreCase(active.thinkingContent, needle) -> active.thinkingContent
                            else -> null
                        }
                        if (matchText != null) {
                            hits.add(
                                SearchHit(
                                    id = "msg:${conv.id}:${msg.id}",
                                    kind = SearchHitKind.MESSAGE,
                                    title = conv.title,
                                    snippet = buildSnippet(matchText, needle),
                                    conversationId = conv.id,
                                    messageId = msg.id,
                                    notebookId = conv.notebookId,
                                    updatedAt = active.updatedAt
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
                    val matched = containsIgnoreCase(nb.title, needle) ||
                        containsIgnoreCase(nb.description, needle) ||
                        containsIgnoreCase(nb.instructions, needle)
                    if (matched) {
                        val snippetSource = when {
                            containsIgnoreCase(nb.description, needle) -> nb.description
                            containsIgnoreCase(nb.instructions, needle) -> nb.instructions
                            else -> nb.description.ifBlank { nb.title }
                        }
                        hits.add(
                            SearchHit(
                                id = "nb:${nb.id}",
                                kind = SearchHitKind.NOTEBOOK,
                                title = nb.title,
                                snippet = buildSnippet(snippetSource, needle),
                                notebookId = nb.id,
                                updatedAt = nb.updatedAt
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
                        val titleMatch = containsIgnoreCase(src.title, needle)
                        val bodyMatch = containsIgnoreCase(bodyText, needle)
                        if (titleMatch || bodyMatch) {
                            hits.add(
                                SearchHit(
                                    id = "src:${nb.id}:${src.id}",
                                    kind = SearchHitKind.SOURCE,
                                    title = src.title,
                                    snippet = if (bodyMatch) {
                                        buildSnippet(bodyText, needle)
                                    } else {
                                        bodyText.take(120).ifBlank { src.title }
                                    },
                                    notebookId = nb.id,
                                    sourceId = src.id,
                                    updatedAt = src.updatedAt
                                )
                            )
                        }
                    }

                    for (note in nb.notes) {
                        val titleMatch = containsIgnoreCase(note.title, needle)
                        val contentMatch = containsIgnoreCase(note.content, needle)
                        if (titleMatch || contentMatch) {
                            hits.add(
                                SearchHit(
                                    id = "note:${nb.id}:${note.id}",
                                    kind = SearchHitKind.NOTE,
                                    title = note.title,
                                    snippet = if (contentMatch) {
                                        buildSnippet(note.content, needle)
                                    } else {
                                        note.content.take(120).ifBlank { note.title }
                                    },
                                    notebookId = nb.id,
                                    noteId = note.id,
                                    updatedAt = note.updatedAt
                                )
                            )
                        }
                    }
                }
            }
        }

        return hits
            .sortedByDescending { it.updatedAt }
            .take(limit)
    }

    private fun containsIgnoreCase(haystack: String, needle: String): Boolean {
        return haystack.indexOf(needle, ignoreCase = true) >= 0
    }

    private fun buildSnippet(text: String, needle: String, radius: Int = 60): String {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        val idx = normalized.indexOf(needle, ignoreCase = true)
        if (idx < 0) return normalized.take(radius * 2)
        val start = (idx - radius).coerceAtLeast(0)
        val end = (idx + needle.length + radius).coerceAtMost(normalized.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < normalized.length) "…" else ""
        return "$prefix${normalized.substring(start, end)}$suffix"
    }
}
