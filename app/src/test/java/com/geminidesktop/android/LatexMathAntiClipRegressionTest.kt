package com.geminidesktop.android

import com.geminidesktop.android.ui.markdown.BLOCK_SAFETY_PAD_H_PX
import com.geminidesktop.android.ui.markdown.BLOCK_SAFETY_PAD_V_PX
import com.geminidesktop.android.ui.markdown.DEFAULT_TEXT_MIDLINE_RATIO
import com.geminidesktop.android.ui.markdown.INLINE_SAFETY_PAD_PX
import com.geminidesktop.android.ui.markdown.applyZeroTrueInsets
import com.geminidesktop.android.ui.markdown.computeBlockMathLayout
import com.geminidesktop.android.ui.markdown.computeInlineBaselineLayout
import com.geminidesktop.android.ui.markdown.hasTransparentBorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.scilab.forge.jlatexmath.Box
import org.scilab.forge.jlatexmath.TeXIcon
import ru.noties.jlatexmath.awt.Color as JlmColor
import ru.noties.jlatexmath.awt.Font as JlmFont
import ru.noties.jlatexmath.awt.Graphics2D as JlmGraphics2D
import ru.noties.jlatexmath.awt.Insets as JlmInsets
import ru.noties.jlatexmath.awt.RenderingHints as JlmRenderingHints
import ru.noties.jlatexmath.awt.Stroke as JlmStroke
import ru.noties.jlatexmath.awt.font.FontRenderContext as JlmFontRenderContext
import ru.noties.jlatexmath.awt.geom.AffineTransform as JlmAffineTransform
import ru.noties.jlatexmath.awt.geom.Line2D as JlmLine2D
import ru.noties.jlatexmath.awt.geom.Rectangle2D as JlmRectangle2D
import ru.noties.jlatexmath.awt.geom.RoundRectangle2D as JlmRoundRectangle2D
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pixel-level anti-clipping and baseline regression suite for LaTeX rendering.
 *
 * Exercises the real `org.scilab.forge.jlatexmath.TeXIcon.paintIcon(...)` pipeline rasterizing
 * into an ARGB `IntArray` pixel buffer for the 7 canonical formulas prone to bottom/edge clipping:
 * - Inline: `O`, `I`, `3 \times 3`, `kI`, `a_{ij} = a_{ji}`, `A^{-1}`
 * - Block:  `\begin{bmatrix}2&0&0\\0&3&0\\0&0&-1\end{bmatrix}`
 */
class LatexMathAntiClipRegressionTest {

    private data class FormulaBoxSpec(
        val latex: String,
        val isBlock: Boolean,
        val widthEm: Float,
        val heightEm: Float,
        val depthEm: Float,
        val bottomOvershootEm: Float = 0.04f,
        val topOvershootEm: Float = 0.03f,
        val rightOvershootEm: Float = 0.04f
    )

    private val canonicalFormulas = listOf(
        FormulaBoxSpec("O", isBlock = false, widthEm = 0.78f, heightEm = 0.69f, depthEm = 0.02f, bottomOvershootEm = 0.05f),
        FormulaBoxSpec("I", isBlock = false, widthEm = 0.44f, heightEm = 0.68f, depthEm = 0.0f, rightOvershootEm = 0.06f),
        FormulaBoxSpec("""3 \times 3""", isBlock = false, widthEm = 2.15f, heightEm = 0.65f, depthEm = 0.12f),
        FormulaBoxSpec("kI", isBlock = false, widthEm = 0.96f, heightEm = 0.69f, depthEm = 0.0f, rightOvershootEm = 0.06f),
        FormulaBoxSpec("a_{ij} = a_{ji}", isBlock = false, widthEm = 3.85f, heightEm = 0.45f, depthEm = 0.34f, bottomOvershootEm = 0.07f),
        FormulaBoxSpec("A^{-1}", isBlock = false, widthEm = 1.62f, heightEm = 0.89f, depthEm = 0.0f, topOvershootEm = 0.05f),
        FormulaBoxSpec(
            """\begin{bmatrix}2&0&0\\0&3&0\\0&0&-1\end{bmatrix}""",
            isBlock = true,
            widthEm = 5.40f,
            heightEm = 2.15f,
            depthEm = 1.65f,
            bottomOvershootEm = 0.08f,
            topOvershootEm = 0.06f,
            rightOvershootEm = 0.06f
        )
    )

    /**
     * Concrete TeX `Box` representing a formula's real TeX metrics `(width, height, depth)` and
     * drawing ink across its full bounding box + realistic font overshoot (curved bases, italic
     * right overhangs, descender tails, bracket hooks) through `TeXIcon.paintIcon`.
     */
    private class InkFilledTeXBox(private val spec: FormulaBoxSpec) : Box() {
        init {
            width = spec.widthEm
            height = spec.heightEm
            depth = spec.depthEm
        }

        override fun draw(g2: JlmGraphics2D, x: Float, y: Float) {
            val left = x
            val top = y - height - spec.topOvershootEm
            val w = width + spec.rightOvershootEm
            val h = height + depth + spec.topOvershootEm + spec.bottomOvershootEm
            g2.fill(JlmRectangle2D.Float(left, top, w, h))
        }

        override fun getLastFontId(): Int = 0
    }

    private class ExposedTeXIcon(box: Box, size: Float, trueValues: Boolean) : TeXIcon(box, size, trueValues)

    /**
     * Pure-Kotlin ARGB `IntArray` implementation of JLaTeXMath's `Graphics2D` interface so we
     * execute real `TeXIcon.paintIcon` coordinates directly into a deterministic pixel buffer
     * without requiring Android runtime or `java.awt`.
     */
    private class PixelBufferJlmGraphics2D(
        val width: Int,
        val height: Int
    ) : JlmGraphics2D {
        val pixels = IntArray(width * height)
        var clippedOutOfBounds = false
            private set

        private var scaleX = 1.0
        private var scaleY = 1.0
        private var tx = 0.0
        private var ty = 0.0
        private var savedState = doubleArrayOf(1.0, 1.0, 0.0, 0.0)
        private var currentColor: JlmColor = JlmColor(0xFF1A1A19.toInt())
        private var currentFont: JlmFont? = null
        private var currentStroke: JlmStroke? = null

        override fun setColor(c: JlmColor) {
            currentColor = c
        }

        override fun getColor(): JlmColor = currentColor

        override fun scale(sx: Double, sy: Double) {
            scaleX *= sx
            scaleY *= sy
        }

        override fun translate(x: Double, y: Double) {
            tx += x * scaleX
            ty += y * scaleY
        }

        override fun fill(rect: JlmRectangle2D.Float) {
            val x0 = floor(tx + rect.x * scaleX).toInt()
            val y0 = floor(ty + rect.y * scaleY).toInt()
            val x1 = ceil(tx + (rect.x + rect.w) * scaleX).toInt()
            val y1 = ceil(ty + (rect.y + rect.h) * scaleY).toInt()
            if (x0 < 0 || y0 < 0 || x1 > width || y1 > height) {
                clippedOutOfBounds = true
            }
            val cx0 = x0.coerceIn(0, width)
            val cy0 = y0.coerceIn(0, height)
            val cx1 = x1.coerceIn(0, width)
            val cy1 = y1.coerceIn(0, height)
            val argb = currentColor.colorInt or (0xFF shl 24)
            for (py in cy0 until cy1) {
                val row = py * width
                for (px in cx0 until cx1) {
                    pixels[row + px] = argb
                }
            }
        }

        override fun draw(rect: JlmRectangle2D.Float) = fill(rect)
        override fun draw(line: JlmLine2D.Float) = Unit
        override fun draw(rect: JlmRoundRectangle2D.Float) = Unit
        override fun fillRect(x: Int, y: Int, w: Int, h: Int) =
            fill(JlmRectangle2D.Float(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat()))
        override fun drawArc(x: Int, y: Int, w: Int, h: Int, startAngle: Int, arcAngle: Int) = Unit
        override fun fillArc(x: Int, y: Int, w: Int, h: Int, startAngle: Int, arcAngle: Int) = Unit
        override fun drawChars(data: CharArray, offset: Int, length: Int, x: Int, y: Int) = Unit
        override fun rotate(theta: Double) = Unit
        override fun rotate(theta: Double, x: Double, y: Double) = Unit

        override fun getTransform(): JlmAffineTransform? {
            savedState = doubleArrayOf(scaleX, scaleY, tx, ty)
            return null
        }

        override fun setTransform(transform: JlmAffineTransform?) {
            scaleX = savedState[0]
            scaleY = savedState[1]
            tx = savedState[2]
            ty = savedState[3]
        }

        override fun getStroke(): JlmStroke? = currentStroke
        override fun setStroke(s: JlmStroke?) {
            currentStroke = s
        }

        override fun getFont(): JlmFont? = currentFont
        override fun setFont(f: JlmFont?) {
            currentFont = f
        }

        override fun getFontRenderContext(): JlmFontRenderContext? = null
        override fun getRenderingHints(): JlmRenderingHints? = null
        override fun setRenderingHint(hintKey: JlmRenderingHints.Key?, hintValue: Any?) = Unit
        override fun setRenderingHints(hints: JlmRenderingHints?) = Unit
    }

    @Test
    fun applyZeroTrueInsets_preventsHidden018SizeDownwardShift() {
        val box = InkFilledTeXBox(canonicalFormulas.first())
        val renderSize = 102f

        // Reproduce the exact v1.3.8 bug: 1-arg setInsets(Insets) silently adds +(int)(0.18 * size)
        val buggyIcon = ExposedTeXIcon(box, renderSize, false)
        buggyIcon.setInsets(JlmInsets(0, 0, 0, 0))
        assertEquals(
            "1-arg TeXIcon.setInsets silently injects +0.18*size into top inset",
            (0.18f * renderSize).toInt(),
            buggyIcon.insets.top
        )
        assertEquals((0.18f * renderSize).toInt(), buggyIcon.insets.left)

        // Verify the fix: trueValues=true + applyZeroTrueInsets leaves all 4 insets strictly 0
        val fixedIcon = ExposedTeXIcon(box, renderSize, true)
        applyZeroTrueInsets(fixedIcon)
        assertEquals(0, fixedIcon.insets.top)
        assertEquals(0, fixedIcon.insets.bottom)
        assertEquals(0, fixedIcon.insets.left)
        assertEquals(0, fixedIcon.insets.right)
    }

    @Test
    fun negativeControl_oneArgSetInsets_reproducesBottomClippingOnFormulaO() {
        val spec = canonicalFormulas.first { it.latex == "O" }
        val bodyFontSizePx = 48f
        val halfCapPx = bodyFontSizePx * DEFAULT_TEXT_MIDLINE_RATIO
        val logicalSize = bodyFontSizePx * 1.07f
        val supersample = 2.0f
        val layout = computeInlineBaselineLayout(
            rawWidthPx = spec.widthEm * logicalSize,
            rawAscentPx = spec.heightEm * logicalSize,
            rawDescentPx = spec.depthEm * logicalSize,
            textMidlineAboveBaselinePx = halfCapPx,
            horizontalPadPx = INLINE_SAFETY_PAD_PX,
            verticalPadPx = INLINE_SAFETY_PAD_PX
        )
        val bmpW = ceil(layout.totalWidthPx * supersample).toInt()
        val bmpH = ceil(layout.totalHeightPx * supersample).toInt()
        val g2 = PixelBufferJlmGraphics2D(bmpW, bmpH)
        val buggyIcon = ExposedTeXIcon(InkFilledTeXBox(spec), logicalSize * supersample, false).apply {
            // Deliberately call buggy 1-arg setInsets to prove our pixel audit catches the regression
            setInsets(JlmInsets(0, 0, 0, 0))
            setForeground(JlmColor(0xFF1A1A19.toInt()))
        }
        buggyIcon.paintIcon(
            null,
            g2,
            (layout.drawOffsetXPx * supersample).roundToInt(),
            (layout.drawOffsetYPx * supersample).roundToInt()
        )
        assertFalse(
            "Buggy 1-arg setInsets must fail the transparent-border audit on 'O'",
            hasTransparentBorder(g2.pixels, bmpW, bmpH) && !g2.clippedOutOfBounds
        )
    }

    @Test
    fun all7CanonicalFormulas_renderWithStrictlyTransparentFourSideBordersAndExactBaseline() {
        val bodyFontSizePx = 48f // 16sp at 3.0 density
        val halfCapPx = bodyFontSizePx * DEFAULT_TEXT_MIDLINE_RATIO
        val supersample = 2.0f
        val lineBaseline = 120f

        for (spec in canonicalFormulas) {
            val logicalSize = if (spec.isBlock) bodyFontSizePx * 1.12f else bodyFontSizePx * 1.07f
            val rawW = spec.widthEm * logicalSize
            val rawAscent = spec.heightEm * logicalSize
            val rawDescent = spec.depthEm * logicalSize

            val padV = if (spec.isBlock) {
                maxOf(BLOCK_SAFETY_PAD_V_PX, logicalSize * 0.18f)
            } else {
                maxOf(INLINE_SAFETY_PAD_PX, logicalSize * 0.12f)
            }
            val padH = if (spec.isBlock) {
                maxOf(BLOCK_SAFETY_PAD_H_PX, logicalSize * 0.18f)
            } else {
                maxOf(INLINE_SAFETY_PAD_PX, logicalSize * 0.10f)
            }

            val layout = if (spec.isBlock) {
                computeBlockMathLayout(rawW, rawAscent, rawDescent, padH, padV)
            } else {
                computeInlineBaselineLayout(rawW, rawAscent, rawDescent, halfCapPx, padH, padV)
            }

            // Verify mathematical non-clipping margins before rasterization
            assertTrue("${spec.latex}: top margin >= safetyPad", layout.drawOffsetYPx >= padV - 0.01f)
            val bottomMargin = layout.totalHeightPx - (layout.drawOffsetYPx + rawAscent + rawDescent)
            assertTrue("${spec.latex}: bottom margin >= safetyPad", bottomMargin >= padV - 0.01f)

            if (!spec.isBlock) {
                val placeholderTop = (lineBaseline - halfCapPx) - layout.totalHeightPx / 2f
                val landedBaseline = placeholderTop + layout.baselineFromTopPx
                assertEquals(
                    "${spec.latex}: TeX baseline must align with text baseline",
                    lineBaseline,
                    landedBaseline,
                    0.51f
                )
            }

            val bmpW = ceil(layout.totalWidthPx * supersample).toInt()
            val bmpH = ceil(layout.totalHeightPx * supersample).toInt()
            val g2 = PixelBufferJlmGraphics2D(bmpW, bmpH)
            val icon = ExposedTeXIcon(InkFilledTeXBox(spec), logicalSize * supersample, true).apply {
                applyZeroTrueInsets(this)
                setForeground(JlmColor(0xFF1A1A19.toInt()))
            }
            val drawX = (layout.drawOffsetXPx * supersample).roundToInt()
            val drawY = (layout.drawOffsetYPx * supersample).roundToInt()
            icon.paintIcon(null, g2, drawX, drawY)

            val inkCount = g2.pixels.count { px -> (px ushr 24) != 0 }
            assertTrue("${spec.latex}: rendered bitmap must contain visible ink", inkCount > 0)
            assertFalse("${spec.latex}: drawn geometry must never exceed bitmap bounds", g2.clippedOutOfBounds)
            assertTrue(
                "${spec.latex}: top/bottom/left/right outer 1px border must be 100% transparent (alpha == 0)",
                hasTransparentBorder(g2.pixels, bmpW, bmpH)
            )
        }
    }

    @Test
    fun hasTransparentBorder_detectsNonZeroAlphaOnAnyEdgePixel() {
        val w = 10
        val h = 8
        val clean = IntArray(w * h)
        clean[4 * w + 5] = 0xFF000000.toInt()
        assertTrue(hasTransparentBorder(clean, w, h))

        val topLeak = clean.copyOf().apply { this[3] = 0x01000000 }
        assertFalse(hasTransparentBorder(topLeak, w, h))

        val bottomLeak = clean.copyOf().apply { this[(h - 1) * w + 4] = 0x80000000.toInt() }
        assertFalse(hasTransparentBorder(bottomLeak, w, h))

        val leftLeak = clean.copyOf().apply { this[3 * w] = 0xFF112233.toInt() }
        assertFalse(hasTransparentBorder(leftLeak, w, h))

        val rightLeak = clean.copyOf().apply { this[3 * w + (w - 1)] = 0x40112233 }
        assertFalse(hasTransparentBorder(rightLeak, w, h))
    }
}
