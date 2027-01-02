package com.geminidesktop.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.markdown.MarkdownTableGridMetrics
import com.geminidesktop.android.ui.markdown.MdBlock
import com.geminidesktop.android.ui.markdown.MdInline
import com.geminidesktop.android.ui.markdown.MdTableAlignment
import com.geminidesktop.android.ui.markdown.TABLE_CELL_HORIZONTAL_PADDING
import com.geminidesktop.android.ui.markdown.TABLE_CELL_VERTICAL_PADDING
import com.geminidesktop.android.ui.markdown.TABLE_LINE_HEIGHT_MULTIPLIER
import com.geminidesktop.android.ui.markdown.TABLE_MAX_COL_WIDTH
import com.geminidesktop.android.ui.markdown.TABLE_MIN_COL_WIDTH
import com.geminidesktop.android.ui.markdown.computeTableColumnWidths
import com.geminidesktop.android.ui.markdown.createMarkdownTableMeasurePolicy
import com.geminidesktop.android.ui.markdown.normalizeMarkdownTable
import com.geminidesktop.android.ui.markdown.parseMarkdownDocument
import com.geminidesktop.android.ui.markdown.resolveTableCellTextStyle
import com.geminidesktop.android.ui.markdown.resolveTableHeaderTextStyle
import com.geminidesktop.android.ui.markdown.serializeMarkdownTable
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pure KMP commonTest layout & alignment verification suite for the pure-Compose Markdown table.
 */
class MarkdownTableLayoutTest {

    private data class PlacedCellRecord(
        val row: Int,
        val col: Int,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int
    )

    private class FakeWrappingCellMeasurable(
        val row: Int,
        val col: Int,
        private val naturalContentWidthPx: Int,
        private val lineHeightPx: Int,
        private val horizontalPaddingPx: Int,
        private val verticalPaddingPx: Int,
        private val minLines: Int = 1,
        private val placementRecorder: MutableList<PlacedCellRecord>
    ) : Measurable {

        override val parentData: Any? = null

        override fun minIntrinsicWidth(height: Int): Int =
            minOf(naturalContentWidthPx, 24) + horizontalPaddingPx

        override fun maxIntrinsicWidth(height: Int): Int =
            naturalContentWidthPx + horizontalPaddingPx

        override fun minIntrinsicHeight(width: Int): Int =
            computeHeightForWidth(width)

        override fun maxIntrinsicHeight(width: Int): Int =
            computeHeightForWidth(width)

        private fun computeHeightForWidth(totalWidth: Int): Int {
            val availContentWidth = if (totalWidth == Constraints.Infinity || totalWidth <= 0) {
                Int.MAX_VALUE
            } else {
                max(1, totalWidth - horizontalPaddingPx)
            }
            val lines = if (naturalContentWidthPx <= 0) {
                minLines
            } else {
                max(minLines, ceil(naturalContentWidthPx.toDouble() / availContentWidth.toDouble()).toInt())
            }
            return lines * lineHeightPx + verticalPaddingPx
        }

        override fun measure(constraints: Constraints): Placeable {
            val measuredW = when {
                constraints.hasFixedWidth -> constraints.maxWidth
                constraints.hasBoundedWidth -> (naturalContentWidthPx + horizontalPaddingPx)
                    .coerceIn(constraints.minWidth, constraints.maxWidth)
                else -> max(constraints.minWidth, naturalContentWidthPx + horizontalPaddingPx)
            }
            val measuredH = computeHeightForWidth(measuredW)
                .coerceIn(constraints.minHeight, constraints.maxHeight)

            return object : Placeable() {
                init {
                    measuredSize = androidx.compose.ui.unit.IntSize(measuredW, measuredH)
                }

                override fun get(alignmentLine: AlignmentLine): Int = AlignmentLine.Unspecified

                override fun placeAt(
                    position: IntOffset,
                    zIndex: Float,
                    layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)?
                ) {
                    placementRecorder.add(
                        PlacedCellRecord(
                            row = row,
                            col = col,
                            x = position.x,
                            y = position.y,
                            width = measuredW,
                            height = measuredH
                        )
                    )
                }
            }
        }
    }

    private class FakeMeasureScope(
        override val density: Float = 3f,
        override val fontScale: Float = 1f,
        override val layoutDirection: LayoutDirection = LayoutDirection.Ltr
    ) : MeasureScope {
        override fun layout(
            width: Int,
            height: Int,
            alignmentLines: Map<AlignmentLine, Int>,
            rulers: (androidx.compose.ui.layout.RulerScope.() -> Unit)?,
            placementBlock: Placeable.PlacementScope.() -> Unit
        ): MeasureResult = object : MeasureResult {
            override val width: Int = width
            override val height: Int = height
            override val alignmentLines: Map<AlignmentLine, Int> = alignmentLines
            override fun placeChildren() {
                val scope = object : Placeable.PlacementScope() {
                    override val parentWidth: Int = width
                    override val parentLayoutDirection: LayoutDirection = layoutDirection
                }
                scope.placementBlock()
            }
        }
    }

    private data class LayoutExecutionResult(
        val measureResult: MeasureResult,
        val metrics: MarkdownTableGridMetrics,
        val placements: List<PlacedCellRecord>
    )

    private fun runTableMeasurePolicy(
        cellContentWidthsDp: List<List<Int>>,
        viewportWidthDp: Int,
        hasHeader: Boolean = true,
        density: Float = 3f,
        simulateHorizontalScrollConstraints: Boolean = true
    ): LayoutExecutionResult {
        val scope = FakeMeasureScope(density = density)
        val rowCount = cellContentWidthsDp.size
        val colCount = cellContentWidthsDp.first().size
        val hPadPx = (TABLE_CELL_HORIZONTAL_PADDING.value * 2f * density).roundToInt()
        val vPadPx = (TABLE_CELL_VERTICAL_PADDING.value * 2f * density).roundToInt()
        val lineHeightPx = (20f * density).roundToInt()
        val viewportWidthPx = (viewportWidthDp * density).roundToInt()

        val placements = mutableListOf<PlacedCellRecord>()
        val measurables = mutableListOf<Measurable>()
        for (r in 0 until rowCount) {
            for (c in 0 until colCount) {
                measurables.add(
                    FakeWrappingCellMeasurable(
                        row = r,
                        col = c,
                        naturalContentWidthPx = (cellContentWidthsDp[r][c] * density).roundToInt(),
                        lineHeightPx = lineHeightPx,
                        horizontalPaddingPx = hPadPx,
                        verticalPaddingPx = vPadPx,
                        placementRecorder = placements
                    )
                )
            }
        }

        var capturedMetrics: MarkdownTableGridMetrics? = null
        val policy = createMarkdownTableMeasurePolicy(
            rowCount = rowCount,
            colCount = colCount,
            hasHeader = hasHeader,
            intrinsicSafetySlackPx = 0,
            onMeasured = { capturedMetrics = it }
        )

        val constraints = if (simulateHorizontalScrollConstraints) {
            Constraints(
                minWidth = viewportWidthPx,
                maxWidth = Constraints.Infinity,
                minHeight = 0,
                maxHeight = Constraints.Infinity
            )
        } else {
            Constraints(
                minWidth = 0,
                maxWidth = viewportWidthPx,
                minHeight = 0,
                maxHeight = Constraints.Infinity
            )
        }

        val result = with(policy) { scope.measure(measurables, constraints) }
        result.placeChildren()
        return LayoutExecutionResult(
            measureResult = result,
            metrics = requireNotNull(capturedMetrics) { "Expected table grid metrics callback" },
            placements = placements
        )
    }

    private fun estimateInlineWidthDp(inlines: List<MdInline>, isHeader: Boolean): Int {
        var totalDp = 0f
        val baseCharDp = if (isHeader) 14.5f else 13.5f
        fun walk(list: List<MdInline>, weightBoost: Float) {
            for (node in list) {
                when (node) {
                    is MdInline.Text -> {
                        for (ch in node.value) {
                            totalDp += if (ch.code > 0x7F) {
                                baseCharDp * weightBoost
                            } else {
                                baseCharDp * 0.56f * weightBoost
                            }
                        }
                    }
                    is MdInline.Bold -> walk(node.children, weightBoost * 1.08f)
                    is MdInline.Italic -> walk(node.children, weightBoost)
                    is MdInline.Strikethrough -> walk(node.children, weightBoost)
                    is MdInline.Code -> totalDp += node.literal.length * 8.2f + 12f
                    is MdInline.Link -> walk(node.children, weightBoost)
                    is MdInline.Citation -> totalDp += 44f
                    is MdInline.InlineMath -> totalDp += max(22f, node.segment.rawLatex.length * 7.8f)
                    MdInline.LineBreak -> Unit
                }
            }
        }
        walk(inlines, 1.0f)
        return ceil(totalDp).toInt()
    }

    private fun assertStrictGridColumnAlignment(
        exec: LayoutExecutionResult,
        rowCount: Int,
        colCount: Int
    ) {
        assertEquals(rowCount * colCount, exec.placements.size)
        val byPos = exec.placements.associateBy { it.row to it.col }

        for (c in 0 until colCount) {
            val expectedX = exec.metrics.colOffsetsX[c]
            val expectedW = exec.metrics.colWidths[c]
            for (r in 0 until rowCount) {
                val cell = requireNotNull(byPos[r to c]) { "Missing cell ($r, $c)" }
                assertEquals(expectedW, cell.width, "Column $c width mismatch at row $r")
                assertEquals(expectedX, cell.x, "Column $c X-origin mismatch at row $r")
                assertEquals(exec.metrics.rowOffsetsY[r], cell.y, "Row $r Y-origin mismatch at col $c")
            }
        }

        for (c in 1 until colCount) {
            assertEquals(
                exec.metrics.colOffsetsX[c - 1] + exec.metrics.colWidths[c - 1],
                exec.metrics.colOffsetsX[c]
            )
        }
        assertEquals(exec.metrics.colWidths.sum(), exec.metrics.tableWidth)
        assertEquals(exec.metrics.tableWidth, exec.measureResult.width)
        assertEquals(exec.metrics.rowHeights.sum(), exec.metrics.tableHeight)
        assertEquals(exec.metrics.tableHeight, exec.measureResult.height)
    }

    @Test
    fun shortTable_expandsProportionallyToExactViewportWidthWithNoRightWhitespace() {
        val exec = runTableMeasurePolicy(
            cellContentWidthsDp = listOf(
                listOf(36, 48, 42),
                listOf(40, 84, 52),
                listOf(32, 68, 48)
            ),
            viewportWidthDp = 360,
            density = 3f
        )

        val expectedViewportPx = 360 * 3
        assertEquals(
            expectedViewportPx,
            exec.metrics.tableWidth,
            "Short table must fill exact viewport width without trailing blank space"
        )
        assertEquals(expectedViewportPx, exec.measureResult.width)
        assertEquals(expectedViewportPx, exec.metrics.headerBackgroundWidth)
        assertTrue(
            exec.metrics.colWidths[1] > exec.metrics.colWidths[0],
            "Middle column (wider content) must receive more proportional width than narrow col 0"
        )
        assertStrictGridColumnAlignment(exec, rowCount = 3, colCount = 3)
    }

    @Test
    fun wideTable_locksTableWidthForHorizontalScrollAndAlignsHeaderAndAllRows() {
        val exec = runTableMeasurePolicy(
            cellContentWidthsDp = listOf(
                listOf(60, 70, 90, 80, 110),
                listOf(95, 130, 160, 140, 220),
                listOf(80, 115, 145, 125, 195)
            ),
            viewportWidthDp = 360,
            density = 3f
        )

        val viewportPx = 360 * 3
        val minColPx = (TABLE_MIN_COL_WIDTH.value * 3f).roundToInt()
        val maxColPx = (TABLE_MAX_COL_WIDTH.value * 3f).roundToInt()

        assertTrue(
            exec.metrics.tableWidth > viewportPx,
            "Wide table total width (${exec.metrics.tableWidth}) must exceed viewport ($viewportPx)"
        )
        assertEquals(
            exec.metrics.tableWidth,
            exec.metrics.headerBackgroundWidth,
            "Header background must span the ENTIRE scrollable tableWidth so scrolling right never leaves blank header"
        )
        for (c in exec.metrics.colWidths.indices) {
            assertTrue(exec.metrics.colWidths[c] >= minColPx, "Column $c must be >= minColWidth ($minColPx)")
            assertTrue(exec.metrics.colWidths[c] <= maxColPx, "Column $c must be <= maxColWidth ($maxColPx)")
        }
        assertStrictGridColumnAlignment(exec, rowCount = 3, colCount = 5)
    }

    @Test
    fun goldChannelComparisonTable_shortHeadersAndLongBodySentences_zeroVerticalSqueezing() {
        val markdown = """
            | 渠道 | 费率 | 流动性 | 门槛 | 核心优缺点与适用场景 |
            | :--- | :---: | :---: | ---: | :--- |
            | 银行积存金 | 约 0.5% | 高 | 1克起 | 银行背书安全性高，支持定投与兑换实物金条，但卖出点差略高于场内 ETF。 |
            | 黄金 ETF | 约 0.05% | 极高 | 约 500元 | 紧密跟踪上海金交所 Au99.99 现货价格，T+0/T+1 交易便捷、无存储损耗，适合证券账户中短线配置。 |
            | 实物金条 | 1%~3% | 中 | 10克起 | 具备极端避险属性与真实持有感，但回购折价明显、存在保管与鉴定成本。 |
            | 品牌首饰金 | 15%~25% | 低 | 不限 | 含高额工艺费与品牌溢价，主打佩戴装饰价值，投资性价比最低。 |
        """.trimIndent()

        val blocks = parseMarkdownDocument(markdown)
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        val normalized = normalizeMarkdownTable(table)

        assertEquals(5, normalized.colCount)
        assertTrue(normalized.hasHeader)
        assertEquals(5, normalized.allRows.size)
        assertEquals(
            listOf(
                MdTableAlignment.LEFT,
                MdTableAlignment.CENTER,
                MdTableAlignment.CENTER,
                MdTableAlignment.RIGHT,
                MdTableAlignment.LEFT
            ),
            normalized.columnAlignments
        )

        val widthsDp = normalized.allRows.mapIndexed { rIdx, row ->
            row.map { cell -> estimateInlineWidthDp(cell.inlines, isHeader = (rIdx == 0)) }
        }
        val density = 3f
        val exec = runTableMeasurePolicy(
            cellContentWidthsDp = widthsDp,
            viewportWidthDp = 360,
            hasHeader = true,
            density = density
        )

        val minColPx = (TABLE_MIN_COL_WIDTH.value * density).roundToInt()
        val maxColPx = (TABLE_MAX_COL_WIDTH.value * density).roundToInt()

        for (c in 0 until 5) {
            assertTrue(
                exec.metrics.colWidths[c] >= minColPx,
                "Column $c width ${exec.metrics.colWidths[c]} must be >= minColWidth $minColPx"
            )
            assertTrue(
                exec.metrics.colWidths[c] <= maxColPx,
                "Column $c width ${exec.metrics.colWidths[c]} must be <= maxColWidth $maxColPx"
            )
        }

        assertEquals(maxColPx, exec.metrics.colWidths[4])
        assertTrue(
            exec.metrics.rowHeights[1] > exec.metrics.rowHeights[0] &&
                exec.metrics.rowHeights[2] > exec.metrics.rowHeights[0],
            "Body rows with long sentences must wrap taller than single-line header row"
        )
        assertStrictGridColumnAlignment(exec, rowCount = 5, colCount = 5)
    }

    @Test
    fun richInlineCells_boldCodeAndLatex_parsedAlignedAndSerializedCleanly() {
        val d = "$"
        val markdown = """
            | 指标 | 公式 | 代码标识 | 说明 |
            | :--- | :---: | :---: | :--- |
            | **时间复杂度** | ${d}O(n \log n)${d} | `mergeSort(arr)` | 稳定排序，**最坏情况**仍为 ${d}O(n \log n)${d} |
            | **欧拉恒等式** | ${d}e^{i\pi} + 1 = 0${d} | `Complex.exp(I * PI)` | 连接五大数学常数，包含 `PI` 与 **复指数** |
        """.trimIndent()

        val blocks = parseMarkdownDocument(markdown)
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        val normalized = normalizeMarkdownTable(table)

        assertEquals(4, normalized.colCount)
        assertEquals(3, normalized.allRows.size)

        val row1 = normalized.allRows[1]
        assertTrue(row1[0].inlines.any { it is MdInline.Bold })
        assertTrue(row1[1].inlines.any { it is MdInline.InlineMath })
        assertTrue(row1[2].inlines.any { it is MdInline.Code })
        assertTrue(row1[3].inlines.any { it is MdInline.Bold })
        assertTrue(row1[3].inlines.any { it is MdInline.InlineMath })

        val widthsDp = normalized.allRows.mapIndexed { rIdx, row ->
            row.map { cell -> estimateInlineWidthDp(cell.inlines, isHeader = (rIdx == 0)) }
        }
        val exec = runTableMeasurePolicy(
            cellContentWidthsDp = widthsDp,
            viewportWidthDp = 360,
            hasHeader = true,
            density = 3f
        )
        assertStrictGridColumnAlignment(exec, rowCount = 3, colCount = 4)

        val serialized = serializeMarkdownTable(table)
        val lines = serialized.lines()
        assertEquals(4, lines.size)
        assertTrue(lines[0].contains("| 指标 | 公式 | 代码标识 | 说明 |"))
        assertTrue(lines[1].contains("| --- | :---: | :---: | --- |"))
        assertTrue(lines[2].contains("**时间复杂度**"))
        assertTrue(lines[2].contains("${d}O(n \\log n)${d}"))
        assertTrue(lines[2].contains("`mergeSort(arr)`"))
        assertTrue(lines[3].contains("${d}e^{i\\pi} + 1 = 0${d}"))
    }

    @Test
    fun tableTypography_scalesDown2SpWith13SpFloorAnd145xLineHeight() {
        val color = Color(0xFF1A1A19)

        val mdStyle = resolveTableCellTextStyle(
            bodyTextStyle = TextStyle(fontSize = 15.5.sp, lineHeight = 25.5.sp),
            textColor = color
        )
        assertEquals(13.5f, mdStyle.fontSize.value, 0.01f)
        assertEquals(13.5f * TABLE_LINE_HEIGHT_MULTIPLIER, mdStyle.lineHeight.value, 0.01f)

        val smStyle = resolveTableCellTextStyle(
            bodyTextStyle = TextStyle(fontSize = 14.5.sp, lineHeight = 24.sp),
            textColor = color
        )
        assertEquals(13.0f, smStyle.fontSize.value, 0.01f, "Table font must never drop below 13.sp")
        assertEquals(13.0f * TABLE_LINE_HEIGHT_MULTIPLIER, smStyle.lineHeight.value, 0.01f)

        val headerStyle = resolveTableHeaderTextStyle(mdStyle, color)
        assertEquals(FontWeight.SemiBold, headerStyle.fontWeight)
        assertEquals(mdStyle.fontSize, headerStyle.fontSize)
        assertEquals(color, headerStyle.color)
    }

    @Test
    fun computeTableColumnWidths_handlesExactIntegerRoundingOnShortTables() {
        val widths = computeTableColumnWidths(
            cellIntrinsicWidthsPx = listOf(
                intArrayOf(100, 100, 100)
            ),
            colCount = 3,
            minColWidthPx = 228,
            maxColWidthPx = 630,
            viewportWidthPx = 1000
        )
        assertEquals(1000, widths.sum(), "Sum must match viewportWidthPx to the exact pixel")
        assertTrue(widths.all { it in 333..334 })
    }

    @Test
    fun measurePolicy_supportsIntrinsicHeightQueriesForBlockquoteNesting() {
        val scope = FakeMeasureScope(density = 3f)
        val placements = mutableListOf<PlacedCellRecord>()
        val hPadPx = (TABLE_CELL_HORIZONTAL_PADDING.value * 2f * 3f).roundToInt()
        val vPadPx = (TABLE_CELL_VERTICAL_PADDING.value * 2f * 3f).roundToInt()
        val lineHeightPx = 60
        val measurables: List<IntrinsicMeasurable> = listOf(
            FakeWrappingCellMeasurable(0, 0, 120, lineHeightPx, hPadPx, vPadPx, placementRecorder = placements),
            FakeWrappingCellMeasurable(0, 1, 180, lineHeightPx, hPadPx, vPadPx, placementRecorder = placements),
            FakeWrappingCellMeasurable(1, 0, 120, lineHeightPx, hPadPx, vPadPx, placementRecorder = placements),
            FakeWrappingCellMeasurable(1, 1, 900, lineHeightPx, hPadPx, vPadPx, placementRecorder = placements)
        )
        val policy = createMarkdownTableMeasurePolicy(
            rowCount = 2,
            colCount = 2,
            hasHeader = true,
            intrinsicSafetySlackPx = 0
        )
        val intrinsicHeight = with(policy) {
            (scope as IntrinsicMeasureScope).minIntrinsicHeight(measurables, 1080)
        }
        assertTrue(intrinsicHeight > lineHeightPx * 2, "Intrinsic height must be positive and reflect wrapped rows")
    }
}
