package com.geminidesktop.android.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.ui.theme.GeminiCodeColors
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.delay

/**
 * Dual-theme syntax-highlighted code block card with Copy feedback and
 * optional sandboxed offline Preview for HTML, SVG, and Mermaid snippets.
 */
@Composable
fun CodeBlockCard(
    code: String,
    language: String,
    modifier: Modifier = Modifier,
    onPreviewClick: ((code: String, language: String) -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    var copied by remember(code) { mutableStateOf(false) }
    var showLocalPreview by remember { mutableStateOf(false) }

    val normalizedLang = remember(language) { language.trim().lowercase() }
    val displayLang = remember(normalizedLang) { normalizedLang.ifBlank { "text" } }
    val canPreview = remember(normalizedLang) { isPreviewableLanguage(normalizedLang) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val highlightedCode = remember(code, normalizedLang, colors.code) {
        highlightCode(
            code = code,
            language = normalizedLang,
            codeColors = colors.code
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.bgCode,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Language header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bgCodeHeader)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = displayLang,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = GeminiTheme.codeFontFamily
                    ),
                    color = colors.textSecondary
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (canPreview) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (onPreviewClick != null) {
                                        onPreviewClick(code, normalizedLang)
                                    } else {
                                        showLocalPreview = true
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = "预览",
                                tint = colors.accentPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "预览",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accentPrimary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString(code))
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                copied = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = if (copied) "已复制" else "复制",
                            tint = if (copied) colors.statusSuccess else colors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (copied) "已复制" else "复制",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) colors.statusSuccess else colors.textSecondary
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = colors.borderSubtle
            )

            // Horizontally scrollable monospace code body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = highlightedCode,
                        style = GeminiTheme.codeTextStyle.copy(color = colors.code.plain)
                    )
                }
            }
        }
    }

    if (showLocalPreview) {
        CodePreviewSheet(
            code = code,
            language = normalizedLang,
            onDismiss = { showLocalPreview = false }
        )
    }
}

internal fun isPreviewableLanguage(language: String): Boolean {
    return when (language.trim().lowercase()) {
        "html", "htm", "svg", "mermaid" -> true
        else -> false
    }
}

private val COMMON_KEYWORDS = setOf(
    // Kotlin / Java
    "package", "import", "class", "interface", "object", "fun", "val", "var", "return",
    "if", "else", "when", "for", "while", "do", "break", "continue", "try", "catch",
    "finally", "throw", "throws", "private", "protected", "public", "internal", "open",
    "abstract", "final", "override", "sealed", "data", "enum", "companion", "suspend",
    "inline", "noinline", "crossinline", "reified", "lateinit", "by", "in", "out", "is",
    "as", "this", "super", "null", "true", "false", "void", "static", "extends", "implements",
    "new", "switch", "case", "default",
    // Python
    "def", "lambda", "elif", "pass", "from", "with", "yield", "async", "await", "and",
    "or", "not", "None", "True", "False", "global", "nonlocal", "assert", "del", "raise",
    // JS / TS
    "function", "const", "let", "export", "typeof", "instanceof", "type", "readonly",
    "undefined", "of", "from",
    // C / C++ / Rust / Go / Swift
    "struct", "fn", "mut", "pub", "impl", "trait", "match", "use", "mod", "crate",
    "func", "go", "defer", "chan", "select", "range", "map", "guard", "protocol",
    "sizeof", "typedef", "namespace", "template", "typename", "virtual", "constexpr",
    // SQL / Shell
    "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
    "CREATE", "TABLE", "JOIN", "LEFT", "RIGHT", "INNER", "ON", "GROUP", "ORDER", "BY",
    "LIMIT", "AS", "AND", "OR", "NOT", "NULL", "select", "from", "where", "insert",
    "update", "delete", "create", "table", "join", "fi", "then", "done", "esac"
)

private val HASH_COMMENT_LANGUAGES = setOf(
    "py", "python", "sh", "bash", "zsh", "shell", "yaml", "yml", "toml", "rb", "ruby",
    "r", "perl", "dockerfile", "makefile", "ini", "conf"
)

private val DASH_COMMENT_LANGUAGES = setOf("sql", "lua", "haskell", "hs")

/**
 * Single-pass lightweight syntax highlighter using explicit Light / Dark [GeminiCodeColors].
 * O(N) time complexity with no catastrophic regex backtracking — safe for 60fps streaming.
 */
fun highlightCode(
    code: String,
    language: String,
    codeColors: GeminiCodeColors
): AnnotatedString {
    val lang = language.trim().lowercase()
    val supportsHashComment = lang in HASH_COMMENT_LANGUAGES
    val supportsDashComment = lang in DASH_COMMENT_LANGUAGES

    val keywordStyle = SpanStyle(color = codeColors.keyword)
    val stringStyle = SpanStyle(color = codeColors.string)
    val functionStyle = SpanStyle(color = codeColors.function)
    val numberStyle = SpanStyle(color = codeColors.number)
    val typeStyle = SpanStyle(color = codeColors.type)
    val commentStyle = SpanStyle(color = codeColors.comment, fontStyle = FontStyle.Italic)
    val plainStyle = SpanStyle(color = codeColors.plain)

    return buildAnnotatedString {
        val n = code.length
        var i = 0
        while (i < n) {
            val c = code[i]

            // 1. Line comments: // ...
            if (c == '/' && i + 1 < n && code[i + 1] == '/') {
                val start = i
                while (i < n && code[i] != '\n') i++
                withStyle(commentStyle) { append(code.substring(start, i)) }
                continue
            }

            // 2. Block comments: /* ... */
            if (c == '/' && i + 1 < n && code[i + 1] == '*') {
                val start = i
                i += 2
                while (i + 1 < n && !(code[i] == '*' && code[i + 1] == '/')) i++
                i = if (i + 1 < n) i + 2 else n
                withStyle(commentStyle) { append(code.substring(start, i)) }
                continue
            }

            // 3. HTML/XML comments: <!-- ... -->
            if (c == '<' && i + 3 < n && code.startsWith("<!--", i)) {
                val start = i
                val endIdx = code.indexOf("-->", i + 4)
                i = if (endIdx >= 0) endIdx + 3 else n
                withStyle(commentStyle) { append(code.substring(start, i)) }
                continue
            }

            // 4. Hash comments: # ...
            if (supportsHashComment && c == '#') {
                val start = i
                while (i < n && code[i] != '\n') i++
                withStyle(commentStyle) { append(code.substring(start, i)) }
                continue
            }

            // 5. SQL/Lua comments: -- ...
            if (supportsDashComment && c == '-' && i + 1 < n && code[i + 1] == '-') {
                val start = i
                while (i < n && code[i] != '\n') i++
                withStyle(commentStyle) { append(code.substring(start, i)) }
                continue
            }

            // 6. Triple-quoted strings: """...""" or '''...'''
            if ((c == '"' || c == '\'') && i + 2 < n && code[i + 1] == c && code[i + 2] == c) {
                val start = i
                val delim = code.substring(i, i + 3)
                val endIdx = code.indexOf(delim, i + 3)
                i = if (endIdx >= 0) endIdx + 3 else n
                withStyle(stringStyle) { append(code.substring(start, i)) }
                continue
            }

            // 7. Strings: "...", '...', `...`
            if (c == '"' || c == '\'' || c == '`') {
                val start = i
                val quote = c
                i++
                while (i < n && code[i] != quote && (quote == '`' || code[i] != '\n')) {
                    if (code[i] == '\\' && i + 1 < n) i += 2 else i++
                }
                if (i < n && code[i] == quote) i++
                withStyle(stringStyle) { append(code.substring(start, i)) }
                continue
            }

            // 8. Numbers (int, float, hex, binary)
            if (c.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit() && code[i - 1] != '_')) {
                val start = i
                if (c == '0' && i + 1 < n && (code[i + 1] == 'x' || code[i + 1] == 'X' || code[i + 1] == 'b' || code[i + 1] == 'B')) {
                    i += 2
                    while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                } else {
                    while (i < n && (code[i].isDigit() || code[i] == '_' || code[i] == '.')) i++
                    if (i < n && (code[i] == 'e' || code[i] == 'E')) {
                        i++
                        if (i < n && (code[i] == '+' || code[i] == '-')) i++
                        while (i < n && code[i].isDigit()) i++
                    }
                    if (i < n && (code[i] == 'f' || code[i] == 'F' || code[i] == 'L' || code[i] == 'u' || code[i] == 'U')) {
                        i++
                    }
                }
                withStyle(numberStyle) { append(code.substring(start, i)) }
                continue
            }

            // 9. Annotations (@Composable, @JvmStatic)
            if (c == '@' && i + 1 < n && (code[i + 1].isLetter() || code[i + 1] == '_')) {
                val start = i
                i++
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                withStyle(typeStyle) { append(code.substring(start, i)) }
                continue
            }

            // 10. Identifiers: keywords, types, functions, or plain
            if (c.isLetter() || c == '_') {
                val start = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                val word = code.substring(start, i)
                val nextNonSpace = skipSpaces(code, i)
                val style = when {
                    word in COMMON_KEYWORDS -> keywordStyle
                    nextNonSpace < n && code[nextNonSpace] == '(' -> functionStyle
                    word.length > 1 && word[0].isUpperCase() && word.any { it.isLowerCase() } -> typeStyle
                    else -> plainStyle
                }
                withStyle(style) { append(word) }
                continue
            }

            // 11. Plain punctuation / whitespace
            val start = i
            i++
            while (i < n) {
                val ch = code[i]
                if (ch.isLetterOrDigit() || ch == '_' || ch == '/' || ch == '"' || ch == '\'' ||
                    ch == '`' || ch == '@' || ch == '<' ||
                    (supportsHashComment && ch == '#') ||
                    (supportsDashComment && ch == '-')
                ) {
                    break
                }
                i++
            }
            withStyle(plainStyle) { append(code.substring(start, i)) }
        }
    }
}

private fun skipSpaces(text: String, start: Int): Int {
    var idx = start
    while (idx < text.length && (text[idx] == ' ' || text[idx] == '\t')) idx++
    return idx
}
