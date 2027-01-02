package com.geminidesktop.android.ui.markdown

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import kotlinx.coroutines.delay
import kotlin.math.max

// =============================================================================
// Pure Jetpack Compose (KMP-friendly, zero android.* APIs) Markdown Table
// =============================================================================

internal val TABLE_MIN_COL_WIDTH: Dp = 76.dp
internal val TABLE_MAX_COL_WIDTH: Dp = 210.dp
internal val TABLE_CELL_HORIZONTAL_PADDING: Dp = 12.dp
internal val TABLE_CELL_VERTICAL_PADDING: Dp = 10.dp
internal val TABLE_CARD_CORNER_RADIUS: Dp = 12.dp
internal val TABLE_OUTER_BORDER_WIDTH: Dp = 0.75.dp
internal val TABLE_ROW_DIVIDER_WIDTH: Dp = 0.5.dp
internal val TABLE_COL_DIVIDER_WIDTH: Dp = 0.5.dp
internal val TABLE_SCROLL_FADE_WIDTH: Dp = 18.dp
internal const val TABLE_COL_DIVIDER_ALPHA: Float = 0.04f
internal const val TABLE_SCROLL_FADE_ALPHA: Float = 0.85f
internal const val TABLE_FONT_SIZE_REDUCTION_SP: Float = 2.0f
internal const val TABLE_MIN_FONT_SIZE_SP: Float = 13.0f
internal const val TABLE_LINE_HEIGHT_MULTIPLIER: Float = 1.45f
private const val TABLE_INTRINSIC_SAFETY_SLACK_PX: Int = 2

internal data class NormalizedMarkdownTable(
    val colCount: Int,
    val hasHeader: Boolean,
    val columnAlignments: List<MdTableAlignment>,
    val allRows: List<List<MdTableCell>>
)

internal class MarkdownTableGridMetrics(
    val colWidths: IntArray,
    val colOffsetsX: IntArray,
    val rowHeights: IntArray,
    val rowOffsetsY: IntArray,
    val tableWidth: Int,
    val tableHeight: Int,
    val hasHeader: Boolean
) {
    val headerBackgroundWidth: Int
        get() = if (hasHeader) tableWidth else 0

    val headerBackgroundHeight: Int
        get() = if (hasHeader && rowHeights.isNotEmpty()) rowHeights[0] else 0
}

private class TableGridMetricsHolder {
    var metrics: MarkdownTableGridMetrics? = null
}

/**
 * Normalizes a parsed GFM [MdBlock.Table] into a dense `rowCount x colCount` grid so jagged
 * Markdown rows never produce missing cells or misaligned column counts.
 */
internal fun normalizeMarkdownTable(table: MdBlock.Table): NormalizedMarkdownTable {
    val colCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0
    )
    if (colCount == 0) {
        return NormalizedMarkdownTable(
            colCount = 0,
            hasHeader = false,
            columnAlignments = emptyList(),
            allRows = emptyList()
        )
    }

    val hasHeader = table.headers.isNotEmpty()
    val columnAlignments = List(colCount) { c ->
        table.headers.getOrNull(c)?.alignment
            ?: table.rows.firstNotNullOfOrNull { it.getOrNull(c)?.alignment }
            ?: MdTableAlignment.LEFT
    }

    val allRows = ArrayList<List<MdTableCell>>((if (hasHeader) 1 else 0) + table.rows.size)
    if (hasHeader) {
        allRows.add(
            List(colCount) { c ->
                table.headers.getOrNull(c) ?: MdTableCell(emptyList(), columnAlignments[c])
            }
        )
    }
    for (row in table.rows) {
        allRows.add(
            List(colCount) { c ->
                val raw = row.getOrNull(c)
                if (raw != null) {
                    raw
                } else {
                    MdTableCell(emptyList(), columnAlignments[c])
                }
            }
        )
    }

    return NormalizedMarkdownTable(
        colCount = colCount,
        hasHeader = hasHeader,
        columnAlignments = columnAlignments,
        allRows = allRows
    )
}

/**
 * Scales table typography one tier down from the chat body font (`-2.sp`, floor `13.sp`) with
 * `1.45x` line height so mobile screens comfortably show 2-3 columns with crisp readability.
 */
internal fun resolveTableCellTextStyle(
    bodyTextStyle: TextStyle,
    textColor: Color
): TextStyle {
    val baseSp = if (bodyTextStyle.fontSize.isSp) bodyTextStyle.fontSize.value else 15.5f
    val tableSp = (baseSp - TABLE_FONT_SIZE_REDUCTION_SP).coerceAtLeast(TABLE_MIN_FONT_SIZE_SP)
    val lineHeightSp = tableSp * TABLE_LINE_HEIGHT_MULTIPLIER
    return bodyTextStyle.copy(
        fontSize = tableSp.sp,
        lineHeight = lineHeightSp.sp,
        fontWeight = FontWeight.Normal,
        color = textColor
    )
}

internal fun resolveTableHeaderTextStyle(
    cellTextStyle: TextStyle,
    textColor: Color
): TextStyle = cellTextStyle.copy(
    fontWeight = FontWeight.SemiBold,
    color = textColor
)

/**
 * Computes a single unified `colWidths[c]` array for the entire table:
 * 1. Scans header + all body rows per column `c`, taking max natural intrinsic width and clamping
 *    to `[minColWidthPx, maxColWidthPx]` (prevents mile-wide columns and vertical single-char squishing).
 * 2. If `viewportWidthPx > 0` and `clamped.sum() < viewportWidthPx`, distributes remaining width
 *    proportionally with largest-remainder rounding so short tables fill the exact viewport width.
 * 3. Otherwise keeps `clamped` intact so the unified table scrolls horizontally as one rigid grid.
 */
internal fun computeTableColumnWidths(
    cellIntrinsicWidthsPx: List<IntArray>,
    colCount: Int,
    minColWidthPx: Int,
    maxColWidthPx: Int,
    viewportWidthPx: Int
): IntArray {
    if (colCount <= 0) return IntArray(0)
    val safeMin = minColWidthPx.coerceAtLeast(1)
    val safeMax = max(safeMin, maxColWidthPx)

    val clamped = IntArray(colCount) { c ->
        var maxNatural = 0
        for (row in cellIntrinsicWidthsPx) {
            if (c < row.size && row[c] > maxNatural) {
                maxNatural = row[c]
            }
        }
        maxNatural.coerceIn(safeMin, safeMax)
    }

    val baseSum = clamped.sum()
    if (viewportWidthPx > 0 && baseSum in 1 until viewportWidthPx) {
        val extra = viewportWidthPx - baseSum
        val exactShares = DoubleArray(colCount) { c ->
            extra.toDouble() * clamped[c].toDouble() / baseSum.toDouble()
        }
        val additions = IntArray(colCount) { c -> exactShares[c].toInt() }
        var remainder = extra - additions.sum()
        if (remainder > 0) {
            val byFraction = (0 until colCount).sortedByDescending { c ->
                exactShares[c] - additions[c]
            }
            var idx = 0
            while (remainder > 0 && idx < byFraction.size) {
                additions[byFraction[idx]] += 1
                remainder -= 1
                idx += 1
            }
        }
        return IntArray(colCount) { c -> clamped[c] + additions[c] }
    }

    return clamped
}

/**
 * Pure Jetpack Compose [MeasurePolicy] laying out `rowCount x colCount` cells as one physical grid:
 * - Uniform column widths across header and all data rows
 * - Fixed-width cell measurement (`Constraints.fixedWidth(colWidths[c])`) allowing natural wrapping
 * - Uniform row heights (`max` across all cells in each row) with top-edge vertical alignment
 * - Full intrinsic height/width support so tables work safely even inside `IntrinsicSize.Min` parents
 */
internal fun createMarkdownTableMeasurePolicy(
    rowCount: Int,
    colCount: Int,
    hasHeader: Boolean,
    minColWidth: Dp = TABLE_MIN_COL_WIDTH,
    maxColWidth: Dp = TABLE_MAX_COL_WIDTH,
    intrinsicSafetySlackPx: Int = TABLE_INTRINSIC_SAFETY_SLACK_PX,
    onMeasured: ((MarkdownTableGridMetrics) -> Unit)? = null
): MeasurePolicy = object : MeasurePolicy {

    private fun IntrinsicMeasureScope.resolveColumnWidths(
        measurables: List<IntrinsicMeasurable>,
        viewportWidthPx: Int
    ): IntArray {
        val minColPx = minColWidth.roundToPx()
        val maxColPx = maxColWidth.roundToPx()
        val intrinsicMatrix = List(rowCount) { r ->
            IntArray(colCount) { c ->
                val raw = measurables[r * colCount + c].maxIntrinsicWidth(Constraints.Infinity)
                if (raw > 0) raw + intrinsicSafetySlackPx else 0
            }
        }
        return computeTableColumnWidths(
            cellIntrinsicWidthsPx = intrinsicMatrix,
            colCount = colCount,
            minColWidthPx = minColPx,
            maxColWidthPx = maxColPx,
            viewportWidthPx = viewportWidthPx
        )
    }

    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints
    ): MeasureResult {
        if (rowCount <= 0 || colCount <= 0 || measurables.size < rowCount * colCount) {
            return layout(0, 0) {}
        }

        val viewportWidthPx = when {
            constraints.hasBoundedWidth -> constraints.maxWidth
            constraints.minWidth > 0 -> constraints.minWidth
            else -> 0
        }

        val colWidths = resolveColumnWidths(measurables, viewportWidthPx)
        val colOffsetsX = IntArray(colCount)
        var runningX = 0
        for (c in 0 until colCount) {
            colOffsetsX[c] = runningX
            runningX += colWidths[c]
        }
        val tableWidth = runningX

        val placeables = Array(rowCount) { r ->
            Array(colCount) { c ->
                measurables[r * colCount + c].measure(
                    Constraints.fixedWidth(colWidths[c])
                )
            }
        }

        val rowHeights = IntArray(rowCount)
        val rowOffsetsY = IntArray(rowCount)
        var runningY = 0
        for (r in 0 until rowCount) {
            var maxRowH = 0
            for (c in 0 until colCount) {
                val h = placeables[r][c].height
                if (h > maxRowH) maxRowH = h
            }
            rowHeights[r] = maxRowH
            rowOffsetsY[r] = runningY
            runningY += maxRowH
        }
        val tableHeight = runningY

        onMeasured?.invoke(
            MarkdownTableGridMetrics(
                colWidths = colWidths,
                colOffsetsX = colOffsetsX,
                rowHeights = rowHeights,
                rowOffsetsY = rowOffsetsY,
                tableWidth = tableWidth,
                tableHeight = tableHeight,
                hasHeader = hasHeader
            )
        )

        return layout(tableWidth, tableHeight) {
            for (r in 0 until rowCount) {
                val y = rowOffsetsY[r]
                for (c in 0 until colCount) {
                    placeables[r][c].placeRelative(x = colOffsetsX[c], y = y)
                }
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int
    ): Int {
        if (rowCount <= 0 || colCount <= 0 || measurables.size < rowCount * colCount) return 0
        return resolveColumnWidths(measurables, viewportWidthPx = 0).sum()
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int
    ): Int = minIntrinsicWidth(measurables, height)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int
    ): Int {
        if (rowCount <= 0 || colCount <= 0 || measurables.size < rowCount * colCount) return 0
        val viewportPx = if (width == Constraints.Infinity || width <= 0) 0 else width
        val colWidths = resolveColumnWidths(measurables, viewportWidthPx = viewportPx)
        var totalHeight = 0
        for (r in 0 until rowCount) {
            var rowH = 0
            for (c in 0 until colCount) {
                val h = measurables[r * colCount + c].minIntrinsicHeight(colWidths[c])
                if (h > rowH) rowH = h
            }
            totalHeight += rowH
        }
        return totalHeight
    }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int
    ): Int = minIntrinsicHeight(measurables, width)
}

/**
 * Serializes a parsed [MdBlock.Table] back into clean, paste-ready GFM Markdown for one-tap copy.
 */
internal fun serializeMarkdownTable(table: MdBlock.Table): String {
    val normalized = normalizeMarkdownTable(table)
    if (normalized.colCount == 0) return ""

    val lines = ArrayList<String>(normalized.allRows.size + 1)

    val headerRow = if (normalized.hasHeader) {
        normalized.allRows.first()
    } else {
        List(normalized.colCount) { c -> MdTableCell(emptyList(), normalized.columnAlignments[c]) }
    }
    lines.add(
        headerRow.joinToString(separator = " | ", prefix = "| ", postfix = " |") { cell ->
            serializeTableCellInlines(cell.inlines)
        }
    )

    lines.add(
        normalized.columnAlignments.joinToString(separator = " | ", prefix = "| ", postfix = " |") { align ->
            when (align) {
                MdTableAlignment.LEFT -> "---"
                MdTableAlignment.CENTER -> ":---:"
                MdTableAlignment.RIGHT -> "---:"
            }
        }
    )

    val bodyStartIdx = if (normalized.hasHeader) 1 else 0
    for (r in bodyStartIdx until normalized.allRows.size) {
        lines.add(
            normalized.allRows[r].joinToString(separator = " | ", prefix = "| ", postfix = " |") { cell ->
                serializeTableCellInlines(cell.inlines)
            }
        )
    }

    return lines.joinToString(separator = "\n")
}

private fun serializeTableCellInlines(inlines: List<MdInline>): String {
    val sb = StringBuilder()
    fun appendList(nodes: List<MdInline>) {
        for (node in nodes) {
            when (node) {
                is MdInline.Text -> {
                    sb.append(
                        node.value
                            .replace("|", "\\|")
                            .replace("\r\n", "<br>")
                            .replace("\n", "<br>")
                    )
                }
                is MdInline.Bold -> {
                    sb.append("**")
                    appendList(node.children)
                    sb.append("**")
                }
                is MdInline.Italic -> {
                    sb.append("*")
                    appendList(node.children)
                    sb.append("*")
                }
                is MdInline.Strikethrough -> {
                    sb.append("~~")
                    appendList(node.children)
                    sb.append("~~")
                }
                is MdInline.Code -> {
                    val escaped = node.literal.replace("|", "\\|")
                    if (escaped.contains('`')) {
                        sb.append("`` ").append(escaped).append(" ``")
                    } else {
                        sb.append('`').append(escaped).append('`')
                    }
                }
                is MdInline.Link -> {
                    sb.append('[')
                    appendList(node.children)
                    sb.append("](").append(node.url).append(')')
                }
                is MdInline.Citation -> sb.append("[来源").append(node.number).append(']')
                is MdInline.InlineMath -> sb.append('$').append(node.segment.rawLatex.replace("|", "\\|")).append('$')
                MdInline.LineBreak -> sb.append("<br>")
            }
        }
    }
    appendList(inlines)
    return sb.toString().trim()
}

private fun MdTableAlignment.toTableTextAlign(): TextAlign = when (this) {
    MdTableAlignment.LEFT -> TextAlign.Start
    MdTableAlignment.CENTER -> TextAlign.Center
    MdTableAlignment.RIGHT -> TextAlign.End
}

private fun MdTableAlignment.toTableCellAlignment(): Alignment = when (this) {
    MdTableAlignment.LEFT -> Alignment.TopStart
    MdTableAlignment.CENTER -> Alignment.TopCenter
    MdTableAlignment.RIGHT -> Alignment.TopEnd
}

/**
 * High-density, Claude/ChatGPT-caliber Markdown table card built with pure Jetpack Compose:
 * - Single custom [Layout] unifying header and body column widths and row heights
 * - Unified [horizontalScroll] so header fill, dividers, and cell borders never misalign
 * - Right-edge soft fade hint when horizontally scrollable (`scrollState.canScrollForward`)
 * - Minimal top-outer "Copy" button matching [CodeBlockCard] interaction polish
 */
@Composable
internal fun MarkdownTableCard(
    table: MdBlock.Table,
    colors: GeminiColorTokens,
    modifier: Modifier = Modifier,
    cellContent: @Composable (cell: MdTableCell, style: TextStyle, isHeader: Boolean) -> Unit
) {
    val normalized = remember(table) { normalizeMarkdownTable(table) }
    if (normalized.colCount == 0 || normalized.allRows.isEmpty()) return

    val rawMarkdownTable = remember(table) { serializeMarkdownTable(table) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember(rawMarkdownTable) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val bodyTextStyle = MaterialTheme.typography.bodyLarge
    val cellBaseStyle = remember(bodyTextStyle, colors.textPrimary) {
        resolveTableCellTextStyle(bodyTextStyle, colors.textPrimary)
    }
    val headerBaseStyle = remember(cellBaseStyle, colors.textPrimary) {
        resolveTableHeaderTextStyle(cellBaseStyle, colors.textPrimary)
    }

    val scrollState = rememberScrollState()
    val canScrollForward by remember(scrollState) {
        derivedStateOf { scrollState.canScrollForward }
    }
    val scrollFadeAlphaState = animateFloatAsState(
        targetValue = if (canScrollForward) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "markdownTableScrollFade"
    )

    val metricsHolder = remember { TableGridMetricsHolder() }
    val rowCount = normalized.allRows.size
    val colCount = normalized.colCount
    val hasHeader = normalized.hasHeader

    val measurePolicy = remember(rowCount, colCount, hasHeader) {
        createMarkdownTableMeasurePolicy(
            rowCount = rowCount,
            colCount = colCount,
            hasHeader = hasHeader,
            onMeasured = { metricsHolder.metrics = it }
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Minimal top-outer copy action matching CodeBlockCard's copy interaction
        DisableSelection {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(rawMarkdownTable))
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

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(TABLE_CARD_CORNER_RADIUS),
            color = colors.bgChatCard,
            border = BorderStroke(TABLE_OUTER_BORDER_WIDTH, colors.borderSubtle)
        ) {
            Layout(
                content = {
                    for (r in 0 until rowCount) {
                        val isHeader = hasHeader && r == 0
                        val rowCells = normalized.allRows[r]
                        val baseStyle = if (isHeader) headerBaseStyle else cellBaseStyle
                        for (c in 0 until colCount) {
                            val cell = rowCells[c]
                            val colAlign = normalized.columnAlignments[c]
                            val effectiveStyle = baseStyle.copy(
                                textAlign = colAlign.toTableTextAlign()
                            )
                            Box(
                                modifier = Modifier.padding(
                                    horizontal = TABLE_CELL_HORIZONTAL_PADDING,
                                    vertical = TABLE_CELL_VERTICAL_PADDING
                                ),
                                contentAlignment = colAlign.toTableCellAlignment()
                            ) {
                                cellContent(cell, effectiveStyle, isHeader)
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    // Drawn in viewport coordinates (before horizontalScroll) so the fade hint
                    // stays pinned to the card's right edge while the grid scrolls beneath it.
                    .drawWithContent {
                        drawContent()
                        val fadeAlpha = scrollFadeAlphaState.value
                        if (fadeAlpha > 0.001f && size.width > 0f && size.height > 0f) {
                            val fadeWidthPx = TABLE_SCROLL_FADE_WIDTH.toPx().coerceAtMost(size.width)
                            val startX = size.width - fadeWidthPx
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        colors.bgCanvas.copy(alpha = TABLE_SCROLL_FADE_ALPHA * fadeAlpha)
                                    ),
                                    startX = startX,
                                    endX = size.width
                                ),
                                topLeft = Offset(startX, 0f),
                                size = Size(fadeWidthPx, size.height)
                            )
                        }
                    }
                    .horizontalScroll(scrollState)
                    // Drawn in full tableWidth coordinates (after horizontalScroll) so header fill,
                    // horizontal row dividers, and subtle vertical column lines stay 100% aligned.
                    .drawBehind {
                        // Capture `normalized` so streaming cell updates always invalidate grid chrome.
                        if (normalized.colCount <= 0) return@drawBehind
                        val metrics = metricsHolder.metrics ?: return@drawBehind
                        val fullW = metrics.tableWidth.toFloat()
                        val fullH = metrics.tableHeight.toFloat()
                        if (fullW <= 0f || fullH <= 0f) return@drawBehind

                        if (metrics.hasHeader && metrics.headerBackgroundHeight > 0) {
                            drawRect(
                                color = colors.bgCodeHeader,
                                topLeft = Offset.Zero,
                                size = Size(fullW, metrics.headerBackgroundHeight.toFloat())
                            )
                        }

                        val rowStrokePx = TABLE_ROW_DIVIDER_WIDTH.toPx()
                        for (r in 1 until metrics.rowOffsetsY.size) {
                            val y = metrics.rowOffsetsY[r].toFloat()
                            drawLine(
                                color = colors.borderSubtle,
                                start = Offset(0f, y),
                                end = Offset(fullW, y),
                                strokeWidth = rowStrokePx
                            )
                        }

                        val colStrokePx = TABLE_COL_DIVIDER_WIDTH.toPx()
                        val colLineColor = colors.textPrimary.copy(alpha = TABLE_COL_DIVIDER_ALPHA)
                        for (c in 1 until metrics.colOffsetsX.size) {
                            val x = metrics.colOffsetsX[c].toFloat()
                            drawLine(
                                color = colLineColor,
                                start = Offset(x, 0f),
                                end = Offset(x, fullH),
                                strokeWidth = colStrokePx
                            )
                        }
                    },
                measurePolicy = measurePolicy
            )
        }
    }
}
