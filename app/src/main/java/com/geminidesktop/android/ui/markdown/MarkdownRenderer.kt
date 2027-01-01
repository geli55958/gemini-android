package com.geminidesktop.android.ui.markdown

import android.content.ClipData
import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.platform.toClipEntry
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import com.geminidesktop.android.ui.theme.GeminiTheme
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text as MdTextNode
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import java.util.IdentityHashMap

private class MathSentinelRegistry(
    val sentinelToLatex: Map<Char, String>,
    private val blockSentinels: IdentityHashMap<MdBlock.MathBlock, Char>,
    private val inlineSentinels: Map<String, Char>
) {
    fun blockSentinelFor(block: MdBlock.MathBlock): Char? = blockSentinels[block]
    fun inlineSentinelFor(segmentId: String): Char? = inlineSentinels[segmentId]

    companion object {
        val Empty = MathSentinelRegistry(emptyMap(), IdentityHashMap(), emptyMap())

        fun build(blocks: List<MdBlock>): MathSentinelRegistry {
            val sentinelToLatex = LinkedHashMap<Char, String>()
            val blockSentinels = IdentityHashMap<MdBlock.MathBlock, Char>()
            val inlineSentinels = LinkedHashMap<String, Char>()
            var nextIndex = 0

            fun registerBlock(block: MdBlock.MathBlock) {
                val sentinel = MathSelectionClipboardMapper.sentinelForIndex(nextIndex++)
                blockSentinels[block] = sentinel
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
 * Pure native Compose Markdown + LaTeX renderer powered by:
 * - CommonMark + GFM AST (`tables`, `strikethrough`, `task-list-items`)
 * - Code-safe LaTeX math extraction (`$$...$$`, `\[...\]`, `\( ... \)`, `$...$`, standalone envs)
 * - LRU-cached native JLaTeXMath bitmaps via [LatexBlockCard] and [buildInlineLatexContent]
 * - Preserved [CodeBlockCard] (syntax highlight + HTML/SVG/Mermaid preview) and `[来源N]` citations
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
                    val rewritten = rewriteClipEntryIfNeeded(clipEntry, sentinelRegistry.sentinelToLatex)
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
                    val rewritten = rewriteClipEntryIfNeeded(clipEntry, sentinelRegistry.sentinelToLatex)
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
 * blocks (Claude / Gemini typography rhythm):
 * - Before H2/H3 subheadings: 22.dp (H1: 24.dp, H4+: 18.dp, consecutive headings: 12.dp)
 * - After any heading: 10.dp (14.dp if followed by display math)
 * - Above / below display math blocks: 14.dp
 * - Between normal paragraphs: 13.dp
 * - Paragraph -> list lead-in: 10.dp; List -> paragraph: 14.dp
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

private fun rewriteClipEntryIfNeeded(
    clipEntry: ClipEntry?,
    sentinelToLatex: Map<Char, String>
): ClipEntry? {
    if (clipEntry == null || sentinelToLatex.isEmpty()) return clipEntry
    val clipData = clipEntry.clipData
    val rawText = if (clipData.itemCount > 0) {
        clipData.getItemAt(0)?.text?.toString()
    } else {
        null
    } ?: return clipEntry
    val expanded = MathSelectionClipboardMapper.expandSentinels(rawText, sentinelToLatex)
    if (expanded == rawText) return clipEntry
    val label = clipData.description?.label ?: "text"
    return ClipData.newPlainText(label, expanded).toClipEntry()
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

/**
 * Provides a synthetic [FirstBaseline] alignment line on a list bullet/checkbox so Compose's
 * `Row` pins the indicator's vertical center strictly to the first text line's optical vertical
 * center (`firstLineBaseline - midlineAboveBaselinePx`), regardless of line wrapping or inline
 * LaTeX height expansion.
 */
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
private fun rememberTextMidlineAboveBaselinePx(style: TextStyle): Float {
    val density = LocalDensity.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val fontSizeSp = if (style.fontSize.isSp) style.fontSize else 16.sp
    val fontSizePx = with(density) { fontSizeSp.toPx() }
    val resolvedTypeface = remember(fontFamilyResolver, style.fontFamily, style.fontWeight, style.fontStyle) {
        runCatching {
            fontFamilyResolver.resolve(
                fontFamily = style.fontFamily,
                fontWeight = style.fontWeight ?: FontWeight.Normal,
                fontStyle = style.fontStyle ?: FontStyle.Normal
            ).value as? Typeface
        }.getOrNull()
    }
    return remember(resolvedTypeface, fontSizePx) {
        measureTextMidlineAboveBaselinePx(resolvedTypeface, fontSizePx)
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
    val midlineAboveBaselinePx = rememberTextMidlineAboveBaselinePx(listBodyStyle)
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
    val colCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0
    )
    if (colCount == 0) return

    val cellStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = colors.textPrimary
    )
    val headerStyle = cellStyle.copy(fontWeight = FontWeight.SemiBold)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.bgChatCard,
        border = BorderStroke(0.8.dp, colors.borderDefault)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                if (table.headers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.bgMathBlock)
                    ) {
                        for (c in 0 until colCount) {
                            val cell = table.headers.getOrNull(c)
                            val align = cell?.alignment ?: MdTableAlignment.LEFT
                            RichInlineText(
                                inlines = cell?.inlines.orEmpty(),
                                style = headerStyle.copy(textAlign = align.toTextAlign()),
                                colors = colors,
                                onCitationClick = onCitationClick,
                                onLinkClick = onLinkClick,
                                modifier = Modifier
                                    .widthIn(min = 96.dp, max = 260.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = colors.borderDefault)
                }

                table.rows.forEachIndexed { rIdx, rowCells ->
                    if (rIdx > 0) {
                        HorizontalDivider(color = colors.borderSubtle)
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (c in 0 until colCount) {
                            val cell = rowCells.getOrNull(c)
                            val align = cell?.alignment ?: MdTableAlignment.LEFT
                            RichInlineText(
                                inlines = cell?.inlines.orEmpty(),
                                style = cellStyle.copy(textAlign = align.toTextAlign()),
                                colors = colors,
                                onCitationClick = onCitationClick,
                                onLinkClick = onLinkClick,
                                modifier = Modifier
                                    .widthIn(min = 96.dp, max = 260.dp)
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun MdTableAlignment.toTextAlign(): TextAlign = when (this) {
    MdTableAlignment.LEFT -> TextAlign.Start
    MdTableAlignment.CENTER -> TextAlign.Center
    MdTableAlignment.RIGHT -> TextAlign.End
}

// =============================================================================
// Rich Inline Renderer (AnnotatedString + InlineTextContent for LaTeX)
// =============================================================================

private val INLINE_CODE_FONT_SIZE = 13.5.sp
private val INLINE_CODE_CORNER_RADIUS = 4.dp
private const val INLINE_CODE_DEFAULT_CAP_HEIGHT_RATIO = 0.72f
private const val INLINE_CODE_DEFAULT_DESCENT_RATIO = 0.28f
private const val INLINE_CODE_TOP_PAD_RATIO = 0.18f
private const val INLINE_CODE_BOTTOM_PAD_RATIO = 0.08f

internal data class InlineCodeSpanRange(
    val start: Int,
    val endExclusive: Int
)

internal data class InlineCodeVerticalMetrics(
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

internal fun measureInlineCodeVerticalMetrics(
    typeface: Typeface?,
    fontSizePx: Float
): InlineCodeVerticalMetrics {
    if (fontSizePx <= 0f) return InlineCodeVerticalMetrics(0f, 0f)
    return runCatching {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSizePx
            if (typeface != null) {
                this.typeface = typeface
            }
        }
        val bounds = android.graphics.Rect()
        paint.getTextBounds("H", 0, 1, bounds)
        val measuredCap = (-bounds.top).toFloat()
        val capHeightPx = if (measuredCap > 0f) measuredCap else fontSizePx * INLINE_CODE_DEFAULT_CAP_HEIGHT_RATIO
        val measuredDescent = paint.fontMetrics.descent
        val descentPx = if (measuredDescent > 0f) measuredDescent else fontSizePx * INLINE_CODE_DEFAULT_DESCENT_RATIO
        computeInlineCodeVerticalMetrics(
            fontSizePx = fontSizePx,
            capHeightPx = capHeightPx,
            descentPx = descentPx
        )
    }.getOrElse {
        computeInlineCodeVerticalMetrics(fontSizePx = fontSizePx)
    }
}

@Composable
private fun rememberInlineCodeVerticalMetrics(
    codeFontFamily: FontFamily,
    fontSizePx: Float
): InlineCodeVerticalMetrics {
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val resolvedTypeface = remember(fontFamilyResolver, codeFontFamily) {
        runCatching {
            fontFamilyResolver.resolve(
                fontFamily = codeFontFamily,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Normal
            ).value as? Typeface
        }.getOrNull()
    }
    return remember(resolvedTypeface, fontSizePx) {
        measureInlineCodeVerticalMetrics(resolvedTypeface, fontSizePx)
    }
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
    val context = LocalContext.current
    val density = LocalDensity.current
    val sentinelRegistry = LocalMathSentinelRegistry.current
    val bodyFontFamily = GeminiTheme.bodyFontFamily
    val codeFontFamily = GeminiTheme.codeFontFamily
    val fontSizeSp = if (style.fontSize.isSp) style.fontSize else 16.sp
    val fontSizePx = with(density) { fontSizeSp.toPx() }
    val inlineCodeFontSizePx = with(density) { INLINE_CODE_FONT_SIZE.toPx() }
    val inlineCodeCornerRadiusPx = with(density) { INLINE_CODE_CORNER_RADIUS.toPx() }
    val inlineCodeMetrics = rememberInlineCodeVerticalMetrics(codeFontFamily, inlineCodeFontSizePx)
    val textMidlineAboveBaselinePx = rememberTextMidlineAboveBaselinePx(style)
    val colorArgb = (if (style.color != androidx.compose.ui.graphics.Color.Unspecified) style.color else colors.textPrimary).toArgb()

    val builtRich = remember(
        inlines,
        colors,
        bodyFontFamily,
        codeFontFamily,
        onCitationClick,
        onLinkClick,
        fontSizePx,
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
                onCitationClick = onCitationClick,
                onLinkClick = onLinkClick,
                inlineCodeRanges = codeRanges,
                renderInlineMath = { seg ->
                    val content = buildInlineLatexContent(
                        context = context,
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
    onCitationClick: ((Int) -> Unit)?,
    onLinkClick: (String) -> Unit,
    inlineCodeRanges: MutableList<InlineCodeSpanRange>,
    renderInlineMath: AnnotatedString.Builder.(MathSegment) -> Unit
) {
    val inlineCodeStyle = SpanStyle(
        fontFamily = codeFontFamily,
        color = colors.textPrimary,
        fontSize = INLINE_CODE_FONT_SIZE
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
                appendInlines(node.children, colors, codeFontFamily, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
            }
            is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlines(node.children, colors, codeFontFamily, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
            }
            is MdInline.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlines(node.children, colors, codeFontFamily, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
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
                    appendInlines(node.children, colors, codeFontFamily, onCitationClick, onLinkClick, inlineCodeRanges, renderInlineMath)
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
// Immutable AST Models & CommonMark + GFM Parser (JVM-testable)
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

private val COMMONMARK_PARSER: Parser = Parser.builder()
    .extensions(
        listOf(
            TablesExtension.create(),
            StrikethroughExtension.create(),
            TaskListItemsExtension.create()
        )
    )
    .build()

private val CITATION_IN_TEXT_REGEX = Regex("""\[来源(\d+)]""")
private val TOKEN_OR_CITATION_REGEX = Regex("""MATH(?:BLOCK|INLINE)TOKEN\d+END|\[来源(\d+)]""")

internal fun parseMarkdownDocument(markdown: String): List<MdBlock> {
    if (markdown.isBlank()) return emptyList()
    val preprocessed = MarkdownMathPreprocessor.preprocess(markdown)
    val doc = COMMONMARK_PARSER.parse(preprocessed.markdown)
    return convertBlockChildren(doc, preprocessed.segments)
}

private fun convertBlockChildren(
    parent: Node,
    segments: Map<String, MathSegment>
): List<MdBlock> {
    val result = mutableListOf<MdBlock>()
    var child = parent.firstChild
    while (child != null) {
        when (child) {
            is Heading -> result.add(
                MdBlock.Heading(
                    level = child.level,
                    inlines = convertInlineChildren(child, segments)
                )
            )

            is Paragraph -> {
                val rawParagraph = convertParagraph(child, segments)
                result.addAll(rawParagraph)
            }

            is FencedCodeBlock -> result.add(
                MdBlock.CodeBlock(
                    language = child.info.orEmpty().trim(),
                    code = child.literal.orEmpty().removeSuffix("\n")
                )
            )

            is IndentedCodeBlock -> result.add(
                MdBlock.CodeBlock(
                    language = "",
                    code = child.literal.orEmpty().removeSuffix("\n")
                )
            )

            is BlockQuote -> result.add(
                MdBlock.BlockQuote(convertBlockChildren(child, segments))
            )

            is BulletList -> result.add(
                MdBlock.BulletList(convertListItems(child, segments))
            )

            is OrderedList -> result.add(
                MdBlock.OrderedList(
                    startNumber = child.startNumber,
                    items = convertListItems(child, segments)
                )
            )

            is TableBlock -> convertTable(child, segments)?.let { result.add(it) }

            is ThematicBreak -> result.add(MdBlock.HorizontalRule)

            is HtmlBlock -> {
                val text = child.literal.orEmpty().trim()
                if (text.isNotEmpty()) {
                    result.add(MdBlock.CodeBlock(language = "html", code = text))
                }
            }
        }
        child = child.next
    }
    return result
}

private fun convertParagraph(
    paragraph: Paragraph,
    segments: Map<String, MathSegment>
): List<MdBlock> {
    // Fast path: paragraph containing a single block math token
    val onlyChild = paragraph.firstChild
    if (onlyChild is MdTextNode && onlyChild.next == null) {
        val trimmed = onlyChild.literal.trim()
        val seg = segments[trimmed]
        if (seg != null && seg.isBlock) {
            return listOf(
                MdBlock.MathBlock(
                    rawLatex = seg.rawLatex,
                    normalizedLatex = seg.normalizedLatex,
                    isIncomplete = seg.isIncomplete
                )
            )
        }
    }

    // General path: split around any block math tokens embedded in a paragraph
    val inlines = convertInlineChildren(paragraph, segments)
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

private fun convertListItems(
    list: Node,
    segments: Map<String, MathSegment>
): List<MdListItem> {
    val items = mutableListOf<MdListItem>()
    var node = list.firstChild
    while (node != null) {
        if (node is ListItem) {
            var checked: Boolean? = null
            var child = node.firstChild
            if (child is TaskListItemMarker) {
                checked = child.isChecked
                child = child.next
            }
            val blockChildren = convertListItemBlocks(child, segments)
            items.add(MdListItem(checked = checked, children = blockChildren))
        }
        node = node.next
    }
    return items
}

private fun convertListItemBlocks(
    firstChild: Node?,
    segments: Map<String, MathSegment>
): List<MdBlock> {
    val result = mutableListOf<MdBlock>()
    var child = firstChild
    while (child != null) {
        when (child) {
            is Heading -> result.add(MdBlock.Heading(child.level, convertInlineChildren(child, segments)))
            is Paragraph -> result.addAll(convertParagraph(child, segments))
            is FencedCodeBlock -> result.add(MdBlock.CodeBlock(child.info.orEmpty().trim(), child.literal.orEmpty().removeSuffix("\n")))
            is IndentedCodeBlock -> result.add(MdBlock.CodeBlock("", child.literal.orEmpty().removeSuffix("\n")))
            is BlockQuote -> result.add(MdBlock.BlockQuote(convertBlockChildren(child, segments)))
            is BulletList -> result.add(MdBlock.BulletList(convertListItems(child, segments)))
            is OrderedList -> result.add(MdBlock.OrderedList(child.startNumber, convertListItems(child, segments)))
            is TableBlock -> convertTable(child, segments)?.let { result.add(it) }
            is ThematicBreak -> result.add(MdBlock.HorizontalRule)
        }
        child = child.next
    }
    return result
}

private fun convertTable(
    tableBlock: TableBlock,
    segments: Map<String, MathSegment>
): MdBlock.Table? {
    val headers = mutableListOf<MdTableCell>()
    val rows = mutableListOf<List<MdTableCell>>()

    var section = tableBlock.firstChild
    while (section != null) {
        when (section) {
            is TableHead -> {
                var row = section.firstChild
                while (row != null) {
                    if (row is TableRow) {
                        headers.addAll(convertTableRowCells(row, segments))
                    }
                    row = row.next
                }
            }
            is TableBody -> {
                var row = section.firstChild
                while (row != null) {
                    if (row is TableRow) {
                        rows.add(convertTableRowCells(row, segments))
                    }
                    row = row.next
                }
            }
        }
        section = section.next
    }

    if (headers.isEmpty() && rows.isEmpty()) return null
    return MdBlock.Table(headers = headers, rows = rows)
}

private fun convertTableRowCells(
    row: TableRow,
    segments: Map<String, MathSegment>
): List<MdTableCell> {
    val cells = mutableListOf<MdTableCell>()
    var cell = row.firstChild
    while (cell != null) {
        if (cell is TableCell) {
            val align = when (cell.alignment) {
                TableCell.Alignment.CENTER -> MdTableAlignment.CENTER
                TableCell.Alignment.RIGHT -> MdTableAlignment.RIGHT
                else -> MdTableAlignment.LEFT
            }
            cells.add(MdTableCell(convertInlineChildren(cell, segments), align))
        }
        cell = cell.next
    }
    return cells
}

private fun convertInlineChildren(
    parent: Node,
    segments: Map<String, MathSegment>
): List<MdInline> {
    val out = mutableListOf<MdInline>()
    var child = parent.firstChild
    while (child != null) {
        when (child) {
            is MdTextNode -> out.addAll(splitTextForTokensAndCitations(child.literal, segments))
            is StrongEmphasis -> out.add(MdInline.Bold(convertInlineChildren(child, segments)))
            is Emphasis -> out.add(MdInline.Italic(convertInlineChildren(child, segments)))
            is Strikethrough -> out.add(MdInline.Strikethrough(convertInlineChildren(child, segments)))
            is Code -> out.add(MdInline.Code(child.literal))
            is Link -> out.add(
                MdInline.Link(
                    url = child.destination.orEmpty(),
                    children = convertInlineChildren(child, segments)
                )
            )
            is Image -> {
                val alt = child.firstChild?.let { if (it is MdTextNode) it.literal else "" }.orEmpty()
                val label = alt.ifBlank { "图片" }
                out.add(
                    MdInline.Link(
                        url = child.destination.orEmpty(),
                        children = listOf(MdInline.Text(label))
                    )
                )
            }
            is SoftLineBreak, is HardLineBreak -> out.add(MdInline.LineBreak)
            is HtmlInline -> out.add(MdInline.Text(child.literal))
            else -> out.addAll(convertInlineChildren(child, segments))
        }
        child = child.next
    }
    return normalizeCjkPunctuationSpacing(out)
}

private val FULLWIDTH_COLON_TRAILING_SPACE_REGEX = Regex("""：[ \t]+""")

/**
 * Eliminates excess ASCII spaces/tabs immediately after a full-width Chinese colon (`：`, U+FF1A),
 * both inside plain text (`方阵： 文本`) and across styled boundaries (`**方阵：** 文本`).
 * Full-width CJK colons already carry built-in half-em trailing whitespace in their glyph metrics;
 * leaving an extra space creates a jarring visual gap. Half-width ASCII `:` and inline `Code`
 * spans are left untouched.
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
// LaTeX to Unicode Math Fallback Formatter (used only on parse error/streaming)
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

    // Graceful matrix flattening for fallback readability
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
