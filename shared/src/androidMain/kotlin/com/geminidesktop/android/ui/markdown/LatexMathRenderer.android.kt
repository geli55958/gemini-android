package com.geminidesktop.android.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.geminidesktop.shared.R
import org.scilab.forge.jlatexmath.TeXConstants
import org.scilab.forge.jlatexmath.TeXFormula
import org.scilab.forge.jlatexmath.TeXIcon
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.awt.AndroidGraphics2D
import ru.noties.jlatexmath.awt.Color as JlmColor
import ru.noties.jlatexmath.awt.Insets as JlmInsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.roundToInt

actual fun applyBlockMathPlatformTextStyle(style: TextStyle): TextStyle =
    style.copy(platformStyle = PlatformTextStyle(includeFontPadding = false))

/**
 * Resets a [TeXIcon]'s insets to exact `(0, 0, 0, 0)` using the 2-argument `setInsets(..., true)`
 * overload. Calling the 1-argument `setInsets(Insets)` silently adds `+(int)(0.18f * size)` to all
 * 4 sides inside JLaTeXMath, shifting drawn glyphs down/right off the bottom of the bitmap.
 */
fun applyZeroTrueInsets(icon: TeXIcon) {
    icon.setInsets(JlmInsets(0, 0, 0, 0), true)
}

/**
 * Fast perimeter-only transparency audit on an Android [Bitmap] (inspects only `2W + 2H` pixels).
 */
fun hasTransparentBitmapBorder(bitmap: Bitmap): Boolean {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return false
    val rowBuf = IntArray(w)
    bitmap.getPixels(rowBuf, 0, w, 0, 0, w, 1)
    for (px in rowBuf) {
        if ((px ushr 24) != 0) return false
    }
    if (h > 1) {
        bitmap.getPixels(rowBuf, 0, w, 0, h - 1, w, 1)
        for (px in rowBuf) {
            if ((px ushr 24) != 0) return false
        }
    }
    if (h > 2) {
        val colBuf = IntArray(h - 2)
        bitmap.getPixels(colBuf, 0, 1, 0, 1, 1, h - 2)
        for (px in colBuf) {
            if ((px ushr 24) != 0) return false
        }
        if (w > 1) {
            bitmap.getPixels(colBuf, 0, 1, w - 1, 1, 1, h - 2)
            for (px in colBuf) {
                if ((px ushr 24) != 0) return false
            }
        }
    }
    return true
}

/**
 * Measures the active text paint's exact optical midline distance above the baseline:
 * `-(fontMetricsInt.ascent + fontMetricsInt.descent) / 2f`.
 */
fun measureTextMidlineAboveBaselinePx(
    typeface: Typeface?,
    fontSizePx: Float
): Float {
    if (fontSizePx <= 0f) return 0f
    return runCatching {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSizePx
            if (typeface != null) {
                this.typeface = typeface
            }
        }
        val fm = paint.fontMetricsInt
        val midline = -(fm.ascent + fm.descent) / 2f
        if (midline > 0f && midline < fontSizePx * 1.5f) {
            midline
        } else {
            fontSizePx * DEFAULT_TEXT_MIDLINE_RATIO
        }
    }.getOrElse {
        fontSizePx * DEFAULT_TEXT_MIDLINE_RATIO
    }
}

fun measureInlineCodeVerticalMetrics(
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
        val bounds = Rect()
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
actual fun rememberPlatformTextMidlineAboveBaselinePx(style: TextStyle): Float {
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
actual fun rememberPlatformInlineCodeVerticalMetrics(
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
actual fun rememberPlatformLatexRenderContext(): Any? = LocalContext.current

actual fun renderPlatformLatex(
    platformContext: Any?,
    normalizedLatex: String,
    textSizePx: Float,
    colorArgb: Int,
    isBlock: Boolean,
    textMidlineAboveBaselinePx: Float,
    horizontalPadPx: Float
): RenderedLatex? {
    val context = platformContext as? Context ?: return null
    return LatexMathEngine.render(
        context = context,
        normalizedLatex = normalizedLatex,
        textSizePx = textSizePx,
        colorArgb = colorArgb,
        isBlock = isBlock,
        textMidlineAboveBaselinePx = textMidlineAboveBaselinePx,
        horizontalPadPx = horizontalPadPx
    )
}

private data class MathRenderKey(
    val normalizedLatex: String,
    val textSizeHalfPx: Int,
    val colorArgb: Int,
    val isBlock: Boolean,
    val midlineHalfPx: Int,
    val horizontalPadHalfPx: Int
)

/**
 * Thread-safe native JLaTeXMath renderer backed by a 16 MB byte-budget LRU bitmap cache.
 */
object LatexMathEngine {

    private const val MAX_CACHE_BYTES = 16 * 1024 * 1024 // 16 MB for 2x supersampled formulas
    private const val MAX_BITMAP_WIDTH_PX = 4096
    private const val MAX_BITMAP_HEIGHT_PX = 2048
    private const val SUPERSAMPLE_FACTOR = 2.0f

    private val initialized = AtomicBoolean(false)

    private val cache = object : LruCache<MathRenderKey, RenderedLatex>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: MathRenderKey, value: RenderedLatex): Int {
            return (value.widthPx.toLong() * value.heightPx.toLong() * 4L)
                .coerceIn(1L, MAX_CACHE_BYTES.toLong())
                .toInt()
        }
    }

    fun ensureInitialized(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            runCatching {
                val appContext = context.applicationContext
                JLatexMathAndroid.init(appContext)
                registerCjkFallbackFonts(appContext)
            }.onFailure {
                initialized.set(false)
            }
        }
    }

    private fun registerCjkFallbackFonts(context: Context) {
        runCatching {
            val bundledTypeface = runCatching {
                ResourcesCompat.getFont(context, R.font.misans_vf)
            }.getOrNull() ?: Typeface.DEFAULT
            val cjkBlocks = listOf(
                Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS,
                Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A,
                Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS,
                Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION,
                Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS,
                Character.UnicodeBlock.HIRAGANA,
                Character.UnicodeBlock.KATAKANA
            )
            val method = TeXFormula::class.java.methods.firstOrNull { m ->
                m.name == "registerExternalFont" && m.parameterTypes.size == 2 &&
                    m.parameterTypes[0] == Character.UnicodeBlock::class.java
            } ?: return
            for (block in cjkBlocks) {
                runCatching {
                    val paramType = method.parameterTypes[1]
                    if (paramType == String::class.java) {
                        method.invoke(null, block, "sans-serif")
                    } else if (paramType.isAssignableFrom(Typeface::class.java)) {
                        method.invoke(null, block, bundledTypeface)
                    }
                }
            }
        }
    }

    fun render(
        context: Context,
        normalizedLatex: String,
        textSizePx: Float,
        colorArgb: Int,
        isBlock: Boolean,
        textMidlineAboveBaselinePx: Float = textSizePx * DEFAULT_TEXT_MIDLINE_RATIO,
        horizontalPadPx: Float = if (isBlock) BLOCK_SAFETY_PAD_H_PX else INLINE_SAFETY_PAD_PX
    ): RenderedLatex? {
        val trimmed = normalizedLatex.trim()
        if (trimmed.isEmpty()) return null

        val clampedSize = textSizePx.coerceIn(8f, 256f)
        val clampedMidline = if (isBlock) 0f else textMidlineAboveBaselinePx.coerceIn(0f, 256f)
        val clampedPadH = horizontalPadPx.coerceIn(0f, 64f)

        val key = MathRenderKey(
            normalizedLatex = trimmed,
            textSizeHalfPx = (clampedSize * 2f).roundToInt(),
            colorArgb = colorArgb,
            isBlock = isBlock,
            midlineHalfPx = (clampedMidline * 2f).roundToInt(),
            horizontalPadHalfPx = (clampedPadH * 2f).roundToInt()
        )

        cache.get(key)?.let { return it }

        ensureInitialized(context)

        return runCatching {
            val formula = TeXFormula(trimmed)
            val texStyle = if (isBlock) TeXConstants.STYLE_DISPLAY else TeXConstants.STYLE_TEXT
            val measureIcon = formula.createTeXIcon(texStyle, clampedSize, true)

            val rawWidthPx = measureIcon.trueIconWidth
            val rawTotalH = measureIcon.trueIconHeight
            val rawDescentPx = measureIcon.trueIconDepth.coerceAtLeast(0f)
            val rawAscentPx = (rawTotalH - rawDescentPx).coerceAtLeast(0f)

            if (rawWidthPx <= 0f || (rawAscentPx + rawDescentPx) <= 0f) return null

            val basePadV = if (isBlock) {
                maxOf(BLOCK_SAFETY_PAD_V_PX, clampedSize * 0.18f)
            } else {
                maxOf(INLINE_SAFETY_PAD_PX, clampedSize * 0.12f)
            }
            val basePadH = if (isBlock) {
                maxOf(clampedPadH, BLOCK_SAFETY_PAD_H_PX, clampedSize * 0.18f)
            } else {
                maxOf(clampedPadH, INLINE_SAFETY_PAD_PX, clampedSize * 0.10f)
            }

            fun rasterize(padH: Float, padV: Float): Pair<Bitmap, RenderedLatex> {
                val layout = if (isBlock) {
                    computeBlockMathLayout(
                        rawWidthPx = rawWidthPx,
                        rawAscentPx = rawAscentPx,
                        rawDescentPx = rawDescentPx,
                        horizontalPadPx = padH,
                        verticalPadPx = padV
                    )
                } else {
                    computeInlineBaselineLayout(
                        rawWidthPx = rawWidthPx,
                        rawAscentPx = rawAscentPx,
                        rawDescentPx = rawDescentPx,
                        textMidlineAboveBaselinePx = clampedMidline,
                        horizontalPadPx = padH,
                        verticalPadPx = padV
                    )
                }

                val maxScaleW = MAX_BITMAP_WIDTH_PX.toFloat() / layout.totalWidthPx.coerceAtLeast(1f)
                val maxScaleH = MAX_BITMAP_HEIGHT_PX.toFloat() / layout.totalHeightPx.coerceAtLeast(1f)
                val effectiveScale = minOf(SUPERSAMPLE_FACTOR, maxScaleW, maxScaleH).coerceAtLeast(0.25f)

                val bmpW = ceil(layout.totalWidthPx * effectiveScale).toInt().coerceIn(1, MAX_BITMAP_WIDTH_PX)
                val bmpH = ceil(layout.totalHeightPx * effectiveScale).toInt().coerceIn(1, MAX_BITMAP_HEIGHT_PX)

                val renderIcon = formula.createTeXIcon(texStyle, clampedSize * effectiveScale, true).apply {
                    applyZeroTrueInsets(this)
                    setForeground(JlmColor(colorArgb))
                }

                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val g2 = AndroidGraphics2D().apply { setCanvas(canvas) }
                val drawX = (layout.drawOffsetXPx * effectiveScale).roundToInt()
                val drawY = (layout.drawOffsetYPx * effectiveScale).roundToInt()
                renderIcon.paintIcon(null, g2, drawX, drawY)

                val rendered = RenderedLatex(
                    bitmap = bitmap.asImageBitmap(),
                    widthPx = bmpW,
                    heightPx = bmpH,
                    logicalWidthPx = bmpW / effectiveScale,
                    logicalHeightPx = bmpH / effectiveScale,
                    rawHeightPx = layout.rawHeightPx,
                    baselineFromTopPx = layout.baselineFromTopPx
                )
                return bitmap to rendered
            }

            var (bitmap, rendered) = rasterize(basePadH, basePadV)
            if (!hasTransparentBitmapBorder(bitmap)) {
                val expanded = rasterize(basePadH + 12f, basePadV + 12f)
                bitmap.recycle()
                bitmap = expanded.first
                rendered = expanded.second
            }

            cache.put(key, rendered)
            rendered
        }.getOrNull()
    }
}
