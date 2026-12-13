package com.geminidesktop.android.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Fast, 60fps Compose-native Markdown renderer supporting:
 * - Headings (#..######), paragraphs, bold/italic/strikethrough/inline-code/links
 * - Unordered, ordered, and task lists, blockquotes, horizontal rules
 * - GFM pipe tables (horizontally scrollable)
 * - Fenced code blocks delegating to [CodeBlockCard]
 * - Inline ($...$) and block ($$...$$) LaTeX math converted to crisp Unicode math
 * - Clickable [来源N] inline citation pills styled in Gemini tonal blue
 */
@Composable
fun MarkdownRenderer(
    markdown: String,
    modifier: Modifier = Modifier,
    onCitationClick: ((Int) -> Unit)? = null,
    onLinkClick: ((String) -> Unit)? = null,
    onCodePreviewClick: ((code: String, language: String) -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val uriHandler = LocalUriHandler.current
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    val handleLink: (String) -> Unit = remember(onLinkClick, uriHandler) {
        { url ->
            if (onLinkClick != null) {
                onLinkClick(url)
            } else {
                runCatching { uriHandler.openUri(url) }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> HeadingBlockView(
                    block = block,
                    colors = colors,
                    onCitationClick = onCitationClick,
                    onLinkClick = handleLink
                )

                is MarkdownBlock.Paragraph -> {
                    val annotated = remember(block.text, colors, onCitationClick, handleLink) {
                        parseInlineMarkdown(
                            text = block.text,
                            colors = colors,
                            onCitationClick = onCitationClick,
                            onLinkClick = handleLink
                        )
                    }
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary)
                    )
                }

                is MarkdownBlock.CodeBlock -> CodeBlockCard(
                    code = block.code,
                    language = block.language,
                    onPreviewClick = onCodePreviewClick
                )

                is MarkdownBlock.MathBlock -> MathBlockCard(
                    latex = block.latex,
                    colors = colors
                )

                is MarkdownBlock.Quote -> QuoteBlockView(
                    lines = block.lines,
                    colors = colors,
                    onCitationClick = onCitationClick,
                    onLinkClick = handleLink
                )

                is MarkdownBlock.UnorderedList -> UnorderedListView(
                    items = block.items,
                    colors = colors,
                    onCitationClick = onCitationClick,
                    onLinkClick = handleLink
                )

                is MarkdownBlock.OrderedList -> OrderedListView(
                    items = block.items,
                    colors = colors,
                    onCitationClick = onCitationClick,
                    onLinkClick = handleLink
                )

                is MarkdownBlock.Table -> TableBlockView(
                    table = block,
                    colors = colors,
                    onCitationClick = onCitationClick,
                    onLinkClick = handleLink
                )

                MarkdownBlock.HorizontalRule -> HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = colors.borderSubtle
                )
            }
        }
    }
}

@Composable
private fun HeadingBlockView(
    block: MarkdownBlock.Heading,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
) {
    val baseBody = MaterialTheme.typography.bodyLarge
    val style = when (block.level) {
        1 -> baseBody.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
        2 -> baseBody.copy(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold)
        3 -> baseBody.copy(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
        4 -> baseBody.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
        else -> baseBody.copy(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    }.copy(color = colors.textPrimary)

    val annotated = remember(block.text, colors, onCitationClick, onLinkClick) {
        parseInlineMarkdown(block.text, colors, onCitationClick, onLinkClick)
    }

    Text(
        text = annotated,
        style = style,
        modifier = Modifier.padding(top = if (block.level <= 2) 6.dp else 2.dp)
    )
}

@Composable
private fun MathBlockCard(
    latex: String,
    colors: GeminiColorTokens
) {
    val formatted = remember(latex) { formatLatexToUnicode(latex.trim()) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.bgSurfaceTonal,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = formatted,
                style = TextStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 17.sp,
                    lineHeight = 26.sp,
                    color = colors.textPrimary
                )
            )
        }
    }
}

@Composable
private fun QuoteBlockView(
    lines: List<String>,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
) {
    val joined = remember(lines) { lines.joinToString("\n") }
    val annotated = remember(joined, colors, onCitationClick, onLinkClick) {
        parseInlineMarkdown(joined, colors, onCitationClick, onLinkClick)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.bgThinking)
            .padding(end = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(colors.accentPrimary)
        )
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyLarge.copy(color = colors.textSecondary),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun UnorderedListView(
    items: List<UnorderedListItem>,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            val annotated = remember(item.text, colors, onCitationClick, onLinkClick) {
                parseInlineMarkdown(item.text, colors, onCitationClick, onLinkClick)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (item.indent * 16).dp),
                verticalAlignment = Alignment.Top
            ) {
                if (item.checked != null) {
                    Icon(
                        imageVector = if (item.checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (item.checked) colors.accentPrimary else colors.textTertiary,
                        modifier = Modifier
                            .padding(top = 3.dp, end = 8.dp)
                            .size(18.dp)
                    )
                } else {
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = colors.textSecondary,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = Modifier.padding(end = 10.dp)
                    )
                }
                Text(
                    text = annotated,
                    style = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OrderedListView(
    items: List<OrderedListItem>,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            val annotated = remember(item.text, colors, onCitationClick, onLinkClick) {
                parseInlineMarkdown(item.text, colors, onCitationClick, onLinkClick)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (item.indent * 16).dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "${item.number}.",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = colors.textSecondary,
                        fontWeight = FontWeight.Medium
                    ),
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = annotated,
                    style = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TableBlockView(
    table: MarkdownBlock.Table,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = colors.bgSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .background(colors.bgSurfaceTonal)
                    .padding(vertical = 8.dp)
            ) {
                table.headers.forEach { header ->
                    val annotated = remember(header, colors, onCitationClick, onLinkClick) {
                        parseInlineMarkdown(header, colors, onCitationClick, onLinkClick)
                    }
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        ),
                        modifier = Modifier
                            .widthIn(min = 100.dp, max = 240.dp)
                            .padding(horizontal = 12.dp)
                    )
                }
            }

            // Data rows
            table.rows.forEach { row ->
                HorizontalDivider(color = colors.borderSubtle)
                Row(modifier = Modifier.padding(vertical = 8.dp)) {
                    for (colIdx in table.headers.indices) {
                        val cell = row.getOrElse(colIdx) { "" }
                        val annotated = remember(cell, colors, onCitationClick, onLinkClick) {
                            parseInlineMarkdown(cell, colors, onCitationClick, onLinkClick)
                        }
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = colors.textPrimary
                            ),
                            modifier = Modifier
                                .widthIn(min = 100.dp, max = 240.dp)
                                .padding(horizontal = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// Block AST & Parser
// =============================================================================

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class MathBlock(val latex: String) : MarkdownBlock
    data class Quote(val lines: List<String>) : MarkdownBlock
    data class UnorderedList(val items: List<UnorderedListItem>) : MarkdownBlock
    data class OrderedList(val items: List<OrderedListItem>) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
}

private data class UnorderedListItem(
    val text: String,
    val indent: Int = 0,
    val checked: Boolean? = null
)

private data class OrderedListItem(
    val number: Int,
    val text: String,
    val indent: Int = 0
)

private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.+)$")
private val HR_REGEX = Regex("^(\\s*([-*_])\\s*){3,}$")
private val UNORDERED_ITEM_REGEX = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val TASK_PREFIX_REGEX = Regex("^\\[([ xX])]\\s+(.*)$")
private val ORDERED_ITEM_REGEX = Regex("^(\\s*)(\\d+)\\.\\s+(.*)$")
private val TABLE_SEPARATOR_REGEX = Regex("^\\|?(\\s*:?-+:?\\s*\\|)+(\\s*:?-+:?\\s*)?\\|?$")

private fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    if (markdown.isBlank()) return emptyList()
    val lines = markdown.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // 1. Fenced code block ```lang
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            i++
            val codeLines = mutableListOf<String>()
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++ // consume closing ```
            blocks.add(MarkdownBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n")))
            continue
        }

        // 2. Block LaTeX math $$ ... $$
        if (trimmed.startsWith("$$")) {
            val afterOpen = trimmed.removePrefix("$$")
            if (afterOpen.endsWith("$$") && afterOpen.length >= 2) {
                val content = afterOpen.removeSuffix("$$").trim()
                blocks.add(MarkdownBlock.MathBlock(content))
                i++
            } else {
                val mathLines = mutableListOf<String>()
                if (afterOpen.isNotBlank()) mathLines.add(afterOpen)
                i++
                while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                    mathLines.add(lines[i])
                    i++
                }
                if (i < lines.size) {
                    val closing = lines[i].trim().removeSuffix("$$")
                    if (closing.isNotBlank()) mathLines.add(closing)
                    i++
                }
                blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n")))
            }
            continue
        }

        // 3. Horizontal rule
        if (HR_REGEX.matches(trimmed)) {
            blocks.add(MarkdownBlock.HorizontalRule)
            i++
            continue
        }

        // 4. Heading
        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val text = headingMatch.groupValues[2].trim().trimEnd('#').trim()
            blocks.add(MarkdownBlock.Heading(level = level, text = text))
            i++
            continue
        }

        // 5. GFM Pipe Table
        if (trimmed.contains('|') && i + 1 < lines.size && TABLE_SEPARATOR_REGEX.matches(lines[i + 1].trim())) {
            val headers = splitTableRow(trimmed)
            i += 2 // skip header + separator
            val rows = mutableListOf<List<String>>()
            while (i < lines.size) {
                val rowTrimmed = lines[i].trim()
                if (rowTrimmed.isEmpty() || !rowTrimmed.contains('|')) break
                rows.add(splitTableRow(rowTrimmed))
                i++
            }
            blocks.add(MarkdownBlock.Table(headers = headers, rows = rows))
            continue
        }

        // 6. Blockquote
        if (trimmed.startsWith(">")) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                i++
            }
            blocks.add(MarkdownBlock.Quote(quoteLines))
            continue
        }

        // 7. Unordered / Task list
        if (UNORDERED_ITEM_REGEX.matches(line)) {
            val items = mutableListOf<UnorderedListItem>()
            while (i < lines.size) {
                val m = UNORDERED_ITEM_REGEX.matchEntire(lines[i]) ?: break
                val indent = (m.groupValues[1].length / 2).coerceAtMost(3)
                val rawText = m.groupValues[2]
                val taskMatch = TASK_PREFIX_REGEX.matchEntire(rawText)
                if (taskMatch != null) {
                    val checked = taskMatch.groupValues[1].equals("x", ignoreCase = true)
                    items.add(UnorderedListItem(text = taskMatch.groupValues[2], indent = indent, checked = checked))
                } else {
                    items.add(UnorderedListItem(text = rawText, indent = indent, checked = null))
                }
                i++
            }
            blocks.add(MarkdownBlock.UnorderedList(items))
            continue
        }

        // 8. Ordered list
        if (ORDERED_ITEM_REGEX.matches(line)) {
            val items = mutableListOf<OrderedListItem>()
            while (i < lines.size) {
                val m = ORDERED_ITEM_REGEX.matchEntire(lines[i]) ?: break
                val indent = (m.groupValues[1].length / 2).coerceAtMost(3)
                val num = m.groupValues[2].toIntOrNull() ?: (items.size + 1)
                items.add(OrderedListItem(number = num, text = m.groupValues[3], indent = indent))
                i++
            }
            blocks.add(MarkdownBlock.OrderedList(items))
            continue
        }

        // 9. Paragraph (collect until blank line or next block starter)
        val paraLines = mutableListOf<String>()
        while (i < lines.size) {
            val cur = lines[i]
            val curTrim = cur.trim()
            if (curTrim.isEmpty()) break
            if (paraLines.isNotEmpty() && isBlockStarter(cur, curTrim, lines.getOrNull(i + 1))) break
            paraLines.add(cur)
            i++
        }
        blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString("\n")))
    }

    return blocks
}

private fun isBlockStarter(line: String, trimmed: String, nextLine: String?): Boolean {
    if (trimmed.startsWith("```") || trimmed.startsWith("$$") || trimmed.startsWith(">")) return true
    if (HEADING_REGEX.matches(trimmed) || HR_REGEX.matches(trimmed)) return true
    if (UNORDERED_ITEM_REGEX.matches(line) || ORDERED_ITEM_REGEX.matches(line)) return true
    if (trimmed.contains('|') && nextLine != null && TABLE_SEPARATOR_REGEX.matches(nextLine.trim())) return true
    return false
}

private fun splitTableRow(row: String): List<String> {
    var s = row.trim()
    if (s.startsWith("|")) s = s.substring(1)
    if (s.endsWith("|")) s = s.substring(0, s.length - 1)
    return s.split('|').map { it.trim() }
}

// =============================================================================
// Inline Markdown Parser (Bold, Italic, Strike, Code, Links, Math, [来源N])
// =============================================================================

private val CITATION_REGEX = Regex("^\\[来源(\\d+)]")

private fun parseInlineMarkdown(
    text: String,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
): AnnotatedString {
    val inlineCodeStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        background = colors.bgInlineCode,
        color = colors.textPrimary,
        fontSize = 13.5.sp
    )
    val inlineMathStyle = SpanStyle(
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        background = colors.bgSurfaceTonal,
        color = colors.textPrimary
    )
    val citationStyle = SpanStyle(
        color = colors.accentPrimary,
        background = colors.bgSurfaceActive,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    )
    val linkStyle = SpanStyle(
        color = colors.accentPrimary,
        textDecoration = TextDecoration.Underline
    )

    return buildAnnotatedString {
        val n = text.length
        var i = 0
        while (i < n) {
            val c = text[i]

            // 1. Escaped character
            if (c == '\\' && i + 1 < n) {
                append(text[i + 1])
                i += 2
                continue
            }

            // 2. Inline code `...`
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(inlineCodeStyle) {
                        append("\u00A0")
                        append(text.substring(i + 1, end))
                        append("\u00A0")
                    }
                    i = end + 1
                    continue
                }
            }

            // 3. Inline LaTeX $...$
            if (c == '$' && (i + 1 < n && text[i + 1] != '$')) {
                val end = text.indexOf('$', i + 1)
                if (end > i + 1 && !text.substring(i + 1, end).contains('\n')) {
                    val latex = text.substring(i + 1, end)
                    withStyle(inlineMathStyle) {
                        append("\u00A0")
                        append(formatLatexToUnicode(latex))
                        append("\u00A0")
                    }
                    i = end + 1
                    continue
                }
            }

            // 4. Clickable [来源N] citation pill
            if (c == '[') {
                val citationMatch = CITATION_REGEX.find(text.substring(i))
                if (citationMatch != null) {
                    val num = citationMatch.groupValues[1].toIntOrNull()
                    val fullMatch = citationMatch.value
                    if (num != null && onCitationClick != null) {
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "citation_$num",
                                styles = TextLinkStyles(style = citationStyle),
                                linkInteractionListener = { onCitationClick(num) }
                            )
                        ) {
                            append("\u00A0$fullMatch\u00A0")
                        }
                    } else {
                        withStyle(citationStyle) {
                            append("\u00A0$fullMatch\u00A0")
                        }
                    }
                    i += fullMatch.length
                    continue
                }

                // 5. Markdown link [label](url)
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen).trim()
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "link",
                                styles = TextLinkStyles(style = linkStyle),
                                linkInteractionListener = { onLinkClick(url) }
                            )
                        ) {
                            append(label)
                        }
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // 6. Bold + Italic ***...***
            if (text.startsWith("***", i)) {
                val end = text.indexOf("***", i + 3)
                if (end > i + 3) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 3, end))
                    }
                    i = end + 3
                    continue
                }
            }

            // 7. Bold **...** or __...__
            if (text.startsWith("**", i) || text.startsWith("__", i)) {
                val delim = text.substring(i, i + 2)
                val end = text.indexOf(delim, i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }

            // 8. Strikethrough ~~...~~
            if (text.startsWith("~~", i)) {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }

            // 9. Italic *...*
            if (c == '*' && i + 1 < n && text[i + 1] != ' ') {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1 && text[end - 1] != ' ') {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }

            append(c)
            i++
        }
    }
}

// =============================================================================
// LaTeX to Unicode Math Formatter
// =============================================================================

private val LATEX_SYMBOLS = listOf(
    "\\leftrightarrow" to "↔",
    "\\Leftrightarrow" to "⇔",
    "\\rightarrow" to "→",
    "\\Rightarrow" to "⇒",
    "\\leftarrow" to "←",
    "\\Leftarrow" to "⇐",
    "\\epsilon" to "ε",
    "\\partial" to "∂",
    "\\approx" to "≈",
    "\\forall" to "∀",
    "\\exists" to "∃",
    "\\subset" to "⊂",
    "\\supset" to "⊃",
    "\\lambda" to "λ",
    "\\Lambda" to "Λ",
    "\\otimes" to "⊗",
    "\\oplus" to "⊕",
    "\\alpha" to "α",
    "\\gamma" to "γ",
    "\\Gamma" to "Γ",
    "\\delta" to "δ",
    "\\Delta" to "Δ",
    "\\theta" to "θ",
    "\\Theta" to "Θ",
    "\\sigma" to "σ",
    "\\Sigma" to "Σ",
    "\\omega" to "ω",
    "\\Omega" to "Ω",
    "\\infty" to "∞",
    "\\nabla" to "∇",
    "\\times" to "×",
    "\\equiv" to "≡",
    "\\notin" to "∉",
    "\\cdots" to "⋯",
    "\\ldots" to "…",
    "\\dots" to "…",
    "\\beta" to "β",
    "\\cdot" to "·",
    "\\prod" to "∏",
    "\\sqrt" to "√",
    "\\neq" to "≠",
    "\\leq" to "≤",
    "\\geq" to "≥",
    "\\sum" to "∑",
    "\\int" to "∫",
    "\\tau" to "τ",
    "\\phi" to "φ",
    "\\Phi" to "Φ",
    "\\psi" to "ψ",
    "\\Psi" to "Ψ",
    "\\div" to "÷",
    "\\cup" to "∪",
    "\\cap" to "∩",
    "\\pi" to "π",
    "\\Pi" to "Π",
    "\\mu" to "μ",
    "\\le" to "≤",
    "\\ge" to "≥",
    "\\ne" to "≠",
    "\\pm" to "±",
    "\\mp" to "∓",
    "\\to" to "→",
    "\\in" to "∈"
)

private val SUPERSCRIPTS = mapOf(
    '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
    '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
    '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
    'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'y' to 'ʸ'
)

private val SUBSCRIPTS = mapOf(
    '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
    '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
    '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
    'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ',
    'n' to 'ₙ', 'o' to 'ₒ', 'x' to 'ₓ'
)

private val FRAC_REGEX = Regex("\\\\frac\\{([^{}]+)\\}\\{([^{}]+)\\}")
private val SQRT_BRACE_REGEX = Regex("\\\\sqrt\\{([^{}]+)\\}")
private val SUP_BRACE_REGEX = Regex("\\^\\{([^{}]+)\\}")
private val SUB_BRACE_REGEX = Regex("_\\{([^{}]+)\\}")
private val SUP_SINGLE_REGEX = Regex("\\^([0-9a-zA-Z+-])")
private val SUB_SINGLE_REGEX = Regex("_([0-9a-zA-Z+-])")

internal fun formatLatexToUnicode(latex: String): String {
    var result = latex
        .replace("\\left", "")
        .replace("\\right", "")
        .replace("\\,", " ")
        .replace("\\;", " ")
        .replace("\\quad", "  ")

    // Convert \frac{a}{b} -> (a)/(b)
    repeat(3) {
        result = FRAC_REGEX.replace(result) { m ->
            val num = m.groupValues[1].trim()
            val den = m.groupValues[2].trim()
            val numStr = if (num.length == 1) num else "($num)"
            val denStr = if (den.length == 1) den else "($den)"
            "$numStr/$denStr"
        }
    }

    // Convert \sqrt{x} -> √(x)
    result = SQRT_BRACE_REGEX.replace(result) { m ->
        val inner = m.groupValues[1].trim()
        if (inner.length == 1) "√$inner" else "√($inner)"
    }

    // Replace known LaTeX symbols
    for ((cmd, sym) in LATEX_SYMBOLS) {
        result = result.replace(cmd, sym)
    }

    // Superscripts & subscripts
    result = SUP_BRACE_REGEX.replace(result) { m -> toSuperscript(m.groupValues[1]) }
    result = SUB_BRACE_REGEX.replace(result) { m -> toSubscript(m.groupValues[1]) }
    result = SUP_SINGLE_REGEX.replace(result) { m -> toSuperscript(m.groupValues[1]) }
    result = SUB_SINGLE_REGEX.replace(result) { m -> toSubscript(m.groupValues[1]) }

    return result.replace("{", "").replace("}", "").trim()
}

private fun toSuperscript(s: String): String {
    return if (s.all { it in SUPERSCRIPTS }) {
        s.map { SUPERSCRIPTS[it] ?: it }.joinToString("")
    } else {
        "^($s)"
    }
}

private fun toSubscript(s: String): String {
    return if (s.all { it in SUBSCRIPTS }) {
        s.map { SUBSCRIPTS[it] ?: it }.joinToString("")
    } else {
        "_($s)"
    }
}
