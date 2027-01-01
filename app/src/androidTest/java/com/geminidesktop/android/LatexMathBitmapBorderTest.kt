package com.geminidesktop.android

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.geminidesktop.android.ui.markdown.DEFAULT_TEXT_MIDLINE_RATIO
import com.geminidesktop.android.ui.markdown.INLINE_MATH_FONT_SCALE
import com.geminidesktop.android.ui.markdown.LatexMathEngine
import com.geminidesktop.android.ui.markdown.hasTransparentBitmapBorder
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * On-device Android instrumented test verifying real JLaTeXMath TTF rasterization leaves all 4
 * perimeter pixel edges strictly transparent (`alpha == 0`) with zero glyph clipping.
 */
class LatexMathBitmapBorderTest {

    @Test
    fun canonicalInlineAndBlockFormulas_neverClipOuterBitmapBorderPixels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bodyFontSizePx = 48f
        val halfCapPx = bodyFontSizePx * DEFAULT_TEXT_MIDLINE_RATIO

        val inlineCases = listOf(
            "O",
            "I",
            """3 \times 3""",
            "kI",
            "a_{ij} = a_{ji}",
            "A^{-1}"
        )

        for (latex in inlineCases) {
            val rendered = LatexMathEngine.render(
                context = context,
                normalizedLatex = latex,
                textSizePx = bodyFontSizePx * INLINE_MATH_FONT_SCALE,
                colorArgb = Color.BLACK,
                isBlock = false,
                textMidlineAboveBaselinePx = halfCapPx,
                horizontalPadPx = 6f
            )
            assertNotNull("Inline formula must render: $latex", rendered)
            val bmp: Bitmap = rendered!!.bitmap.asAndroidBitmap()
            assertTrue(
                "Inline formula '$latex' touched outer 1px bitmap border (${bmp.width}x${bmp.height})",
                hasTransparentBitmapBorder(bmp)
            )
        }

        val blockMatrix = """\begin{bmatrix}2&0&0\\0&3&0\\0&0&-1\end{bmatrix}"""
        val blockRendered = LatexMathEngine.render(
            context = context,
            normalizedLatex = blockMatrix,
            textSizePx = bodyFontSizePx * 1.12f,
            colorArgb = Color.BLACK,
            isBlock = true,
            horizontalPadPx = 12f
        )
        assertNotNull("Block matrix must render", blockRendered)
        val blockBmp: Bitmap = blockRendered!!.bitmap.asAndroidBitmap()
        assertTrue(
            "Block matrix touched outer 1px bitmap border (${blockBmp.width}x${blockBmp.height})",
            hasTransparentBitmapBorder(blockBmp)
        )
    }
}
