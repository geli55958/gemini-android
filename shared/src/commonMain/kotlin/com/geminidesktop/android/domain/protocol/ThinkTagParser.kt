package com.geminidesktop.android.domain.protocol

data class ThinkParseOutput(
    val thinkingDelta: String = "",
    val textDelta: String = ""
)

/**
 * Streaming state machine that cleanly separates `<think>...</think>` and
 * `<thinking>...</thinking>` blocks from normal response text across arbitrary
 * chunk boundaries.
 */
class ThinkTagParser {
    private val openTags = listOf("<think>", "<thinking>")
    private val closeTags = listOf("</think>", "</thinking>")

    private val buffer = StringBuilder()
    private var inThinking = false
    private var activeCloseTag: String? = null

    fun feed(chunk: String): ThinkParseOutput {
        if (chunk.isEmpty()) return ThinkParseOutput()
        buffer.append(chunk)
        val thinkingOut = StringBuilder()
        val textOut = StringBuilder()

        while (buffer.isNotEmpty()) {
            val content = buffer.toString()
            if (!inThinking) {
                val match = findEarliestTag(content, openTags)
                if (match != null) {
                    if (match.index > 0) {
                        textOut.appendRange(content, 0, match.index)
                    }
                    buffer.deleteRange(0, match.index + match.tag.length)
                    inThinking = true
                    activeCloseTag = if (match.tag == "<thinking>") "</thinking>" else "</think>"
                } else {
                    val holdBack = partialPrefixHoldback(content, openTags)
                    val safeLen = content.length - holdBack
                    if (safeLen > 0) {
                        textOut.appendRange(content, 0, safeLen)
                        buffer.deleteRange(0, safeLen)
                    }
                    break
                }
            } else {
                val targetClose = activeCloseTag?.let { listOf(it) } ?: closeTags
                val match = findEarliestTag(content, targetClose)
                if (match != null) {
                    if (match.index > 0) {
                        thinkingOut.appendRange(content, 0, match.index)
                    }
                    buffer.deleteRange(0, match.index + match.tag.length)
                    inThinking = false
                    activeCloseTag = null
                } else {
                    val holdBack = partialPrefixHoldback(content, targetClose)
                    val safeLen = content.length - holdBack
                    if (safeLen > 0) {
                        thinkingOut.appendRange(content, 0, safeLen)
                        buffer.deleteRange(0, safeLen)
                    }
                    break
                }
            }
        }

        return ThinkParseOutput(
            thinkingDelta = thinkingOut.toString(),
            textDelta = textOut.toString()
        )
    }

    fun flush(): ThinkParseOutput {
        if (buffer.isEmpty()) return ThinkParseOutput()
        val remaining = buffer.toString()
        buffer.clear()
        return if (inThinking) {
            ThinkParseOutput(thinkingDelta = remaining)
        } else {
            ThinkParseOutput(textDelta = remaining)
        }
    }

    fun reset() {
        buffer.clear()
        inThinking = false
        activeCloseTag = null
    }

    private data class TagMatch(val index: Int, val tag: String)

    private fun findEarliestTag(text: String, tags: List<String>): TagMatch? {
        var best: TagMatch? = null
        for (tag in tags) {
            val idx = text.indexOf(tag, ignoreCase = true)
            if (idx >= 0 && (best == null || idx < best.index || (idx == best.index && tag.length > best.tag.length))) {
                best = TagMatch(idx, tag)
            }
        }
        return best
    }

    private fun partialPrefixHoldback(text: String, tags: List<String>): Int {
        var maxHold = 0
        val maxTagLen = tags.maxOf { it.length }
        val checkStart = maxOf(0, text.length - maxTagLen + 1)
        for (i in checkStart until text.length) {
            val suffix = text.substring(i)
            for (tag in tags) {
                if (tag.startsWith(suffix, ignoreCase = true) && suffix.length < tag.length) {
                    if (suffix.length > maxHold) {
                        maxHold = suffix.length
                    }
                }
            }
        }
        return maxHold
    }
}
