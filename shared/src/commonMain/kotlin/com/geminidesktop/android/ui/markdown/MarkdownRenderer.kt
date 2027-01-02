package com.geminidesktop.android.ui.markdown

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import com.geminidesktop.android.ui.theme.GeminiTheme
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.entities.EntityConverter
import org.intellij.markdown.parser.MarkdownParser
import kotlin.math.roundToInt

expect fun rewriteMathClipEntryIfNeeded(
    clipEntry: ClipEntry?,
    sentinelToLatex: Map<Char, String>
): ClipEntry?

private class MathSentinelRegistry(
    val sentinelToLatex: Map<Char, String>,
    private val blockSentinelsByRawLatex: Map<String, Char>,
    private val inlineSentinels: Map<String, Char>
) {
    fun blockSentinelFor(block: MdBlock.MathBlock): Char? = blockSentinelsByRawLatex[block.rawLatex]
    fun inlineSentinelFor(segmentId: String): Char? = inlineSentinels[segmentId]

    companion object {
        val Empty = MathSentinelRegistry(emptyMap(), emptyMap(), emptyMap())

        fun build(blocks: List<MdBlock>): MathSentinelRegistry {
            val sentinelToLatex = LinkedHashMap<Char, String>()
            val blockSentinels = LinkedHashMap<String, Char>()
            val inlineSentinels = LinkedHashMap<String, Char>()
            var nextIndex = 0

            fun registerBlock(block: MdBlock.MathBlock) {
                if (block.rawLatex in blockSentinels) return
                val sentinel = MathSelectionClipboardMapper.sentinelForIndex(nextIndex++)
                blockSentinels[block.rawLatex] = sentinel
                sentinelToLatex[sentinel] = MathSelectionClipboardMapper.formatBlockCopyText(block.rawLatex)
            }

            fun registerInline(segment: MathSegment) {
                if (segment.id in inlineSentinels) return
                val sentinel = MathSelectionClipboardMapper.sentinelForIndex(nextIndex++)
                inlineSentinels[segment.id] = sentinel
                sentinelToLatex[sentinel] = MathSelectionClipboardMapper.formatInlineCopyText(segment.rawLatex)
            }

            fun walkInlines(inlines: List<MdInline>) {
                for (inline in inlines) {
                    when (inline) {
                        is MdInline.InlineMath -> registerInline(inline.segment)
                        is MdInline.Bold -> walkInlines(inline.children)
                        is MdInline.Italic -> walkInlines(inline.children)
                        is MdInline.Strikethrough -> walkInlines(inline.children)
                        is MdInline.Link -> walkInlines(inline.children)
                        else -> Unit
                    }
                }
            }

            fun walkBlocks(list: List<MdBlock>) {
                for (b in list) {
                    when (b) {
                        is MdBlock.MathBlock -> registerBlock(b)
                        is MdBlock.Heading -> walkInlines(b.inlines)
                        is MdBlock.Paragraph -> walkInlines(b.inlines)
                        is MdBlock.BlockQuote -> walkBlocks(b.children)
                        is MdBlock.BulletList -> b.items.forEach { walkBlocks(it.children) }
                        is MdBlock.OrderedList -> b.items.forEach { walkBlocks(it.children) }
                        is MdBlock.Table -> {
                            b.headers.forEach { walkInlines(it.inlines) }
                            b.rows.forEach { row -> row.forEach { walkInlines(it.inlines) } }
                        }
                        is MdBlock.CodeBlock, MdBlock.HorizontalRule -> Unit
                    }
                }
            }

            walkBlocks(blocks)
            return if (sentinelToLatex.isEmpty()) {
                Empty
            } else {
                MathSentinelRegistry(sentinelToLatex, blockSentinels, inlineSentinels)
            }
        }
    }
}

private val LocalMathSentinelRegistry = staticCompositionLocalOf { MathSentinelRegistry.Empty }

/**
 * Cross-platform Compose Multiplatform Markdown + LaTeX renderer powered by:
 * - `org.jetbrains:markdown` GFM AST (`tables`, `strikethrough`, `task-list-items`, `autolinks`)
 * - Code-safe LaTeX math extraction (`$$...$$`, `\[...\]`, `\( ... \)`, `$...$`, standalone envs)
 * - Platform math rendering (JLaTeXMath on Android, optional SwiftMath bridge + clean fallback on iOS)
 * - [CodeBlockCard] (syntax highlight + HTML/SVG/Mermaid sandboxed preview) and `[来源N]` citations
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
    val blocks = remember(markdown) { parseMarkdownDocument(markdown) }
    val sentinelRegistry = remember(blocks) { MathSentinelRegistry.build(blocks) }

    val parentClipboard = LocalClipboard.current
    val proxyClipboard = remember(parentClipboard, sentinelRegistry) {
        if (sentinelRegistry.sentinelToLatex.isEmpty()) {
            parentClipboard
        } else {
            object : Clipboard {
                override val nativeClipboard: NativeClipboard
                    get() = parentClipboard.nativeClipboard

                override suspend fun getClipEntry(): ClipEntry? = parentClipboard.getClipEntry()

                override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                    val rewritten = rewriteMathClipEntryIfNeeded(clipEntry, sentinelRegistry.sentinelToLatex)
                    parentClipboard.setClipEntry(rewritten)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    val parentClipboardManager = LocalClipboardManager.current
    @Suppress("DEPRECATION")
    val proxyClipboardManager = remember(parentClipboardManager, sentinelRegistry) {
        if (sentinelRegistry.sentinelToLatex.isEmpty()) {
            parentClipboardManager
        } else {
            object : ClipboardManager {
                override fun getText(): AnnotatedString? = parentClipboardManager.getText()

                override fun setText(annotatedString: AnnotatedString) {
                    val raw = annotatedString.text
                    val expanded = MathSelectionClipboardMapper.expandSentinels(
                        raw,
                        sentinelRegistry.sentinelToLatex
                    )
                    if (expanded == raw) {
                        parentClipboardManager.setText(annotatedString)
                    } else {
                        parentClipboardManager.setText(AnnotatedString(expanded))
                    }
                }

                override fun getClip(): ClipEntry? = parentClipboardManager.getClip()

                override fun setClip(clipEntry: ClipEntry?) {
                    val rewritten = rewriteMathClipEntryIfNeeded(clipEntry, sentinelRegistry.sentinelToLatex)
                    parentClipboardManager.setClip(rewritten)
                }

                override val nativeClipboard: NativeClipboard
                    get() = parentClipboardManager.nativeClipboard
            }
        }
    }

    val handleLink: (String) -> Unit = remember(onLinkClick, uriHandler) {
        { url ->
            if (onLinkClick != null) {
                onLinkClick(url)
            } else {
                runCatching { uriHandler.openUri(url) }
            }
        }
    }

    @Suppress("DEPRECATION")
    CompositionLocalProvider(
        LocalMathSentinelRegistry provides sentinelRegistry,
        LocalClipboard provides proxyClipboard,
        LocalClipboardManager provides proxyClipboardManager
    ) {
        SelectionContainer(modifier = modifier.fillMaxWidth()) {
            MarkdownBlockColumn(
                blocks = blocks,
                colors = colors,
                isInsideListItem = false,
                onCitationClick = onCitationClick,
                onLinkClick = handleLink,
                onCodePreviewClick = onCodePreviewClick
            )
        }
    }
}

/**
 * Computes editorial "tight-inside, airy-outside" vertical spacing between consecutive Markdown
 * blocks (Claude / Gemini typography rhythm).
 */
internal fun computeBlockSpacingDp(previous: MdBlock, current: MdBlock): Dp = when {
    current is MdBlock.Heading -> when {
        previous is MdBlock.Heading -> 12.dp
        current.level == 1 -> 24.dp
        current.level in 2..3 -> 22.dp
        else -> 18.dp
    }
    previous is MdBlock.Heading -> if (current is MdBlock.MathBlock) 14.dp else 10.dp
    previous is MdBlock.MathBlock || current is MdBlock.MathBlock -> 14.dp
    previous is MdBlock.Paragraph && current is MdBlock.Paragraph -> 13.dp
    previous is MdBlock.Paragraph && (current is MdBlock.BulletList || current is MdBlock.OrderedList) -> 10.dp
    (previous is MdBlock.BulletList || previous is MdBlock.OrderedList) && current is MdBlock.Paragraph -> 14.dp
    else -> 12.dp
}

/**
 * Tightens list-item paragraph line height to `1.52x` of body font size so multi-line items read
 * as cohesive units while `10.dp` inter-item spacing clearly separates adjacent points.
 */
internal fun resolveListItemTextStyle(baseStyle: TextStyle): TextStyle {
    val fontSize = baseStyle.fontSize
    val tightLineHeight = if (fontSize.isSp) (fontSize.value * 1.52f).sp else baseStyle.lineHeight
    return baseStyle.copy(lineHeight = tightLineHeight)
}

@Composable
private fun MarkdownBlockColumn(
    blocks: List<MdBlock>,
    colors: GeminiColorTokens,
    isInsideListItem: Boolean,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    onCodePreviewClick: ((code: String, language: String) -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                val gap = computeBlockSpacingDp(blocks[index - 1], block)
                Spacer(modifier = Modifier.height(gap))
            }
            MdBlockView(
                block = block,
                colors = colors,
                isInsideListItem = isInsideListItem,
                onCitationClick = onCitationClick,
                onLinkClick = onLinkClick,
                onCodePreviewClick = onCodePreviewClick
            )
        }
    }
}

@Composable
private fun MdBlockView(
    block: MdBlock,
    colors: GeminiColorTokens,
    isInsideListItem: Boolean = false,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    onCodePreviewClick: ((code: String, language: String) -> Unit)?
) {
    when (block) {
        is MdBlock.Heading -> HeadingBlockView(
            block = block,
            colors = colors,
            onCitationClick = onCitationClick,
            onLinkClick = onLinkClick
        )

        is MdBlock.Paragraph -> {
            val baseStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary)
            val paragraphStyle = if (isInsideListItem) {
                resolveListItemTextStyle(baseStyle)
            } else {
                baseStyle
            }
            RichInlineText(
                inlines = block.inlines,
                style = paragraphStyle,
                colors = colors,
                onCitationClick = onCitationClick,
                onLinkClick = onLinkClick
            )
        }

        is MdBlock.MathBlock -> {
            val sentinelRegistry = LocalMathSentinelRegistry.current
            LatexBlockCard(
                rawLatex = block.rawLatex,
                normalizedLatex = block.normalizedLatex,
                isIncomplete = block.isIncomplete,
                copySentinel = sentinelRegistry.blockSentinelFor(block)
            )
        }

        is MdBlock.CodeBlock -> CodeBlockCard(
            code = block.code,
            language = block.language,
            onPreviewClick = onCodePreviewClick
        )

        is MdBlock.BlockQuote -> QuoteBlockView(
            children = block.children,
            colors = colors,
            onCitationClick = onCitationClick,
            onLinkClick = onLinkClick,
            onCodePreviewClick = onCodePreviewClick
        )

        is MdBlock.BulletList -> BulletListView(
            items = block.items,
            colors = colors,
            onCitationClick = onCitationClick,
            onLinkClick = onLinkClick,
            onCodePreviewClick = onCodePreviewClick
        )

        is MdBlock.OrderedList -> OrderedListView(
            startNumber = block.startNumber,
            items = block.items,
            colors = colors,
            onCitationClick = onCitationClick,
            onLinkClick = onLinkClick,
            onCodePreviewClick = onCodePreviewClick
        )

        is MdBlock.Table -> TableBlockView(
            table = block,
            colors = colors,
            onCitationClick = onCitationClick,
            onLinkClick = onLinkClick
        )

        MdBlock.HorizontalRule -> HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = colors.borderSubtle
        )
    }
}

@Composable
private fun HeadingBlockView(
    block: MdBlock.Heading,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
) {
    val baseBody = MaterialTheme.typography.bodyLarge
    val bodyFontFamily = GeminiTheme.bodyFontFamily
    val style = when (block.level) {
        1 -> baseBody.copy(
            fontFamily = bodyFontFamily,
            fontSize = 21.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.Bold
        )
        2 -> baseBody.copy(
            fontFamily = bodyFontFamily,
            fontSize = 18.5.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold
        )
        3 -> baseBody.copy(
            fontFamily = bodyFontFamily,
            fontSize = 17.sp,
            lineHeight = 24.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        4 -> baseBody.copy(
            fontFamily = bodyFontFamily,
            fontSize = 16.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.SemiBold
        )
        else -> baseBody.copy(
            fontFamily = bodyFontFamily,
            fontSize = 15.5.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
    }.copy(color = colors.textPrimary)

    RichInlineText(
        inlines = block.inlines,
        style = style,
        colors = colors,
        onCitationClick = onCitationClick,
        onLinkClick = onLinkClick
    )
}

@Composable
private fun QuoteBlockView(
    children: List<MdBlock>,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    onCodePreviewClick: ((code: String, language: String) -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(colors.borderDefault)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 2.dp)
        ) {
            children.forEachIndexed { index, child ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(computeBlockSpacingDp(children[index - 1], child)))
                }
                if (child is MdBlock.Paragraph) {
                    RichInlineText(
                        inlines = child.inlines,
                        style = MaterialTheme.typography.bodyLarge.copy(color = colors.textSecondary),
                        colors = colors,
                        onCitationClick = onCitationClick,
                        onLinkClick = onLinkClick
                    )
                } else {
                    MdBlockView(
                        block = child,
                        colors = colors,
                        isInsideListItem = false,
                        onCitationClick = onCitationClick,
                        onLinkClick = onLinkClick,
                        onCodePreviewClick = onCodePreviewClick
                    )
                }
            }
        }
    }
}

private fun Modifier.firstLineCenterBaseline(midlineAboveBaselinePx: Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val baselineOffset = (placeable.height / 2f + midlineAboveBaselinePx).roundToInt()
        layout(
            width = placeable.width,
            height = placeable.height,
            alignmentLines = mapOf(FirstBaseline to baselineOffset)
        ) {
            placeable.placeRelative(0, 0)
        }
    }

@Composable
private fun BulletListView(
    items: List<MdListItem>,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    onCodePreviewClick: ((code: String, language: String) -> Unit)?
) {
    val listBodyStyle = resolveListItemTextStyle(
        MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary)
    )
    val midlineAboveBaselinePx = rememberPlatformTextMidlineAboveBaselinePx(listBodyStyle)
    val bulletColor = colors.textPrimary.copy(alpha = 0.85f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEach { item ->
            val alignToFirstBaseline = item.children.firstOrNull().let {
                it is MdBlock.Paragraph || it is MdBlock.Heading
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                if (item.checked != null) {
                    Icon(
                        imageVector = if (item.checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = if (item.checked) "已完成" else "未完成",
                        tint = if (item.checked) colors.accentPrimary else colors.textTertiary,
                        modifier = Modifier
                            .padding(start = 2.dp, end = 8.dp)
                            .then(
                                if (alignToFirstBaseline) {
                                    Modifier
                                        .firstLineCenterBaseline(midlineAboveBaselinePx)
                                        .alignBy(FirstBaseline)
                                } else {
                                    Modifier.padding(top = 3.dp)
                                }
                            )
                            .size(18.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .then(
                                if (alignToFirstBaseline) {
                                    Modifier
                                        .firstLineCenterBaseline(midlineAboveBaselinePx)
                                        .alignBy(FirstBaseline)
                                } else {
                                    Modifier.padding(top = 9.dp)
                                }
                            )
                            .size(4.8.dp)
                            .clip(CircleShape)
                            .background(bulletColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                MarkdownBlockColumn(
                    blocks = item.children,
                    colors = colors,
                    isInsideListItem = true,
                    onCitationClick = onCitationClick,
                    onLinkClick = onLinkClick,
                    onCodePreviewClick = onCodePreviewClick,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (alignToFirstBaseline) Modifier.alignBy(FirstBaseline) else Modifier)
                )
            }
        }
    }
}

@Composable
private fun OrderedListView(
    startNumber: Int,
    items: List<MdListItem>,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    onCodePreviewClick: ((code: String, language: String) -> Unit)?
) {
    val markerStyle = resolveListItemTextStyle(
        MaterialTheme.typography.bodyLarge.copy(
            color = colors.textSecondary,
            fontWeight = FontWeight.Medium
        )
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEachIndexed { idx, item ->
            val number = startNumber + idx
            val alignToFirstBaseline = item.children.firstOrNull().let {
                it is MdBlock.Paragraph || it is MdBlock.Heading
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "$number.",
                    style = markerStyle,
                    modifier = Modifier
                        .padding(start = 2.dp, end = 6.dp)
                        .widthIn(min = 20.dp)
                        .then(if (alignToFirstBaseline) Modifier.alignBy(FirstBaseline) else Modifier)
                )
                MarkdownBlockColumn(
                    blocks = item.children,
                    colors = colors,
                    isInsideListItem = true,
                    onCitationClick = onCitationClick,
                    onLinkClick = onLinkClick,
                    onCodePreviewClick = onCodePreviewClick,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (alignToFirstBaseline) Modifier.alignBy(FirstBaseline) else Modifier)
                )
            }
        }
    }
}

@Composable
private fun TableBlockView(
    table: MdBlock.Table,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit
) {
    MarkdownTableCard(
        table = table,
        colors = colors
    ) { cell, style, _ ->
        RichInlineText(
            inlines = cell.inlines,
            style = style,
            colors = colors,
            onCitationClick = onCitationClick,
            onLinkClick = onLinkClick,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// =============================================================================
// Rich Inline Renderer (AnnotatedString + InlineTextContent for LaTeX)
// =============================================================================

private val INLINE_CODE_FONT_SIZE = 13.5.sp
private val INLINE_CODE_CORNER_RADIUS = 4.dp
internal const val INLINE_CODE_DEFAULT_CAP_HEIGHT_RATIO = 0.72f
internal const val INLINE_CODE_DEFAULT_DESCENT_RATIO = 0.28f
private const val INLINE_CODE_TOP_PAD_RATIO = 0.18f
private const val INLINE_CODE_BOTTOM_PAD_RATIO = 0.08f

internal data class InlineCodeSpanRange(
    val start: Int,
    val endExclusive: Int
)

data class InlineCodeVerticalMetrics(
    val topAboveBaselinePx: Float,
    val bottomBelowBaselinePx: Float
)

private data class BuiltRichInline(
    val annotated: AnnotatedString,
    val inlineContent: Map<String, InlineTextContent>,
    val inlineCodeRanges: List<InlineCodeSpanRange>
)

internal fun computeInlineCodeVerticalMetrics(
    fontSizePx: Float,
    capHeightPx: Float = fontSizePx * INLINE_CODE_DEFAULT_CAP_HEIGHT_RATIO,
    descentPx: Float = fontSizePx * INLINE_CODE_DEFAULT_DESCENT_RATIO
): InlineCodeVerticalMetrics {
    if (fontSizePx <= 0f) return InlineCodeVerticalMetrics(0f, 0f)
    val clampedCap = capHeightPx.coerceIn(fontSizePx * 0.65f, fontSizePx * 0.85f)
    val clampedDescent = descentPx.coerceIn(fontSizePx * 0.20f, fontSizePx * 0.35f)
    return InlineCodeVerticalMetrics(
        topAboveBaselinePx = clampedCap + fontSizePx * INLINE_CODE_TOP_PAD_RATIO,
        bottomBelowBaselinePx = clampedDescent + fontSizePx * INLINE_CODE_BOTTOM_PAD_RATIO
    )
}

internal fun computeInlineCodeBackgroundVerticalBounds(
    lineTop: Float,
    lineBottom: Float,
    baseline: Float,
    metrics: InlineCodeVerticalMetrics
): Pair<Float, Float> {
    val safeBaseline = baseline.coerceIn(lineTop, lineBottom)
    val top = (safeBaseline - metrics.topAboveBaselinePx).coerceIn(lineTop, safeBaseline)
    val bottom = (safeBaseline + metrics.bottomBelowBaselinePx).coerceIn(safeBaseline, lineBottom)
    return top to bottom
}

@Composable
private fun RichInlineText(
    inlines: List<MdInline>,
    style: TextStyle,
    colors: GeminiColorTokens,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val platformContext = rememberPlatformLatexRenderContext()
    val density = LocalDensity.current
    val sentinelRegistry = LocalMathSentinelRegistry.current
    val bodyFontFamily = GeminiTheme.bodyFontFamily
    val codeFontFamily = GeminiTheme.codeFontFamily
    val fontSizeSp = if (style.fontSize.isSp) style.fontSize else 16.sp
    val fontSizePx = with(density) { fontSizeSp.toPx() }
    val inlineCodeFontSizeSp = if (fontSizeSp.value < 15.0f) {
        (fontSizeSp.value - 1.0f).coerceAtLeast(11.5f).sp
    } else {
        INLINE_CODE_FONT_SIZE
    }
    val inlineCodeFontSizePx = with(density) { inlineCodeFontSizeSp.toPx() }
    val inlineCodeCornerRadiusPx = with(density) { INLINE_CODE_CORNER_RADIUS.toPx() }
    val inlineCodeMetrics = rememberPlatformInlineCodeVerticalMetrics(codeFontFamily, inlineCodeFontSizePx)
    val textMidlineAboveBaselinePx = rememberPlatformTextMidlineAboveBaselinePx(style)
    val colorArgb = (if (style.color != Color.Unspecified) style.color else colors.textPrimary).toArgb()

    val builtRich = remember(
        platformContext,
        inlines,
        colors,
        bodyFontFamily,
        codeFontFamily,
        onCitationClick,
        onLinkClick,
        fontSizePx,
        inlineCodeFontSizeSp,
        textMidlineAboveBaselinePx,
        colorArgb,
        density.density,
        density.fontScale,
        sentinelRegistry
    ) {
        val inlineMap = LinkedHashMap<String, InlineTextContent>()
        val codeRanges = ArrayList<InlineCodeSpanRange>()
        val built = buildAnnotatedString {
            appendInlines(
                inlines = inlines,
                colors = colors,
                codeFontFamily = codeFontFamily,
                inlineCodeFontSize = inlineCodeFontSizeSp,
                onCitationClick = onCitationClick,
                onLinkClick = onLinkClick,
                inlineCodeRanges = codeRanges,
                renderInlineMath = { seg ->
                    val content = buildInlineLatexContent(
                        platformContext = platformContext,
                        segment = seg,
                        fontSizePx = fontSizePx,
                        colorArgb = colorArgb,
                        densityScale = density.density,
                        fontScale = density.fontScale,
                        textMidlineAboveBaselinePx = textMidlineAboveBaselinePx
                    )
                    if (content != null) {
                        inlineMap[seg.id] = content
                        val alternate = sentinelRegistry.inlineSentinelFor(seg.id)?.toString()
                            ?: MathSelectionClipboardMapper.formatInlineCopyText(seg.rawLatex)
                        appendInlineContent(id = seg.id, alternateText = alternate)
                    } else {
                        withStyle(
                            SpanStyle(
                                fontFamily = bodyFontFamily,
                                fontStyle = FontStyle.Italic,
                                color = colors.textPrimary
                            )
                        ) {
                            append(formatLatexToUnicode(seg.rawLatex))
                        }
                    }
                }
            )
        }
        BuiltRichInline(
            annotated = built,
            inlineContent = inlineMap,
            inlineCodeRanges = codeRanges
        )
    }

    val effectiveStyle = remember(style, builtRich.inlineContent.isNotEmpty()) {
        if (builtRich.inlineContent.isNotEmpty()) {
            resolveInlineMathTextStyle(style)
        } else {
            style
        }
    }

    val hasInlineCode = builtRich.inlineCodeRanges.isNotEmpty()
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val textModifier = if (hasInlineCode) {
        modifier.drawBehind {
            val layout = textLayoutResult ?: return@drawBehind
            val layoutText = layout.layoutInput.text
            if (layoutText != builtRich.annotated || layoutText.isEmpty()) return@drawBehind
            val corner = CornerRadius(inlineCodeCornerRadiusPx, inlineCodeCornerRadiusPx)
            for (range in builtRich.inlineCodeRanges) {
                if (range.start < 0 || range.start >= range.endExclusive || range.endExclusive > layoutText.length) {
                    continue
                }
                val startLine = layout.getLineForOffset(range.start)
                val endLine = layout.getLineForOffset(range.endExclusive - 1)
                for (line in startLine..endLine) {
                    val lineStart = layout.getLineStart(line)
                    val lineEnd = layout.getLineEnd(line, visibleEnd = true)
                    val segStart = maxOf(range.start, lineStart)
                    val segEnd = minOf(range.endExclusive, lineEnd)
                    if (segEnd <= segStart) continue

                    var minLeft = Float.POSITIVE_INFINITY
                    var maxRight = Float.NEGATIVE_INFINITY
                    for (offset in segStart until segEnd) {
                        val box = layout.getBoundingBox(offset)
                        if (box.right > box.left) {
                            if (box.left < minLeft) minLeft = box.left
                            if (box.right > maxRight) maxRight = box.right
                        }
                    }
                    if (minLeft >= maxRight) continue

                    val (rectTop, rectBottom) = computeInlineCodeBackgroundVerticalBounds(
                        lineTop = layout.getLineTop(line),
                        lineBottom = layout.getLineBottom(line),
                        baseline = layout.getLineBaseline(line),
                        metrics = inlineCodeMetrics
                    )
                    if (rectBottom > rectTop) {
                        drawRoundRect(
                            color = colors.bgInlineCode,
                            topLeft = Offset(minLeft, rectTop),
                            size = Size(maxRight - minLeft, rectBottom - rectTop),
                            cornerRadius = corner
                        )
                    }
                }
            }
        }
    } else {
        modifier
    }

    Text(
        text = builtRich.annotated,
        inlineContent = builtRich.inlineContent,
        style = effectiveStyle,
        onTextLayout = if (hasInlineCode) {
            { textLayoutResult = it }
        } else {
            {}
        },
        modifier = textModifier
    )
}

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<MdInline>,
    colors: GeminiColorTokens,
    codeFontFamily: FontFamily,
    inlineCodeFontSize: TextUnit = INLINE_CODE_FONT_SIZE,
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    inlineCodeRanges: MutableList<InlineCodeSpanRange>,
    renderInlineMath: AnnotatedString.Builder.(MathSegment) -> Unit
) {
    val inlineCodeStyle = SpanStyle(
        fontFamily = codeFontFamily,
        color = colors.textPrimary,
        fontSize = inlineCodeFontSize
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

    for (node in inlines) {
        when (node) {
            is MdInline.Text -> append(node.value)
            is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendInlines(node.children, colors, codeFontFamily, inlineCodeFontSize, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
            }
            is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlines(node.children, colors, codeFontFamily, inlineCodeFontSize, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
            }
            is MdInline.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlines(node.children, colors, codeFontFamily, inlineCodeFontSize, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
            }
            is MdInline.Code -> {
                val start = length
                withStyle(inlineCodeStyle) {
                    append("\u00A0")
                    append(node.literal)
                    append("\u00A0")
                }
                val end = length
                if (end > start) {
                    inlineCodeRanges.add(InlineCodeSpanRange(start, end))
                }
            }
            is MdInline.Link -> {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "link",
                        styles = TextLinkStyles(style = linkStyle),
                        linkInteractionListener = { onLinkClick(node.url) }
                    )
                ) {
                    appendInlines(node.children, colors, codeFontFamily, inlineCodeFontSize, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
                }
            }
            is MdInline.Citation -> {
                val label = "\u00A0[来源${node.number}]\u00A0"
                if (onCitationClick != null) {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "citation_${node.number}",
                            styles = TextLinkStyles(style = citationStyle),
                            linkInteractionListener = { onCitationClick(node.number) }
                        )
                    ) {
                        append(label)
                    }
                } else {
                    withStyle(citationStyle) {
                        append(label)
                    }
                }
            }
            is MdInline.InlineMath -> renderInlineMath(node.segment)
            MdInline.LineBreak -> append('\n')
        }
    }
}

// =============================================================================
// Immutable AST Models & org.jetbrains:markdown GFM Parser (KMP commonMain)
// =============================================================================

internal sealed interface MdBlock {
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class MathBlock(
        val rawLatex: String,
        val normalizedLatex: String,
        val isIncomplete: Boolean = false
    ) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class BlockQuote(val children: List<MdBlock>) : MdBlock
    data class BulletList(val items: List<MdListItem>) : MdBlock
    data class OrderedList(val startNumber: Int, val items: List<MdListItem>) : MdBlock
    data class Table(
        val headers: List<MdTableCell>,
        val rows: List<List<MdTableCell>>
    ) : MdBlock
    data object HorizontalRule : MdBlock
}

internal data class MdListItem(
    val checked: Boolean?,
    val children: List<MdBlock>
)

internal enum class MdTableAlignment { LEFT, CENTER, RIGHT }

internal data class MdTableCell(
    val inlines: List<MdInline>,
    val alignment: MdTableAlignment
)

internal sealed interface MdInline {
    data class Text(val value: String) : MdInline
    data class Bold(val children: List<MdInline>) : MdInline
    data class Italic(val children: List<MdInline>) : MdInline
    data class Strikethrough(val children: List<MdInline>) : MdInline
    data class Code(val literal: String) : MdInline
    data class Link(val url: String, val children: List<MdInline>) : MdInline
    data class Citation(val number: Int) : MdInline
    data class InlineMath(val segment: MathSegment) : MdInline
    data object LineBreak : MdInline
}

private val GFM_FLAVOUR = GFMFlavourDescriptor()
private val JETBRAINS_MARKDOWN_PARSER = MarkdownParser(GFM_FLAVOUR)

private val CITATION_IN_TEXT_REGEX = Regex("""\[来源(\d+)]""")
private val TOKEN_OR_CITATION_REGEX = Regex("""MATH(?:BLOCK|INLINE)TOKEN\d+END|\[来源(\d+)]""")
private val LIST_NUMBER_DIGITS_REGEX = Regex("""\d+""")
private val MULTI_SPACE_REGEX = Regex("""\s+""")

internal fun parseMarkdownDocument(markdown: String): List<MdBlock> {
    if (markdown.isBlank()) return emptyList()
    val preprocessed = MarkdownMathPreprocessor.preprocess(markdown)
    val src = preprocessed.markdown
    val root = JETBRAINS_MARKDOWN_PARSER.buildMarkdownTreeFromString(src)
    val linkDefs = collectLinkDefinitions(root, src)
    return convertBlockChildren(root.children, src, preprocessed.segments, linkDefs)
}

private fun normalizeRefLabel(raw: String): String =
    raw.trim().removePrefix("[").removeSuffix("]").trim().replace(MULTI_SPACE_REGEX, " ").lowercase()

private fun collectLinkDefinitions(root: ASTNode, src: String): Map<String, String> {
    val defs = HashMap<String, String>()
    fun walk(node: ASTNode) {
        if (node.type == MarkdownElementTypes.LINK_DEFINITION) {
            val labelNode = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_LABEL }
            val destNode = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
            if (labelNode != null && destNode != null) {
                val label = normalizeRefLabel(labelNode.getTextInNode(src).toString())
                val url = cleanLinkDestination(destNode.getTextInNode(src).toString())
                if (label.isNotEmpty() && label !in defs) {
                    defs[label] = url
                }
            }
            return
        }
        for (child in node.children) {
            walk(child)
        }
    }
    walk(root)
    return defs
}

private fun cleanLinkDestination(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.startsWith("<") && trimmed.endsWith(">") && trimmed.length >= 2) {
        trimmed.substring(1, trimmed.length - 1)
    } else {
        trimmed
    }
}

private fun convertBlockChildren(
    nodes: List<ASTNode>,
    src: String,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): List<MdBlock> {
    val result = mutableListOf<MdBlock>()
    for (child in nodes) {
        when (child.type) {
            MarkdownElementTypes.ATX_1 -> result.add(convertHeading(1, child, src, segments, linkDefs))
            MarkdownElementTypes.ATX_2 -> result.add(convertHeading(2, child, src, segments, linkDefs))
            MarkdownElementTypes.ATX_3 -> result.add(convertHeading(3, child, src, segments, linkDefs))
            MarkdownElementTypes.ATX_4 -> result.add(convertHeading(4, child, src, segments, linkDefs))
            MarkdownElementTypes.ATX_5 -> result.add(convertHeading(5, child, src, segments, linkDefs))
            MarkdownElementTypes.ATX_6 -> result.add(convertHeading(6, child, src, segments, linkDefs))
            MarkdownElementTypes.SETEXT_1 -> result.add(convertHeading(1, child, src, segments, linkDefs))
            MarkdownElementTypes.SETEXT_2 -> result.add(convertHeading(2, child, src, segments, linkDefs))

            MarkdownElementTypes.PARAGRAPH -> {
                result.addAll(convertParagraph(child, src, segments, linkDefs))
            }

            MarkdownElementTypes.CODE_FENCE -> {
                result.add(convertCodeFence(child, src))
            }

            MarkdownElementTypes.CODE_BLOCK -> {
                result.add(convertIndentedCodeBlock(child, src))
            }

            MarkdownElementTypes.BLOCK_QUOTE -> {
                result.add(
                    MdBlock.BlockQuote(
                        convertBlockChildren(child.children, src, segments, linkDefs)
                    )
                )
            }

            MarkdownElementTypes.UNORDERED_LIST -> {
                result.add(
                    MdBlock.BulletList(
                        convertListItems(child, src, segments, linkDefs)
                    )
                )
            }

            MarkdownElementTypes.ORDERED_LIST -> {
                result.add(
                    MdBlock.OrderedList(
                        startNumber = extractOrderedListStartNumber(child, src),
                        items = convertListItems(child, src, segments, linkDefs)
                    )
                )
            }

            GFMElementTypes.TABLE -> {
                convertTable(child, src, segments, linkDefs)?.let { result.add(it) }
            }

            MarkdownTokenTypes.HORIZONTAL_RULE -> {
                result.add(MdBlock.HorizontalRule)
            }

            MarkdownElementTypes.HTML_BLOCK -> {
                val text = child.getTextInNode(src).toString().trim()
                if (text.isNotEmpty()) {
                    result.add(MdBlock.CodeBlock(language = "html", code = text))
                }
            }
        }
    }
    return result
}

private fun convertHeading(
    level: Int,
    node: ASTNode,
    src: String,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): MdBlock.Heading {
    val contentNode = node.children.firstOrNull {
        it.type == MarkdownTokenTypes.ATX_CONTENT || it.type == MarkdownTokenTypes.SETEXT_CONTENT
    }
    val rawInlines = if (contentNode != null) {
        convertInlineNodes(contentNode.children, src, segments, linkDefs)
    } else {
        emptyList()
    }
    return MdBlock.Heading(level = level, inlines = trimEdgeLineBreaks(rawInlines))
}

private fun convertCodeFence(node: ASTNode, src: String): MdBlock.CodeBlock {
    var language = ""
    val sb = StringBuilder()
    var seenOpeningEol = false

    for (child in node.children) {
        when (child.type) {
            MarkdownTokenTypes.CODE_FENCE_START,
            MarkdownTokenTypes.CODE_FENCE_END,
            MarkdownTokenTypes.BLOCK_QUOTE -> Unit

            MarkdownTokenTypes.FENCE_LANG -> {
                language = child.getTextInNode(src).toString().trim()
            }

            MarkdownTokenTypes.EOL -> {
                if (!seenOpeningEol) {
                    seenOpeningEol = true
                } else {
                    sb.append('\n')
                }
            }

            MarkdownTokenTypes.CODE_FENCE_CONTENT -> {
                sb.append(child.getTextInNode(src))
            }

            else -> {
                if (seenOpeningEol) {
                    sb.append(child.getTextInNode(src))
                }
            }
        }
    }

    return MdBlock.CodeBlock(
        language = language,
        code = sb.toString().removeSuffix("\n")
    )
}

private fun convertIndentedCodeBlock(node: ASTNode, src: String): MdBlock.CodeBlock {
    val lines = mutableListOf<String>()
    for (child in node.children) {
        if (child.type == MarkdownTokenTypes.CODE_LINE) {
            val rawLine = child.getTextInNode(src).toString()
            val stripped = when {
                rawLine.startsWith("    ") -> rawLine.substring(4)
                rawLine.startsWith("\t") -> rawLine.substring(1)
                else -> rawLine
            }
            lines.add(stripped)
        }
    }
    return MdBlock.CodeBlock(
        language = "",
        code = lines.joinToString("\n").removeSuffix("\n")
    )
}

private fun extractOrderedListStartNumber(listNode: ASTNode, src: String): Int {
    val firstItem = listNode.children.firstOrNull { it.type == MarkdownElementTypes.LIST_ITEM }
        ?: return 1
    val numberToken = firstItem.children.firstOrNull { it.type == MarkdownTokenTypes.LIST_NUMBER }
        ?: return 1
    val raw = numberToken.getTextInNode(src).toString()
    return LIST_NUMBER_DIGITS_REGEX.find(raw)?.value?.toIntOrNull() ?: 1
}

private fun convertListItems(
    listNode: ASTNode,
    src: String,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): List<MdListItem> {
    val items = mutableListOf<MdListItem>()
    for (child in listNode.children) {
        if (child.type != MarkdownElementTypes.LIST_ITEM) continue
        var checked: Boolean? = null
        val contentNodes = mutableListOf<ASTNode>()
        for (itemChild in child.children) {
            when (itemChild.type) {
                MarkdownTokenTypes.LIST_BULLET,
                MarkdownTokenTypes.LIST_NUMBER,
                MarkdownTokenTypes.WHITE_SPACE,
                MarkdownTokenTypes.EOL -> Unit

                GFMTokenTypes.CHECK_BOX -> {
                    val text = itemChild.getTextInNode(src).toString().trim().lowercase()
                    checked = text.contains('x')
                }

                else -> contentNodes.add(itemChild)
            }
        }
        val blocks = convertBlockChildren(contentNodes, src, segments, linkDefs)
        items.add(MdListItem(checked = checked, children = blocks))
    }
    return items
}

private fun convertParagraph(
    paragraph: ASTNode,
    src: String,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): List<MdBlock> {
    // Fast path: paragraph containing a single block math token
    val trimmedText = paragraph.getTextInNode(src).toString().trim()
    val directSeg = segments[trimmedText]
    if (directSeg != null && directSeg.isBlock) {
        return listOf(
            MdBlock.MathBlock(
                rawLatex = directSeg.rawLatex,
                normalizedLatex = directSeg.normalizedLatex,
                isIncomplete = directSeg.isIncomplete
            )
        )
    }

    // General path: split around any block math tokens embedded in a paragraph
    val inlines = convertInlineNodes(paragraph.children, src, segments, linkDefs)
    val blocks = mutableListOf<MdBlock>()
    val currentInlines = mutableListOf<MdInline>()

    fun flushParagraph() {
        val cleaned = trimEdgeLineBreaks(currentInlines)
        if (cleaned.isNotEmpty() && !cleaned.all { it is MdInline.Text && it.value.isBlank() }) {
            blocks.add(MdBlock.Paragraph(cleaned))
        }
        currentInlines.clear()
    }

    for (inline in inlines) {
        if (inline is MdInline.InlineMath && inline.segment.isBlock) {
            flushParagraph()
            blocks.add(
                MdBlock.MathBlock(
                    rawLatex = inline.segment.rawLatex,
                    normalizedLatex = inline.segment.normalizedLatex,
                    isIncomplete = inline.segment.isIncomplete
                )
            )
        } else {
            currentInlines.add(inline)
        }
    }
    flushParagraph()
    return blocks
}

private fun trimEdgeLineBreaks(inlines: List<MdInline>): List<MdInline> {
    var start = 0
    var end = inlines.size
    while (start < end && (inlines[start] is MdInline.LineBreak || (inlines[start] is MdInline.Text && (inlines[start] as MdInline.Text).value.isBlank()))) {
        start++
    }
    while (end > start && (inlines[end - 1] is MdInline.LineBreak || (inlines[end - 1] is MdInline.Text && (inlines[end - 1] as MdInline.Text).value.isBlank()))) {
        end--
    }
    if (start >= end) return emptyList()
    val slice = inlines.subList(start, end).toMutableList()
    val first = slice.first()
    if (first is MdInline.Text) {
        val trimmed = first.value.trimStart(' ', '\t')
        if (trimmed.isEmpty()) slice.removeAt(0) else slice[0] = MdInline.Text(trimmed)
    }
    if (slice.isEmpty()) return emptyList()
    val last = slice.last()
    if (last is MdInline.Text) {
        val trimmed = last.value.trimEnd(' ', '\t')
        if (trimmed.isEmpty()) slice.removeAt(slice.lastIndex) else slice[slice.lastIndex] = MdInline.Text(trimmed)
    }
    return slice
}

private fun parseTableAlignments(separatorLine: String): List<MdTableAlignment> {
    val trimmed = separatorLine.trim().removePrefix("|").removeSuffix("|")
    if (trimmed.isBlank()) return emptyList()
    return trimmed.split('|').map { rawCol ->
        val col = rawCol.trim()
        val startsColon = col.startsWith(":")
        val endsColon = col.endsWith(":")
        when {
            startsColon && endsColon -> MdTableAlignment.CENTER
            endsColon -> MdTableAlignment.RIGHT
            else -> MdTableAlignment.LEFT
        }
    }
}

private fun convertTable(
    tableNode: ASTNode,
    src: String,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): MdBlock.Table? {
    val separatorNode = tableNode.children.firstOrNull { it.type == GFMTokenTypes.TABLE_SEPARATOR }
    val alignments = separatorNode?.let { parseTableAlignments(it.getTextInNode(src).toString()) }.orEmpty()

    val headers = mutableListOf<MdTableCell>()
    val rows = mutableListOf<List<MdTableCell>>()

    for (child in tableNode.children) {
        when (child.type) {
            GFMElementTypes.HEADER -> {
                headers.addAll(convertTableRowCells(child, src, alignments, segments, linkDefs))
            }
            GFMElementTypes.ROW -> {
                rows.add(convertTableRowCells(child, src, alignments, segments, linkDefs))
            }
        }
    }

    if (headers.isEmpty() && rows.isEmpty()) return null
    return MdBlock.Table(headers = headers, rows = rows)
}

private fun convertTableRowCells(
    rowNode: ASTNode,
    src: String,
    alignments: List<MdTableAlignment>,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): List<MdTableCell> {
    val cells = mutableListOf<MdTableCell>()
    var colIdx = 0
    for (child in rowNode.children) {
        if (child.type == GFMTokenTypes.CELL) {
            val align = alignments.getOrElse(colIdx) { MdTableAlignment.LEFT }
            val cellInlines = trimEdgeLineBreaks(
                convertInlineNodes(child.children, src, segments, linkDefs)
            )
            cells.add(MdTableCell(inlines = cellInlines, alignment = align))
            colIdx++
        }
    }
    return cells
}

private fun convertInlineNodes(
    nodes: List<ASTNode>,
    src: String,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): List<MdInline> {
    val out = mutableListOf<MdInline>()
    val textBuffer = StringBuilder()

    fun flushText() {
        if (textBuffer.isNotEmpty()) {
            val unescaped = EntityConverter.replaceEntities(
                textBuffer.toString(),
                processEntities = true,
                processEscapes = true
            )
            out.addAll(splitTextForTokensAndCitations(unescaped, segments))
            textBuffer.clear()
        }
    }

    var idx = 0
    while (idx < nodes.size) {
        val child = nodes[idx]
        when (child.type) {
            MarkdownElementTypes.STRONG -> {
                flushText()
                val inner = stripOuterTokens(child.children, MarkdownTokenTypes.EMPH, maxPerSide = 2)
                out.add(MdInline.Bold(convertInlineNodes(inner, src, segments, linkDefs)))
            }

            MarkdownElementTypes.EMPH -> {
                flushText()
                val inner = stripOuterTokens(child.children, MarkdownTokenTypes.EMPH, maxPerSide = 1)
                out.add(MdInline.Italic(convertInlineNodes(inner, src, segments, linkDefs)))
            }

            GFMElementTypes.STRIKETHROUGH -> {
                flushText()
                val inner = stripOuterTokens(child.children, GFMTokenTypes.TILDE, maxPerSide = 2)
                out.add(MdInline.Strikethrough(convertInlineNodes(inner, src, segments, linkDefs)))
            }

            MarkdownElementTypes.CODE_SPAN -> {
                flushText()
                out.add(MdInline.Code(extractCodeSpanLiteral(child, src)))
            }

            MarkdownElementTypes.INLINE_LINK -> {
                flushText()
                val linkTextNode = child.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
                val destNode = child.children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
                val url = destNode?.let { cleanLinkDestination(it.getTextInNode(src).toString()) }.orEmpty()
                val linkInlines = if (linkTextNode != null) {
                    convertLinkTextInlines(linkTextNode, src, segments, linkDefs)
                } else {
                    emptyList()
                }
                out.add(MdInline.Link(url = url, children = linkInlines))
            }

            MarkdownElementTypes.FULL_REFERENCE_LINK,
            MarkdownElementTypes.SHORT_REFERENCE_LINK -> {
                val labelNode = child.children.firstOrNull { it.type == MarkdownElementTypes.LINK_LABEL }
                val textNode = child.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
                    ?: labelNode
                val resolvedUrl = labelNode?.let { linkDefs[normalizeRefLabel(it.getTextInNode(src).toString())] }
                if (resolvedUrl != null && textNode != null) {
                    flushText()
                    out.add(
                        MdInline.Link(
                            url = resolvedUrl,
                            children = convertLinkTextInlines(textNode, src, segments, linkDefs)
                        )
                    )
                } else {
                    textBuffer.append(child.getTextInNode(src))
                }
            }

            MarkdownElementTypes.IMAGE -> {
                flushText()
                val inlineLink = child.children.firstOrNull { it.type == MarkdownElementTypes.INLINE_LINK }
                val linkTextNode = inlineLink?.children?.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
                    ?: child.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
                val destNode = inlineLink?.children?.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
                    ?: child.children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
                val alt = linkTextNode?.getTextInNode(src)?.toString()
                    ?.removePrefix("[")?.removeSuffix("]")?.trim().orEmpty()
                val url = destNode?.let { cleanLinkDestination(it.getTextInNode(src).toString()) }.orEmpty()
                out.add(
                    MdInline.Link(
                        url = url,
                        children = listOf(MdInline.Text(alt.ifBlank { "图片" }))
                    )
                )
            }

            MarkdownElementTypes.AUTOLINK -> {
                flushText()
                val raw = child.getTextInNode(src).toString()
                val url = raw.removePrefix("<").removeSuffix(">")
                out.add(MdInline.Link(url = url, children = listOf(MdInline.Text(url))))
            }

            GFMTokenTypes.GFM_AUTOLINK -> {
                flushText()
                val url = child.getTextInNode(src).toString()
                out.add(MdInline.Link(url = url, children = listOf(MdInline.Text(url))))
            }

            MarkdownTokenTypes.HARD_LINE_BREAK,
            MarkdownTokenTypes.EOL -> {
                flushText()
                out.add(MdInline.LineBreak)
            }

            MarkdownTokenTypes.BLOCK_QUOTE -> {
                // Skip continuation '>' marker inside multi-line quoted paragraphs
            }

            MarkdownTokenTypes.ESCAPED_BACKTICKS -> {
                val raw = child.getTextInNode(src).toString()
                textBuffer.append(if (raw.startsWith("\\")) raw.substring(1) else raw)
            }

            else -> {
                if (child.children.isEmpty()) {
                    textBuffer.append(child.getTextInNode(src))
                } else {
                    flushText()
                    out.addAll(convertInlineNodes(child.children, src, segments, linkDefs))
                }
            }
        }
        idx++
    }

    flushText()
    return normalizeCjkPunctuationSpacing(out)
}

private fun stripOuterTokens(
    children: List<ASTNode>,
    tokenType: org.intellij.markdown.IElementType,
    maxPerSide: Int
): List<ASTNode> {
    var start = 0
    var end = children.size
    var strippedLeft = 0
    while (start < end && strippedLeft < maxPerSide && children[start].type == tokenType) {
        start++
        strippedLeft++
    }
    var strippedRight = 0
    while (end > start && strippedRight < maxPerSide && children[end - 1].type == tokenType) {
        end--
        strippedRight++
    }
    return children.subList(start, end)
}

private fun convertLinkTextInlines(
    linkTextNode: ASTNode,
    src: String,
    segments: Map<String, MathSegment>,
    linkDefs: Map<String, String>
): List<MdInline> {
    val children = linkTextNode.children
    if (children.isEmpty()) {
        val raw = linkTextNode.getTextInNode(src).toString().removePrefix("[").removeSuffix("]")
        return splitTextForTokensAndCitations(raw, segments)
    }
    var start = 0
    var end = children.size
    if (start < end && children[start].type == MarkdownTokenTypes.LBRACKET) start++
    if (end > start && children[end - 1].type == MarkdownTokenTypes.RBRACKET) end--
    return convertInlineNodes(children.subList(start, end), src, segments, linkDefs)
}

private fun extractCodeSpanLiteral(node: ASTNode, src: String): String {
    val raw = node.getTextInNode(src).toString()
    var openTicks = 0
    while (openTicks < raw.length && raw[openTicks] == '`') openTicks++
    var closeTicks = 0
    while (closeTicks < raw.length - openTicks && raw[raw.length - 1 - closeTicks] == '`') closeTicks++
    val tickCount = minOf(openTicks, closeTicks)
    var inner = if (tickCount > 0 && raw.length >= tickCount * 2) {
        raw.substring(tickCount, raw.length - tickCount)
    } else {
        raw
    }
    inner = inner.replace('\n', ' ')
    if (inner.length >= 2 && inner.startsWith(' ') && inner.endsWith(' ') && inner.any { it != ' ' }) {
        inner = inner.substring(1, inner.length - 1)
    }
    return inner
}

private fun isAsciiPunctuation(c: Char): Boolean =
    c in '!'..'/' || c in ':'..'@' || c in '['..'`' || c in '{'..'~'

private val FULLWIDTH_COLON_TRAILING_SPACE_REGEX = Regex("""：[ \t]+""")

/**
 * Eliminates excess ASCII spaces/tabs immediately after a full-width Chinese colon (`：`, U+FF1A),
 * both inside plain text (`方阵： 文本`) and across styled boundaries (`**方阵：** 文本`).
 */
internal fun normalizeCjkPunctuationSpacing(inlines: List<MdInline>): List<MdInline> {
    if (inlines.isEmpty()) return inlines
    val normalized = ArrayList<MdInline>(inlines.size)
    var prevEndsWithFullwidthColon = false

    for (node in inlines) {
        when (node) {
            is MdInline.Text -> {
                var value = FULLWIDTH_COLON_TRAILING_SPACE_REGEX.replace(node.value, "：")
                if (prevEndsWithFullwidthColon) {
                    value = value.trimStart(' ', '\t')
                }
                if (value.isNotEmpty()) {
                    normalized.add(MdInline.Text(value))
                    prevEndsWithFullwidthColon = value.endsWith('：')
                }
            }
            is MdInline.Bold -> {
                val children = normalizeCjkPunctuationSpacing(node.children)
                normalized.add(MdInline.Bold(children))
                prevEndsWithFullwidthColon = endsWithFullwidthColon(children)
            }
            is MdInline.Italic -> {
                val children = normalizeCjkPunctuationSpacing(node.children)
                normalized.add(MdInline.Italic(children))
                prevEndsWithFullwidthColon = endsWithFullwidthColon(children)
            }
            is MdInline.Strikethrough -> {
                val children = normalizeCjkPunctuationSpacing(node.children)
                normalized.add(MdInline.Strikethrough(children))
                prevEndsWithFullwidthColon = endsWithFullwidthColon(children)
            }
            is MdInline.Link -> {
                val children = normalizeCjkPunctuationSpacing(node.children)
                normalized.add(MdInline.Link(node.url, children))
                prevEndsWithFullwidthColon = endsWithFullwidthColon(children)
            }
            else -> {
                normalized.add(node)
                prevEndsWithFullwidthColon = false
            }
        }
    }
    return normalized
}

private fun endsWithFullwidthColon(inlines: List<MdInline>): Boolean {
    val last = inlines.lastOrNull() ?: return false
    return when (last) {
        is MdInline.Text -> last.value.endsWith('：')
        is MdInline.Bold -> endsWithFullwidthColon(last.children)
        is MdInline.Italic -> endsWithFullwidthColon(last.children)
        is MdInline.Strikethrough -> endsWithFullwidthColon(last.children)
        is MdInline.Link -> endsWithFullwidthColon(last.children)
        else -> false
    }
}

private fun splitTextForTokensAndCitations(
    text: String,
    segments: Map<String, MathSegment>
): List<MdInline> {
    if (text.isEmpty()) return emptyList()
    val matches = TOKEN_OR_CITATION_REGEX.findAll(text).toList()
    if (matches.isEmpty()) return listOf(MdInline.Text(text))

    val out = mutableListOf<MdInline>()
    var cursor = 0
    for (match in matches) {
        if (match.range.first > cursor) {
            out.add(MdInline.Text(text.substring(cursor, match.range.first)))
        }
        val token = match.value
        val seg = segments[token]
        if (seg != null) {
            out.add(MdInline.InlineMath(seg))
        } else {
            val citationMatch = CITATION_IN_TEXT_REGEX.matchEntire(token)
            val num = citationMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null) {
                out.add(MdInline.Citation(num))
            } else {
                out.add(MdInline.Text(token))
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        out.add(MdInline.Text(text.substring(cursor)))
    }
    return out
}

// =============================================================================
// LaTeX to Unicode Math Fallback Formatter (used on parse error / streaming / iOS fallback)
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
    "\\circ" to "°",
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

private val MATRIX_ENV_REGEX = Regex("""\\begin\{([pbvBV]?matrix)\}([\s\S]*?)\\end\{\1\}""")
private val TEXT_CMD_REGEX = Regex("""\\(?:text|mathrm|mathbf|operatorname)\*?\{([^{}]*)\}""")
private val FRAC_REGEX = Regex("\\\\d?t?frac\\{([^{}]+)\\}\\{([^{}]+)\\}")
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

    result = MATRIX_ENV_REGEX.replace(result) { m ->
        val body = m.groupValues[2].trim()
        val rows = body.split("\\\\").map { row ->
            row.split('&').joinToString("  ") { it.trim() }
        }.filter { it.isNotBlank() }
        "[ " + rows.joinToString(" ; ") + " ]"
    }

    result = TEXT_CMD_REGEX.replace(result) { it.groupValues[1] }

    repeat(3) {
        result = FRAC_REGEX.replace(result) { m ->
            val num = m.groupValues[1].trim()
            val den = m.groupValues[2].trim()
            val numStr = if (num.length == 1) num else "($num)"
            val denStr = if (den.length == 1) den else "($den)"
            "$numStr/$denStr"
        }
    }

    result = SQRT_BRACE_REGEX.replace(result) { m ->
        val inner = m.groupValues[1].trim()
        if (inner.length == 1) "√$inner" else "√($inner)"
    }

    for ((cmd, sym) in LATEX_SYMBOLS) {
        result = result.replace(cmd, sym)
    }

    result = SUP_BRACE_REGEX.replace(result) { m -> toSuperscript(m.groupValues[1]) }
    result = SUB_BRACE_REGEX.replace(result) { m -> toSubscript(m.groupValues[1]) }
    result = SUP_SINGLE_REGEX.replace(result) { m -> toSuperscript(m.groupValues[1]) }
    result = SUB_SINGLE_REGEX.replace(result) { m -> toSubscript(m.groupValues[1]) }

    return result
        .replace("\\\\", "\n")
        .replace("{", "")
        .replace("}", "")
        .trim()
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
