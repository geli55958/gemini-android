package com.geminidesktop.android.ui.markdown

/**
 * A single extracted LaTeX math segment replaced with an alphanumeric placeholder token
 * before feeding Markdown into the CommonMark AST parser.
 */
data class MathSegment(
    val id: String,
    val rawLatex: String,
    val normalizedLatex: String,
    val isBlock: Boolean,
    val isIncomplete: Boolean = false
)

/**
 * Result of [MarkdownMathPreprocessor.preprocess].
 */
data class PreprocessedMarkdown(
    val markdown: String,
    val segments: Map<String, MathSegment>
)

/**
 * Pure-Kotlin, code-safe LaTeX math extractor and normalizer.
 *
 * Extracts:
 * - Block `$$ ... $$` (single-line, multi-line, and incomplete streaming blocks)
 * - Block `\[ ... \]` (single-line, multi-line, and incomplete streaming blocks)
 * - Standalone LaTeX environments (`equation`, `align`, `aligned`, `gather`, `cases`,
 *   `pmatrix`, `bmatrix`, `vmatrix`, `Bmatrix`, `Vmatrix`, plus starred variants)
 * - Inline `\( ... \)` (same-paragraph)
 * - Inline `$ ... $` (same-paragraph, with currency false-positive guards)
 *
 * Regions inside fenced code blocks (`` ``` `` / `~~~`) and inline code spans
 * (matching backtick runs) are copied verbatim and never scanned for math.
 */
object MarkdownMathPreprocessor {

    private val BLOCK_TOKEN_REGEX = Regex("MATHBLOCKTOKEN(\\d+)END")
    private val INLINE_TOKEN_REGEX = Regex("MATHINLINETOKEN(\\d+)END")
    private val ANY_TOKEN_REGEX = Regex("MATH(?:BLOCK|INLINE)TOKEN\\d+END")

    private val STANDALONE_ENVIRONMENTS = setOf(
        "equation", "equation*",
        "align", "align*",
        "aligned",
        "gather", "gather*",
        "gathered",
        "eqnarray", "eqnarray*",
        "cases",
        "pmatrix", "bmatrix", "vmatrix", "Bmatrix", "Vmatrix"
    )

    private val MULTILINE_PROMOTE_ENVIRONMENTS = setOf(
        "matrix", "pmatrix", "bmatrix", "Bmatrix", "vmatrix", "Vmatrix",
        "cases", "dcases", "rcases",
        "aligned", "align", "align*",
        "gathered", "gather", "gather*",
        "array", "eqnarray", "eqnarray*",
        "split", "multline", "multline*"
    )

    private val BEGIN_ENV_REGEX = Regex("""\\begin\{([A-Za-z]+\*?)\}""")
    private val BLOCKQUOTE_PREFIX_REGEX = Regex("""^(?:\s{0,3}>\s?)+""")
    private val LIST_ITEM_PREFIX_REGEX = Regex("""^(\s*(?:[-*+]|\d+[.)])\s+)""")

    private val MATH_OPERATOR_CHARS = charArrayOf('=', '+', '-', '*', '/', '^', '_', '<', '>', '\\', '{', '}', '|', '∑', '∫', '×', '÷', '±')

    private val TEXT_WRAPPING_COMMANDS = listOf(
        "\\text{", "\\textbf{", "\\textit{", "\\textrm{", "\\textsf{", "\\texttt{",
        "\\mathrm{", "\\mbox{", "\\hbox{"
    )

    private val TAG_REGEX = Regex("""\\tag\*?\{([^{}]*)\}""")
    private val STRAY_NONUMBER_REGEX = Regex("""\\(?:nonumber|notag)\b""")
    private val CJK_RUN_REGEX = Regex("""[\u3400-\u4DBF\u4E00-\u9FFF\uF900-\uFAFF\u3000-\u303F\uFF00-\uFFEF]+""")

    fun isBlockToken(text: String): Boolean = BLOCK_TOKEN_REGEX.matches(text.trim())

    fun findAllTokens(text: String): Sequence<MatchResult> = ANY_TOKEN_REGEX.findAll(text)

    fun isBlockTokenValue(token: String): Boolean = BLOCK_TOKEN_REGEX.matches(token)

    fun isInlineTokenValue(token: String): Boolean = INLINE_TOKEN_REGEX.matches(token)

    fun preprocess(input: String): PreprocessedMarkdown {
        if (input.isEmpty()) return PreprocessedMarkdown("", emptyMap())

        val src = input.replace("\r\n", "\n").replace('\r', '\n')
        val out = StringBuilder(src.length + 64)
        val segments = LinkedHashMap<String, MathSegment>()
        var blockCounter = 0
        var inlineCounter = 0

        fun nextBlockSegment(raw: String, incomplete: Boolean): MathSegment {
            val token = "MATHBLOCKTOKEN${blockCounter++}END"
            val trimmed = raw.trim()
            val seg = MathSegment(
                id = token,
                rawLatex = trimmed,
                normalizedLatex = normalizeLatexForJLatexMath(trimmed),
                isBlock = true,
                isIncomplete = incomplete
            )
            segments[token] = seg
            return seg
        }

        fun nextInlineSegment(raw: String): MathSegment {
            val token = "MATHINLINETOKEN${inlineCounter++}END"
            val trimmed = raw.trim()
            val seg = MathSegment(
                id = token,
                rawLatex = trimmed,
                normalizedLatex = normalizeLatexForJLatexMath(trimmed),
                isBlock = false,
                isIncomplete = false
            )
            segments[token] = seg
            return seg
        }

        fun emitBlockToken(token: String, linePrefix: String, prevContextLine: String?) {
            // Preserve blockquote prefix if block math appeared inside a blockquote.
            val effectivePrefix = if (linePrefix.isNotEmpty()) {
                linePrefix
            } else {
                // Keep a clean paragraph break before the token.
                ""
            }
            if (out.isNotEmpty() && out.last() != '\n') {
                out.append('\n')
            }
            val needsBlankBefore = prevContextLine != null && prevContextLine.isNotBlank() &&
                !isBlankOutputTail(out)
            if (needsBlankBefore) {
                if (effectivePrefix.isNotEmpty()) {
                    out.append(effectivePrefix.trimEnd()).append('\n')
                } else {
                    out.append('\n')
                }
            }
            out.append(effectivePrefix).append(token).append('\n')
            if (effectivePrefix.isNotEmpty()) {
                out.append(effectivePrefix.trimEnd()).append('\n')
            } else {
                out.append('\n')
            }
        }

        val n = src.length
        var i = 0
        var atLineStart = true
        var activeFenceChar = '\u0000'
        var activeFenceLen = 0
        var lastNonBlankLine: String? = null
        var currentLineStartInSrc = 0

        while (i < n) {
            // Handle fenced code blocks when at line start
            if (atLineStart) {
                currentLineStartInSrc = i
                val lineEnd = src.indexOf('\n', i).let { if (it == -1) n else it }
                val line = src.substring(i, lineEnd)
                val fenceCheck = detectFence(line)

                if (activeFenceChar != '\u0000') {
                    // Inside a fenced code block: copy verbatim until matching closing fence
                    out.append(line)
                    if (lineEnd < n) out.append('\n')
                    if (fenceCheck != null &&
                        fenceCheck.first == activeFenceChar &&
                        fenceCheck.second >= activeFenceLen &&
                        line.trim().drop(fenceCheck.second).isBlank()
                    ) {
                        activeFenceChar = '\u0000'
                        activeFenceLen = 0
                    }
                    lastNonBlankLine = line.takeIf { it.isNotBlank() } ?: lastNonBlankLine
                    i = if (lineEnd < n) lineEnd + 1 else n
                    atLineStart = true
                    continue
                } else if (fenceCheck != null) {
                    activeFenceChar = fenceCheck.first
                    activeFenceLen = fenceCheck.second
                    out.append(line)
                    if (lineEnd < n) out.append('\n')
                    lastNonBlankLine = line
                    i = if (lineEnd < n) lineEnd + 1 else n
                    atLineStart = true
                    continue
                }
            }

            val c = src[i]

            // 1. Inline code span (`...`, ``...``, etc.) -> copy verbatim
            if (c == '`' && !isEscaped(src, i)) {
                val runLen = countRun(src, i, '`')
                val closeIdx = findClosingBacktickRun(src, i + runLen, runLen)
                if (closeIdx != -1) {
                    val end = closeIdx + runLen
                    out.append(src, i, end)
                    atLineStart = false
                    i = end
                    continue
                } else {
                    out.append(src, i, i + runLen)
                    atLineStart = false
                    i += runLen
                    continue
                }
            }

            // Determine optional blockquote prefix at start of line
            val quotePrefix = if (atLineStart) {
                BLOCKQUOTE_PREFIX_REGEX.find(src.substring(i, src.indexOf('\n', i).let { if (it == -1) n else it }))
                    ?.value.orEmpty()
            } else {
                ""
            }
            val afterPrefixIdx = if (quotePrefix.isNotEmpty()) {
                val wsStart = i + quotePrefix.length
                wsStart
            } else {
                i
            }

            // 2. Block math $$ ... $$
            if (c == '$' && i + 1 < n && src[i + 1] == '$' && !isEscaped(src, i)) {
                val closeIdx = findClosingUnescaped(src, i + 2, "$$")
                if (closeIdx != -1) {
                    val raw = src.substring(i + 2, closeIdx)
                    val seg = nextBlockSegment(raw, incomplete = false)
                    emitBlockToken(seg.id, linePrefix = "", prevContextLine = lastNonBlankLine)
                    lastNonBlankLine = seg.id
                    i = closeIdx + 2
                    // Consume trailing horizontal spaces + single newline cleanly
                    while (i < n && (src[i] == ' ' || src[i] == '\t')) i++
                    if (i < n && src[i] == '\n') {
                        i++
                        atLineStart = true
                    } else {
                        atLineStart = (i >= n)
                    }
                    continue
                } else {
                    // Unclosed $$ during streaming
                    val raw = src.substring(i + 2)
                    val seg = nextBlockSegment(raw, incomplete = true)
                    emitBlockToken(seg.id, linePrefix = "", prevContextLine = lastNonBlankLine)
                    break
                }
            }

            // Check if current line starts with blockquote prefix + block math starter
            if (quotePrefix.isNotEmpty() && afterPrefixIdx < n) {
                val nextTwo = src.substring(afterPrefixIdx, (afterPrefixIdx + 2).coerceAtMost(n))
                if (nextTwo == "$$" || nextTwo == "\\[") {
                    val openDelim = nextTwo
                    val closeDelim = if (openDelim == "$$") "$$" else "\\]"
                    val closeIdx = findClosingUnescaped(src, afterPrefixIdx + 2, closeDelim)
                    if (closeIdx != -1) {
                        val raw = stripBlockquotePrefixes(src.substring(afterPrefixIdx + 2, closeIdx))
                        val seg = nextBlockSegment(raw, incomplete = false)
                        emitBlockToken(seg.id, linePrefix = quotePrefix, prevContextLine = lastNonBlankLine)
                        lastNonBlankLine = seg.id
                        i = closeIdx + 2
                        while (i < n && (src[i] == ' ' || src[i] == '\t')) i++
                        if (i < n && src[i] == '\n') {
                            i++
                            atLineStart = true
                        } else {
                            atLineStart = (i >= n)
                        }
                        continue
                    } else {
                        val raw = stripBlockquotePrefixes(src.substring(afterPrefixIdx + 2))
                        val seg = nextBlockSegment(raw, incomplete = true)
                        emitBlockToken(seg.id, linePrefix = quotePrefix, prevContextLine = lastNonBlankLine)
                        break
                    }
                }
            }

            // 3. Block math \[ ... \]
            if (c == '\\' && i + 1 < n && src[i + 1] == '[' && !isEscaped(src, i)) {
                val closeIdx = findClosingUnescaped(src, i + 2, "\\]")
                if (closeIdx != -1) {
                    val raw = src.substring(i + 2, closeIdx)
                    val seg = nextBlockSegment(raw, incomplete = false)
                    emitBlockToken(seg.id, linePrefix = "", prevContextLine = lastNonBlankLine)
                    lastNonBlankLine = seg.id
                    i = closeIdx + 2
                    while (i < n && (src[i] == ' ' || src[i] == '\t')) i++
                    if (i < n && src[i] == '\n') {
                        i++
                        atLineStart = true
                    } else {
                        atLineStart = (i >= n)
                    }
                    continue
                } else {
                    // Unclosed \[ during streaming
                    val raw = src.substring(i + 2)
                    val seg = nextBlockSegment(raw, incomplete = true)
                    emitBlockToken(seg.id, linePrefix = "", prevContextLine = lastNonBlankLine)
                    break
                }
            }

            // 4. Standalone LaTeX environments: \begin{env} ... \end{env}
            if (c == '\\' && src.startsWith("\\begin{", i) && !isEscaped(src, i)) {
                val beginMatch = BEGIN_ENV_REGEX.find(src, i)
                if (beginMatch != null && beginMatch.range.first == i) {
                    val envName = beginMatch.groupValues[1]
                    if (envName in STANDALONE_ENVIRONMENTS) {
                        val endTag = "\\end{$envName}"
                        val endIdx = findMatchingEnvEnd(src, beginMatch.range.last + 1, envName)
                        if (endIdx != -1) {
                            val raw = src.substring(i, endIdx + endTag.length)
                            val seg = nextBlockSegment(raw, incomplete = false)
                            emitBlockToken(seg.id, linePrefix = "", prevContextLine = lastNonBlankLine)
                            lastNonBlankLine = seg.id
                            i = endIdx + endTag.length
                            while (i < n && (src[i] == ' ' || src[i] == '\t')) i++
                            if (i < n && src[i] == '\n') {
                                i++
                                atLineStart = true
                            } else {
                                atLineStart = (i >= n)
                            }
                            continue
                        } else {
                            // Unclosed standalone environment during streaming
                            val raw = src.substring(i)
                            val seg = nextBlockSegment(raw, incomplete = true)
                            emitBlockToken(seg.id, linePrefix = "", prevContextLine = lastNonBlankLine)
                            break
                        }
                    }
                }
            }

            // 5. Inline math \( ... \)
            if (c == '\\' && i + 1 < n && src[i + 1] == '(' && !isEscaped(src, i)) {
                val closeIdx = findClosingInline(src, i + 2, "\\)")
                if (closeIdx != -1) {
                    val raw = src.substring(i + 2, closeIdx)
                    if (raw.isNotBlank()) {
                        val seg = if (shouldPromoteInlineToDisplayMath(raw)) {
                            nextBlockSegment(raw, incomplete = false)
                        } else {
                            nextInlineSegment(raw)
                        }
                        out.append(seg.id)
                        atLineStart = false
                        i = closeIdx + 2
                        continue
                    }
                }
            }

            // 6. Inline math $ ... $ (with currency guard, plus spaced-delimiter support for tall environments)
            if (c == '$' && !isEscaped(src, i) && (i + 1 >= n || src[i + 1] != '$')) {
                val nextCh = src.getOrNull(i + 1)
                if (nextCh != null) {
                    val closeIdx = findClosingInlineDollar(src, i + 1)
                    if (closeIdx != -1) {
                        val raw = src.substring(i + 1, closeIdx)
                        val trimmedRaw = raw.trim()
                        val hasTightDelims = !nextCh.isWhitespace() && raw.isNotEmpty() && !raw.last().isWhitespace()
                        val isExplicitSpacedEnv = !hasTightDelims &&
                            trimmedRaw.contains("\\begin{") &&
                            shouldPromoteInlineToDisplayMath(trimmedRaw)
                        if ((hasTightDelims && !looksLikeCurrency(raw, src.getOrNull(closeIdx + 1))) || isExplicitSpacedEnv) {
                            val seg = if (shouldPromoteInlineToDisplayMath(trimmedRaw)) {
                                nextBlockSegment(trimmedRaw, incomplete = false)
                            } else {
                                nextInlineSegment(trimmedRaw)
                            }
                            out.append(seg.id)
                            atLineStart = false
                            i = closeIdx + 1
                            continue
                        }
                    }
                }
            }

            // Default: copy character
            out.append(c)
            if (c == '\n') {
                val line = src.substring(currentLineStartInSrc, i)
                if (line.isNotBlank()) lastNonBlankLine = line
                currentLineStartInSrc = i + 1
                atLineStart = true
            } else if (!c.isWhitespace()) {
                atLineStart = false
            }
            i++
        }

        // Preserve any trailing blank lines from non-empty math-only documents cleanly
        return PreprocessedMarkdown(
            markdown = out.toString(),
            segments = segments
        )
    }

    /**
     * Detects inline LaTeX formulas that contain 2+ rows (e.g. `\begin{bmatrix} 1 \\ 2 \end{bmatrix}`,
     * `pmatrix`, `cases`, `aligned`, `array`, or 3+ row `smallmatrix`) which would exceed 2.0x body
     * line height and tear paragraph rhythm if rendered inline.
     *
     * Single-row matrices/vectors (no non-trailing `\\`) stay inline.
     */
    fun shouldPromoteInlineToDisplayMath(rawLatex: String): Boolean {
        val trimmed = rawLatex.trim()
        if (trimmed.isEmpty() || !trimmed.contains("\\\\")) return false

        var searchFrom = 0
        var matchedKnownEnv = false
        while (searchFrom < trimmed.length) {
            val match = BEGIN_ENV_REGEX.find(trimmed, searchFrom) ?: break
            val envName = match.groupValues[1]
            val bodyStart = match.range.last + 1
            val endIdx = findMatchingEnvEnd(trimmed, bodyStart, envName)
            val body = if (endIdx != -1) trimmed.substring(bodyStart, endIdx) else trimmed.substring(bodyStart)
            if (envName in MULTILINE_PROMOTE_ENVIRONMENTS) {
                matchedKnownEnv = true
                if (countNonEmptyLatexRows(body) >= 2) return true
            } else if (envName == "smallmatrix") {
                matchedKnownEnv = true
                if (countNonEmptyLatexRows(body) >= 3) return true
            }
            searchFrom = if (endIdx != -1) endIdx + "\\end{$envName}".length else bodyStart
        }

        // Bare multi-line break `\\` outside environments (e.g. `a = 1 \\ b = 2`)
        if (!matchedKnownEnv && countNonEmptyLatexRows(trimmed) >= 2) {
            return true
        }
        return false
    }

    private fun countNonEmptyLatexRows(body: String): Int {
        var rows = 0
        var currentHasContent = false
        var i = 0
        val n = body.length
        while (i < n) {
            if (body[i] == '\\' && i + 1 < n && body[i + 1] == '\\') {
                if (currentHasContent) {
                    rows++
                    currentHasContent = false
                }
                i += 2
                // Skip optional starred form `\\*` and optional row spacing `[4pt]`
                if (i < n && body[i] == '*') i++
                while (i < n && body[i].isWhitespace()) i++
                if (i < n && body[i] == '[') {
                    val closeBracket = body.indexOf(']', i + 1)
                    if (closeBracket != -1) i = closeBracket + 1
                }
                continue
            }
            if (!body[i].isWhitespace()) {
                currentHasContent = true
            }
            i++
        }
        if (currentHasContent) rows++
        return rows
    }

    /**
     * Normalizes LLM-emitted LaTeX commands into the subset cleanly supported by JLaTeXMath
     * (including `align*` -> `aligned`, `\implies`, `\bm`, `\operatorname`, `\dfrac`, CJK `\text{}`).
     */
    fun normalizeLatexForJLatexMath(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return s

        // Strip outer equation / equation* wrappers
        s = stripOuterEnvironment(s, "equation*")
        s = stripOuterEnvironment(s, "equation")

        // Convert display-only multi-line environments to inner equivalents accepted by JLaTeXMath
        s = s.replace("\\begin{align*}", "\\begin{aligned}")
            .replace("\\end{align*}", "\\end{aligned}")
            .replace("\\begin{align}", "\\begin{aligned}")
            .replace("\\end{align}", "\\end{aligned}")
            .replace("\\begin{eqnarray*}", "\\begin{aligned}")
            .replace("\\end{eqnarray*}", "\\end{aligned}")
            .replace("\\begin{eqnarray}", "\\begin{aligned}")
            .replace("\\end{eqnarray}", "\\end{aligned}")
            .replace("\\begin{gather*}", "\\begin{gathered}")
            .replace("\\end{gather*}", "\\end{gathered}")
            .replace("\\begin{gather}", "\\begin{gathered}")
            .replace("\\end{gather}", "\\end{gathered}")

        // Remove unsupported numbering tags
        s = TAG_REGEX.replace(s) { m ->
            val label = m.groupValues[1].trim()
            if (label.isEmpty()) "" else " \\quad ($label)"
        }
        s = STRAY_NONUMBER_REGEX.replace(s, "")

        // Normalize common aliases not always present in JLaTeXMath 0.2.0
        s = s.replace("\\implies", "\\Rightarrow")
            .replace("\\impliedby", "\\Leftarrow")
            .replace("\\iff", "\\Leftrightarrow")
            .replace("\\bm{", "\\mathbf{")
            .replace("\\boldsymbol{", "\\mathbf{")
            .replace("\\operatorname*{", "\\mathrm{")
            .replace("\\operatorname{", "\\mathrm{")
            .replace("\\dfrac", "\\frac")
            .replace("\\tfrac", "\\frac")
            .replace("\\lt", "<")
            .replace("\\gt", ">")

        // Wrap bare CJK runs outside \text{...}/\mathrm{...}/\mbox{...} into \text{...}
        s = wrapBareCjkInText(s)

        return s.trim()
    }

    private fun stripOuterEnvironment(input: String, envName: String): String {
        val begin = "\\begin{$envName}"
        val end = "\\end{$envName}"
        val trimmed = input.trim()
        return if (trimmed.startsWith(begin) && trimmed.endsWith(end)) {
            trimmed.substring(begin.length, trimmed.length - end.length).trim()
        } else {
            input
        }
    }

    private fun wrapBareCjkInText(latex: String): String {
        if (!CJK_RUN_REGEX.containsMatchIn(latex)) return latex

        val out = StringBuilder(latex.length + 16)
        var i = 0
        var braceDepth = 0
        val textModeDepths = ArrayDeque<Int>()

        while (i < latex.length) {
            if (textModeDepths.isEmpty()) {
                val cmd = TEXT_WRAPPING_COMMANDS.firstOrNull { latex.startsWith(it, i) }
                if (cmd != null) {
                    out.append(cmd)
                    i += cmd.length
                    braceDepth++
                    textModeDepths.addLast(braceDepth)
                    continue
                }
            }

            val ch = latex[i]
            if (ch == '\\' && i + 1 < latex.length) {
                out.append(ch).append(latex[i + 1])
                i += 2
                continue
            }
            if (ch == '{') {
                braceDepth++
                out.append(ch)
                i++
                continue
            }
            if (ch == '}') {
                if (textModeDepths.isNotEmpty() && textModeDepths.last() == braceDepth) {
                    textModeDepths.removeLast()
                }
                braceDepth = (braceDepth - 1).coerceAtLeast(0)
                out.append(ch)
                i++
                continue
            }

            if (textModeDepths.isEmpty() && isCjkChar(ch)) {
                val start = i
                while (i < latex.length && isCjkChar(latex[i])) i++
                out.append("\\text{").append(latex, start, i).append('}')
                continue
            }

            out.append(ch)
            i++
        }

        return out.toString()
    }

    private fun isCjkChar(c: Char): Boolean {
        val code = c.code
        return code in 0x3400..0x4DBF ||
            code in 0x4E00..0x9FFF ||
            code in 0xF900..0xFAFF ||
            code in 0x3000..0x303F ||
            code in 0xFF00..0xFFEF
    }

    private fun detectFence(line: String): Pair<Char, Int>? {
        var idx = 0
        while (idx < line.length && idx < 3 && line[idx] == ' ') idx++
        if (idx >= line.length) return null
        val ch = line[idx]
        if (ch != '`' && ch != '~') return null
        val len = countRun(line, idx, ch)
        return if (len >= 3) ch to len else null
    }

    private fun countRun(s: String, start: Int, ch: Char): Int {
        var i = start
        while (i < s.length && s[i] == ch) i++
        return i - start
    }

    private fun findClosingBacktickRun(s: String, from: Int, runLen: Int): Int {
        var i = from
        while (i < s.length) {
            if (s[i] == '`') {
                val len = countRun(s, i, '`')
                if (len == runLen) return i
                i += len
            } else {
                i++
            }
        }
        return -1
    }

    private fun isEscaped(s: String, index: Int): Boolean {
        var backslashes = 0
        var i = index - 1
        while (i >= 0 && s[i] == '\\') {
            backslashes++
            i--
        }
        return (backslashes % 2) == 1
    }

    private fun findClosingUnescaped(s: String, from: Int, delim: String): Int {
        var i = from
        while (i <= s.length - delim.length) {
            if (s.startsWith(delim, i) && !isEscaped(s, i)) {
                return i
            }
            i++
        }
        return -1
    }

    private fun findClosingInline(s: String, from: Int, delim: String): Int {
        var i = from
        while (i <= s.length - delim.length) {
            // Do not cross a blank line (paragraph boundary)
            if (s[i] == '\n' && i + 1 < s.length && s[i + 1] == '\n') {
                return -1
            }
            if (s.startsWith(delim, i) && !isEscaped(s, i)) {
                return i
            }
            i++
        }
        return -1
    }

    private fun findClosingInlineDollar(s: String, from: Int): Int {
        var i = from
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\n' && i + 1 < s.length && s[i + 1] == '\n') {
                return -1
            }
            if (ch == '$' && !isEscaped(s, i)) {
                if (i + 1 < s.length && s[i + 1] == '$') {
                    return -1
                }
                return i
            }
            i++
        }
        return -1
    }

    private fun looksLikeCurrency(candidate: String, afterClosing: Char?): Boolean {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return true
        // Closing `$` followed immediately by digit is usually `$5$10` / currency range
        if (afterClosing != null && afterClosing.isDigit()) return true
        // Starts with digit and contains whitespace without any LaTeX command or math operator
        if (trimmed.first().isDigit() && trimmed.any { it.isWhitespace() }) {
            val hasMathSyntax = trimmed.any { it in MATH_OPERATOR_CHARS }
            if (!hasMathSyntax) return true
        }
        return false
    }

    private fun findMatchingEnvEnd(s: String, from: Int, envName: String): Int {
        val beginToken = "\\begin{$envName}"
        val endToken = "\\end{$envName}"
        var depth = 1
        var i = from
        while (i < s.length) {
            val nextBegin = s.indexOf(beginToken, i)
            val nextEnd = s.indexOf(endToken, i)
            if (nextEnd == -1) return -1
            if (nextBegin != -1 && nextBegin < nextEnd) {
                depth++
                i = nextBegin + beginToken.length
            } else {
                depth--
                if (depth == 0) return nextEnd
                i = nextEnd + endToken.length
            }
        }
        return -1
    }

    private fun stripBlockquotePrefixes(raw: String): String {
        return raw.split('\n').joinToString("\n") { line ->
            val m = BLOCKQUOTE_PREFIX_REGEX.find(line)
            if (m != null) line.substring(m.value.length) else line
        }
    }

    private fun isBlankOutputTail(out: StringBuilder): Boolean {
        if (out.isEmpty()) return true
        val len = out.length
        return len >= 2 && out[len - 1] == '\n' && out[len - 2] == '\n'
    }
}
