package com.geminidesktop.android

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.markdown.MarkdownMathPreprocessor
import com.geminidesktop.android.ui.markdown.MathSelectionClipboardMapper
import com.geminidesktop.android.ui.markdown.MdBlock
import com.geminidesktop.android.ui.markdown.MdInline
import com.geminidesktop.android.ui.markdown.MdTableAlignment
import com.geminidesktop.android.ui.markdown.computeBlockSpacingDp
import com.geminidesktop.android.ui.markdown.computeInlineBaselineLayout
import com.geminidesktop.android.ui.markdown.computeInlineCodeBackgroundVerticalBounds
import com.geminidesktop.android.ui.markdown.computeInlineCodeVerticalMetrics
import com.geminidesktop.android.ui.markdown.computePlaceholderSp
import com.geminidesktop.android.ui.markdown.formatLatexToUnicode
import com.geminidesktop.android.ui.markdown.parseMarkdownDocument
import com.geminidesktop.android.ui.markdown.resolveBlockMathTextStyle
import com.geminidesktop.android.ui.markdown.resolveInlineMathTextStyle
import com.geminidesktop.android.ui.markdown.resolveListItemTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownMathPreprocessorTest {

    private val d = "$"
    private val dd = "$$"

    @Test
    fun screenshot2_matrixOrderedList_preservesBackslashesAndListNumbers() {
        val sample = """
            给你几个不同类型的矩阵示例：
            1. 普通 \(2\times2\) 矩阵：
            \[
            A=\begin{pmatrix}
            1 & 2 \\
            3 & 4
            \end{pmatrix}
            \]
            2. \(2\times2\) 旋转矩阵（逆时针 \(90^\circ\)）：
            \[
            R=\begin{pmatrix}
            0 & -1 \\
            1 & 0
            \end{pmatrix}
            \]
            3. \(3\times3\) 单位矩阵：
            \[
            I_3=\begin{pmatrix}
            1 & 0 & 0 \\
            0 & 1 & 0 \\
            0 & 0 & 1
            \end{pmatrix}
            \]
        """.trimIndent()

        val blocks = parseMarkdownDocument(sample)

        val orderedLists = blocks.filterIsInstance<MdBlock.OrderedList>()
        val mathBlocks = blocks.filterIsInstance<MdBlock.MathBlock>()

        assertEquals("Expected 3 ordered list sections separated by block math", 3, orderedLists.size)
        assertEquals(listOf(1, 2, 3), orderedLists.map { it.startNumber })

        assertEquals("Expected 3 matrix math blocks", 3, mathBlocks.size)
        assertTrue(mathBlocks[0].rawLatex.contains("""\begin{pmatrix}"""))
        assertTrue(mathBlocks[0].rawLatex.contains("""\\"""))
        assertTrue(mathBlocks[0].rawLatex.contains("""\end{pmatrix}"""))
        assertTrue(mathBlocks[2].rawLatex.contains("I_3="))
        assertFalse(mathBlocks[0].isIncomplete)

        // Verify inline math inside list items kept backslashes intact
        val item1Para = orderedLists[0].items.first().children.first() as MdBlock.Paragraph
        val item1Math = item1Para.inlines.filterIsInstance<MdInline.InlineMath>()
        assertEquals(1, item1Math.size)
        assertEquals("""2\times2""", item1Math[0].segment.rawLatex)

        val item2Para = orderedLists[1].items.first().children.first() as MdBlock.Paragraph
        val item2Math = item2Para.inlines.filterIsInstance<MdInline.InlineMath>()
        assertEquals(2, item2Math.size)
        assertEquals("""2\times2""", item2Math[0].segment.rawLatex)
        assertEquals("""90^\circ""", item2Math[1].segment.rawLatex)
    }

    @Test
    fun dollarBlockMath_singleAndMultiline_extractedProperly() {
        val sample = listOf(
            "Inline intro.",
            "",
            "${dd}E = mc^2${dd}",
            "",
            dd,
            """\int_0^\infty e^{-x^2} dx = \frac{\sqrt{\pi}}{2}""",
            dd
        ).joinToString("\n")

        val blocks = parseMarkdownDocument(sample)
        val mathBlocks = blocks.filterIsInstance<MdBlock.MathBlock>()
        assertEquals(2, mathBlocks.size)
        assertEquals("E = mc^2", mathBlocks[0].rawLatex)
        assertTrue(mathBlocks[1].rawLatex.contains("""\frac{\sqrt{\pi}}{2}"""))
    }

    @Test
    fun inlineDollarMath_respectsCurrencyGuard() {
        val sample = "Prices are ${d}5 and ${d}10 today, or ${d}100 to ${d}200, while ${d}2\\times 2${d} and ${d}E=mc^2${d} and ${d}\\alpha + \\beta${d} are math."
        val pre = MarkdownMathPreprocessor.preprocess(sample)
        val inlineSegs = pre.segments.values.filter { !it.isBlock }

        assertEquals(3, inlineSegs.size)
        assertEquals(
            listOf("""2\times 2""", "E=mc^2", """\alpha + \beta"""),
            inlineSegs.map { it.rawLatex }
        )
        assertTrue(pre.markdown.contains("${d}5 and ${d}10"))
        assertTrue(pre.markdown.contains("${d}100 to ${d}200"))
    }

    @Test
    fun codeBlocksAndInlineCode_areNeverScannedForMath() {
        val sample = listOf(
            "Here is inline code `${d}\\alpha + \\beta${d}` and `\\(x^2\\)`.",
            "",
            "```latex",
            "\\[",
            """A = \begin{pmatrix} 1 & 2 \\ 3 & 4 \end{pmatrix}""",
            "\\]",
            "${dd}E = mc^2${dd}",
            "```"
        ).joinToString("\n")

        val pre = MarkdownMathPreprocessor.preprocess(sample)
        assertTrue("Expected zero extracted math segments inside code", pre.segments.isEmpty())

        val blocks = parseMarkdownDocument(sample)
        val codeBlock = blocks.filterIsInstance<MdBlock.CodeBlock>().single()
        assertEquals("latex", codeBlock.language)
        assertTrue(codeBlock.code.contains("""\["""))
        assertTrue(codeBlock.code.contains("${dd}E = mc^2${dd}"))
    }

    @Test
    fun normalizeLatex_handlesAlignEquationAliasesAndCjkWrapping() {
        val rawAlign = """
            \begin{align*}
            \bm{x} &= \dfrac{1}{2} \implies y \in \operatorname{Re} \\
            \text{结果} &= 10 \text{ 且 中文} \tag{1} \nonumber
            \end{align*}
        """.trimIndent()

        val normalized = MarkdownMathPreprocessor.normalizeLatexForJLatexMath(rawAlign)
        assertTrue(normalized.contains("""\begin{aligned}"""))
        assertTrue(normalized.contains("""\end{aligned}"""))
        assertFalse(normalized.contains("align*"))
        assertTrue(normalized.contains("""\mathbf{x}"""))
        assertTrue(normalized.contains("""\frac{1}{2}"""))
        assertTrue(normalized.contains("""\Rightarrow"""))
        assertTrue(normalized.contains("""\mathrm{Re}"""))
        assertFalse(normalized.contains("""\nonumber"""))
        assertFalse(normalized.contains("""\tag{"""))
        assertTrue(normalized.contains("""\quad (1)"""))

        val bareCjk = MarkdownMathPreprocessor.normalizeLatexForJLatexMath("""面积 = \pi r^2""")
        assertEquals("""\text{面积} = \pi r^2""", bareCjk)

        val eq = MarkdownMathPreprocessor.normalizeLatexForJLatexMath("""\begin{equation}a+b=c\end{equation}""")
        assertEquals("a+b=c", eq)
    }

    @Test
    fun standaloneEnvironments_extractedAsMathBlocks() {
        val sample = """
            推导如下：
            \begin{align*}
            a &= 1 + 2 \\
            &= 3
            \end{align*}
            完成。
        """.trimIndent()

        val blocks = parseMarkdownDocument(sample)
        val mathBlocks = blocks.filterIsInstance<MdBlock.MathBlock>()
        assertEquals(1, mathBlocks.size)
        assertTrue(mathBlocks[0].normalizedLatex.contains("""\begin{aligned}"""))
        assertFalse(mathBlocks[0].isIncomplete)
    }

    @Test
    fun incompleteStreamingBlock_markedIncompleteWithoutCrash() {
        val streaming = "正在输出：\n\\[\nA = \\begin{pmatrix}\n1 & 2"
        val blocks = parseMarkdownDocument(streaming)
        val math = blocks.filterIsInstance<MdBlock.MathBlock>().single()
        assertTrue(math.isIncomplete)
        assertTrue(math.rawLatex.contains("""\begin{pmatrix}"""))
    }

    @Test
    fun commonmarkGfmAst_handlesNestedStylesTablesTasksQuotesAndCitations() {
        val sample = listOf(
            "# 标题含 ${d}\\pi${d}",
            "",
            "这是 **粗体 `code` 和 ${d}x^2${d}** 以及 [来源1] 还有 ~~删除线~~。",
            "",
            "| 名称 | 表达式 | 得分 |",
            "| :--- | :---: | ---: |",
            "| 欧拉 | ${d}e^{i\\pi}+1=0${d} | 100 |",
            "",
            "- [x] 已完成任务",
            "- [ ] 待办任务",
            "",
            "> 引用段落 [来源2]",
            "> \\[",
            "> y = ax + b",
            "> \\]"
        ).joinToString("\n")

        val blocks = parseMarkdownDocument(sample)

        val heading = blocks.filterIsInstance<MdBlock.Heading>().single()
        assertEquals(1, heading.level)
        assertTrue(heading.inlines.any { it is MdInline.InlineMath })

        val para = blocks.filterIsInstance<MdBlock.Paragraph>().single()
        val bold = para.inlines.filterIsInstance<MdInline.Bold>().single()
        assertTrue(bold.children.any { it is MdInline.Code && it.literal == "code" })
        assertTrue(bold.children.any { it is MdInline.InlineMath && it.segment.rawLatex == "x^2" })
        assertTrue(para.inlines.any { it is MdInline.Citation && it.number == 1 })
        assertTrue(para.inlines.any { it is MdInline.Strikethrough })

        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(3, table.headers.size)
        assertEquals(
            listOf(MdTableAlignment.LEFT, MdTableAlignment.CENTER, MdTableAlignment.RIGHT),
            table.headers.map { it.alignment }
        )
        assertTrue(table.rows[0][1].inlines.any { it is MdInline.InlineMath })

        val bulletList = blocks.filterIsInstance<MdBlock.BulletList>().single()
        assertEquals(true, bulletList.items[0].checked)
        assertEquals(false, bulletList.items[1].checked)

        val quote = blocks.filterIsInstance<MdBlock.BlockQuote>().single()
        assertTrue(quote.children.any { it is MdBlock.MathBlock })

        val fallback = formatLatexToUnicode("""A=\begin{pmatrix}1 & 2 \\ 3 & 4\end{pmatrix}""")
        assertTrue(fallback.contains("[ 1  2 ; 3  4 ]"))
    }

    @Test
    fun mathSelectionClipboardMapper_expandsSingleBlockMixedAndPlainText() {
        val blockSentinel = MathSelectionClipboardMapper.sentinelForIndex(0)
        val inlineSentinel = MathSelectionClipboardMapper.sentinelForIndex(1)
        assertEquals('\uE100', blockSentinel)
        assertEquals('\uE101', inlineSentinel)

        val matrixRaw = """U=\begin{pmatrix}1&2&3\\0&4&5\\0&0&6\end{pmatrix}"""
        val blockFormatted = MathSelectionClipboardMapper.formatBlockCopyText("  $matrixRaw  ")
        val inlineFormatted = MathSelectionClipboardMapper.formatInlineCopyText("  2\\times 2  ")
        assertEquals("${dd}$matrixRaw${dd}", blockFormatted)
        assertEquals("${d}2\\times 2${d}", inlineFormatted)

        val mapping = mapOf(
            blockSentinel to blockFormatted,
            inlineSentinel to inlineFormatted
        )

        // Single matrix sentinel -> exact block LaTeX
        assertEquals(
            "${dd}$matrixRaw${dd}",
            MathSelectionClipboardMapper.expandSentinels(blockSentinel.toString(), mapping)
        )

        // Mixed Chinese + inline sentinel + block sentinel -> all expanded accurately
        val mixed = "普通 $inlineSentinel 矩阵：\n$blockSentinel\n完成。"
        assertEquals(
            "普通 ${d}2\\times 2${d} 矩阵：\n${dd}$matrixRaw${dd}\n完成。",
            MathSelectionClipboardMapper.expandSentinels(mixed, mapping)
        )

        // Text without sentinels -> returned unchanged
        val plain = "没有任何公式哨兵的普通中文文本 123"
        assertEquals(plain, MathSelectionClipboardMapper.expandSentinels(plain, mapping))
        assertEquals(plain, MathSelectionClipboardMapper.expandSentinels(plain, emptyMap()))
    }

    @Test
    fun mathSelectionHighlightHelpers_preserveFullHeightAcrossFontScales() {
        val baseStyle = TextStyle(fontSize = 15.5.sp, lineHeight = 24.8.sp)

        val blockStyle = resolveBlockMathTextStyle(baseStyle, 17.36.sp)
        assertEquals(TextUnit.Unspecified, blockStyle.lineHeight)
        assertEquals(TextAlign.Center, blockStyle.textAlign)
        assertEquals(false, blockStyle.platformStyle?.paragraphStyle?.includeFontPadding)
        assertEquals(17.36f, blockStyle.fontSize.value, 0.001f)

        val inlineStyle = resolveInlineMathTextStyle(baseStyle)
        assertEquals(LineHeightStyle.Mode.Minimum, inlineStyle.lineHeightStyle?.mode)
        assertEquals(LineHeightStyle.Trim.None, inlineStyle.lineHeightStyle?.trim)

        // Exact linear px-to-sp mapping across system font scales
        assertEquals(100f / (2.75f * 1.0f), computePlaceholderSp(100f, 2.75f, 1.0f).value, 0.001f)
        assertEquals(100f / (2.75f * 1.15f), computePlaceholderSp(100f, 2.75f, 1.15f).value, 0.001f)
        assertEquals(100f / (3.0f * 1.3f), computePlaceholderSp(100f, 3.0f, 1.3f).value, 0.001f)
    }

    @Test
    fun inlineBaselineLayout_locksTeXBaselineAcrossSubscriptSuperscriptPlainAndFraction() {
        val lineBaseline = 100f
        val textMidlineAboveBaseline = 16.5f // e.g. -(ascent=-45 + descent=12)/2
        val padH = 6f
        val padV = 6f

        data class FormulaSample(val name: String, val width: Float, val ascent: Float, val descent: Float)
        val samples = listOf(
            FormulaSample("plain A", 28f, 35f, 0f),
            FormulaSample("subscript a_ij", 36f, 22f, 15f),
            FormulaSample("superscript A^-1", 44f, 45f, 0f),
            FormulaSample("mixed x^T A x > 0", 120f, 45f, 2f),
            FormulaSample("inline frac", 24f, 37f, 18f)
        )

        for (sample in samples) {
            val layout = computeInlineBaselineLayout(
                rawWidthPx = sample.width,
                rawAscentPx = sample.ascent,
                rawDescentPx = sample.descent,
                textMidlineAboveBaselinePx = textMidlineAboveBaseline,
                horizontalPadPx = padH,
                verticalPadPx = padV
            )
            // Compose TextCenter places totalHeight / 2 at (lineBaseline - textMidlineAboveBaseline)
            val placeholderTop = (lineBaseline - textMidlineAboveBaseline) - layout.totalHeightPx / 2f
            val landedBaseline = placeholderTop + layout.baselineFromTopPx
            assertEquals(
                "TeX baseline must lock to line baseline for ${sample.name}",
                lineBaseline,
                landedBaseline,
                0.51f
            )
            assertEquals(
                "TeX icon draw offset + raw ascent must equal baselineFromTopPx for ${sample.name}",
                layout.baselineFromTopPx,
                layout.drawOffsetYPx + sample.ascent,
                0.001f
            )
            assertTrue(
                "Bottom safety margin must be >= padV for ${sample.name}",
                layout.totalHeightPx - (layout.drawOffsetYPx + sample.ascent + sample.descent) >= padV - 0.01f
            )
            assertEquals(sample.width + padH * 2f, layout.totalWidthPx, 1f)
        }

        // Verify subscript-heavy formula gets top transparent padding while superscript-heavy gets bottom padding
        val subLayout = computeInlineBaselineLayout(36f, 22f, 15f, textMidlineAboveBaseline, padH, padV)
        assertTrue("Subscript formula should pad top to prevent floating upward", subLayout.drawOffsetYPx > padV + 10f)

        val supLayout = computeInlineBaselineLayout(44f, 45f, 0f, textMidlineAboveBaseline, padH, padV)
        val supBelow = supLayout.totalHeightPx - supLayout.baselineFromTopPx
        assertTrue("Superscript formula should pad bottom to prevent sinking downward", supBelow > padV + 5f)
    }

    @Test
    fun tallInlineMultiRowMatrix_autoPromotesToDisplayMathWithoutBreakingLists() {
        val sample = listOf(
            "- **行向量**：如 ${d}\\begin{bmatrix} 1 & 2 & 3 \\end{bmatrix}${d} 保持行内。",
            "- **列向量**：如 ${d} \\begin{bmatrix} 1 \\\\ 2 \\\\ 3 \\end{bmatrix} ${d} 只有一列。",
            "- **分段函数**：如 \\(\\begin{cases} x & x \\ge 0 \\\\ -x & x < 0 \\end{cases}\\) 定义如下。"
        ).joinToString("\n")

        val blocks = parseMarkdownDocument(sample)
        val bulletList = blocks.filterIsInstance<MdBlock.BulletList>().single()
        assertEquals("Promoting inline matrices must not shatter the bullet list", 3, bulletList.items.size)

        // Item 1: single-row matrix stays inline
        val item1Blocks = bulletList.items[0].children
        assertEquals(1, item1Blocks.size)
        val item1Para = item1Blocks[0] as MdBlock.Paragraph
        assertTrue(item1Para.inlines.any { it is MdInline.InlineMath })

        // Item 2: 3-row column vector auto-promoted to centered MathBlock inside the list item
        val item2Blocks = bulletList.items[1].children
        val item2Math = item2Blocks.filterIsInstance<MdBlock.MathBlock>().single()
        assertTrue(item2Math.rawLatex.contains("""\begin{bmatrix}"""))
        assertTrue(item2Math.rawLatex.contains("""\\"""))

        // Item 3: 2-row cases auto-promoted to centered MathBlock inside the list item
        val item3Math = bulletList.items[2].children.filterIsInstance<MdBlock.MathBlock>().single()
        assertTrue(item3Math.rawLatex.contains("""\begin{cases}"""))

        // Direct unit checks on shouldPromoteInlineToDisplayMath
        assertFalse(MarkdownMathPreprocessor.shouldPromoteInlineToDisplayMath("""\begin{bmatrix} 1 & 2 & 3 \end{bmatrix}"""))
        assertFalse(MarkdownMathPreprocessor.shouldPromoteInlineToDisplayMath("""\begin{smallmatrix} 1 & 2 \\ 3 & 4 \end{smallmatrix}"""))
        assertTrue(MarkdownMathPreprocessor.shouldPromoteInlineToDisplayMath("""\begin{smallmatrix} 1 \\ 2 \\ 3 \end{smallmatrix}"""))
        assertTrue(MarkdownMathPreprocessor.shouldPromoteInlineToDisplayMath("""\begin{pmatrix} 1 & 2 \\ 3 & 4 \end{pmatrix}"""))
    }

    @Test
    fun cjkFullwidthColonSpacing_collapsesExtraSpaceAcrossBoldAndPlainText() {
        val sample = listOf(
            "- **方阵：** 行数等于列数的矩阵。",
            "- **对角矩阵**：   主对角线外全为零。",
            "- Note: keep ASCII colon space and `方阵： 代码内保留`."
        ).joinToString("\n")

        val blocks = parseMarkdownDocument(sample)
        val list = blocks.filterIsInstance<MdBlock.BulletList>().single()

        val item1Para = list.items[0].children.single() as MdBlock.Paragraph
        val item1AfterBold = item1Para.inlines[1] as MdInline.Text
        assertEquals("行数等于列数的矩阵。", item1AfterBold.value)

        val item2Para = list.items[1].children.single() as MdBlock.Paragraph
        val item2AfterBold = item2Para.inlines[1] as MdInline.Text
        assertEquals("：主对角线外全为零。", item2AfterBold.value)

        val item3Para = list.items[2].children.single() as MdBlock.Paragraph
        val item3Text = item3Para.inlines[0] as MdInline.Text
        assertTrue(item3Text.value.startsWith("Note: keep ASCII colon space"))
        val item3Code = item3Para.inlines.filterIsInstance<MdInline.Code>().single()
        assertEquals("方阵： 代码内保留", item3Code.literal)
    }

    @Test
    fun markdownTypographyRhythm_enforcesExactBlockSpacingAndListLineHeight() {
        val bodyStyle = TextStyle(fontSize = 16.sp, lineHeight = 26.4.sp)
        val listStyle = resolveListItemTextStyle(bodyStyle)
        assertEquals(16f * 1.52f, listStyle.lineHeight.value, 0.001f)

        val para = MdBlock.Paragraph(listOf(MdInline.Text("p")))
        val h1 = MdBlock.Heading(1, listOf(MdInline.Text("h1")))
        val h2 = MdBlock.Heading(2, listOf(MdInline.Text("h2")))
        val h3 = MdBlock.Heading(3, listOf(MdInline.Text("h3")))
        val math = MdBlock.MathBlock("x=1", "x=1")
        val bullets = MdBlock.BulletList(emptyList())

        assertEquals(24.dp, computeBlockSpacingDp(para, h1))
        assertEquals(22.dp, computeBlockSpacingDp(para, h2))
        assertEquals(22.dp, computeBlockSpacingDp(bullets, h3))
        assertEquals(10.dp, computeBlockSpacingDp(h2, para))
        assertEquals(10.dp, computeBlockSpacingDp(h3, bullets))
        assertEquals(14.dp, computeBlockSpacingDp(para, math))
        assertEquals(14.dp, computeBlockSpacingDp(math, para))
        assertEquals(13.dp, computeBlockSpacingDp(para, para))
    }

    @Test
    fun inlineCodeBackgroundBounds_trimsExcessTopLeadingAndClampsToLineSlot() {
        // Simulates 16sp bodyLarge with 1.65x lineHeight (26.4sp) and 13.5sp Google Sans Code inline code
        // at 3.0 density (1sp = 3px): lineTop=0, baseline=65.4, lineBottom=79.2
        val codeFontPx = 13.5f * 3f // 40.5px
        val capHeightPx = codeFontPx * 0.716f // 29.0px (Google Sans Code capHeight/UPM)
        val descentPx = codeFontPx * 0.286f // 11.58px (Google Sans Code hhea descent/UPM)
        val metrics = computeInlineCodeVerticalMetrics(
            fontSizePx = codeFontPx,
            capHeightPx = capHeightPx,
            descentPx = descentPx
        )

        val lineTop = 0f
        val baseline = 65.4f
        val lineBottom = 79.2f
        val (rectTop, rectBottom) = computeInlineCodeBackgroundVerticalBounds(
            lineTop = lineTop,
            lineBottom = lineBottom,
            baseline = baseline,
            metrics = metrics
        )

        // Top must be pulled far down from lineTop (eliminating the ~29px excess top leading)
        assertTrue("Expected top to pull down significantly from lineTop, got $rectTop", rectTop > lineTop + 20f)
        // Top must still leave clear breathing room above the cap height
        val capTopY = baseline - capHeightPx
        val topPadAboveCap = capTopY - rectTop
        assertTrue("Expected 4..12px top padding above cap height, got $topPadAboveCap", topPadAboveCap in 4f..12f)
        // Bottom stays tightly clamped to lineBottom without overflowing
        assertTrue("Expected bottom <= lineBottom, got $rectBottom", rectBottom <= lineBottom)
        assertTrue("Expected bottom >= baseline + descentPx, got $rectBottom", rectBottom >= baseline + descentPx)

        // Line expanded by tall inline LaTeX formula: box must NOT stretch vertically with lineTop/lineBottom
        val (mathLineTop, mathLineBottom) = computeInlineCodeBackgroundVerticalBounds(
            lineTop = 0f,
            lineBottom = 140f,
            baseline = 95f,
            metrics = metrics
        )
        assertEquals(metrics.topAboveBaselinePx + metrics.bottomBelowBaselinePx, mathLineBottom - mathLineTop, 0.01f)

        // Very tight line slot: clamps safely within [lineTop, lineBottom]
        val (tightTop, tightBottom) = computeInlineCodeBackgroundVerticalBounds(
            lineTop = 50f,
            lineBottom = 70f,
            baseline = 65f,
            metrics = metrics
        )
        assertEquals(50f, tightTop, 0.001f)
        assertEquals(70f, tightBottom, 0.001f)
    }
}
