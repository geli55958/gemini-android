package com.geminidesktop.android.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.geminidesktop.android.R
import com.geminidesktop.android.ui.theme.GeminiTheme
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

/**
 * Maps rendered inline/block LaTeX formulas to single-character Unicode Private Use Area (PUA)
 * sentinels (`U+E100 + index`) so Android's native `SelectionContainer` treats each formula as
 * one atomic selectable unit without `BreakIterator` word-splitting, and expands sentinels back
 * to `$$...$$` / `$...$` when copied to the clipboard.
 */
object MathSelectionClipboardMapper {
    const val PUA_START = 0xE100
    private const val PUA_CAPACITY = 0x1700 // U+E100..U+F7FF

    fun sentinelForIndex(index: Int): Char {
        require(index >= 0) { "Sentinel index must be non-negative: $index" }
        return (PUA_START + (index % PUA_CAPACITY)).toChar()
    }

    fun formatBlockCopyText(rawLatex: String): String = "\$\$${rawLatex.trim()}\$\$"

    fun formatInlineCopyText(rawLatex: String): String = "\$${rawLatex.trim()}\$"

    fun expandSentinels(text: String, sentinelToLatex: Map<Char, String>): String {
        if (text.isEmpty() || sentinelToLatex.isEmpty()) return text
        var hasMatch = false
        for (ch in text) {
            if (ch in sentinelToLatex) {
                hasMatch = true
                break
            }
        }
        if (!hasMatch) return text
        val sb = StringBuilder(text.length + 32)
        for (ch in text) {
            val expanded = sentinelToLatex[ch]
            if (expanded != null) {
                sb.append(expanded)
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }
}

private const val BLOCK_MATH_INLINE_ID = "block_latex_math"

/**
 * Inline math visual scale relative to body font size (`1.07x` balances thin TeX strokes against
 * fuller CJK sans-serif glyphs).
 */
internal const val INLINE_MATH_FONT_SCALE = 1.07f

/**
 * Fallback scale when a tall formula cannot be promoted to display math (e.g. inside a table cell
 * or heading) and its raw height still exceeds `2.0x` body font size.
 */
internal const val COMPACT_TALL_INLINE_MATH_SCALE = 0.80f

/**
 * Default optical midline above baseline (`halfCap = textSizePx * 0.35f`) when live font metrics
 * are unavailable.
 */
internal const val DEFAULT_TEXT_MIDLINE_RATIO = 0.35f

/**
 * Minimum safety margin (logical px) around inline and block TeX boxes so glyph anti-aliasing,
 * italic overhangs, descender tails (`j`, `g`), and matrix bracket hooks can never touch edges.
 */
internal const val INLINE_SAFETY_PAD_PX = 6f
internal const val BLOCK_SAFETY_PAD_V_PX = 12f
internal const val BLOCK_SAFETY_PAD_H_PX = 12f

/**
 * Clears inherited `lineHeight` on standalone display math blocks so Compose 1.8's
 * `LineHeightStyleSpan` cannot clamp `FontMetricsInt` below the matrix `PlaceholderSpan` height
 * when `StaticLayout.getSelectionPath()` computes the blue selection highlight.
 */
internal fun resolveBlockMathTextStyle(baseStyle: TextStyle, displaySp: TextUnit): TextStyle =
    baseStyle.copy(
        fontSize = displaySp,
        lineHeight = TextUnit.Unspecified,
        textAlign = TextAlign.Center,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )

/**
 * Uses `LineHeightStyle.Mode.Minimum` for text lines containing inline LaTeX formulas so tall
 * inline fractions expand the selection box cleanly without clipping the formula.
 */
internal fun resolveInlineMathTextStyle(baseStyle: TextStyle): TextStyle =
    baseStyle.copy(
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Proportional,
            trim = LineHeightStyle.Trim.None,
            mode = LineHeightStyle.Mode.Minimum
        )
    )

internal fun computePlaceholderSp(
    targetPx: Float,
    densityScale: Float,
    fontScale: Float
): TextUnit = (targetPx.coerceAtLeast(1f) / (densityScale * fontScale).coerceAtLeast(0.5f)).sp

/**
 * Pure geometric layout for placing a TeX formula (true `ascent` above baseline, true `descent`
 * below baseline) inside a padded bitmap with guaranteed transparent safety margins on all 4 sides.
 */
internal data class LatexCanvasLayout(
    val totalWidthPx: Float,
    val totalHeightPx: Float,
    val drawOffsetXPx: Float,
    val drawOffsetYPx: Float,
    val baselineFromTopPx: Float,
    val rawHeightPx: Float
)

/**
 * Symmetric non-clipping baseline layout for inline LaTeX rendered inside Compose
 * [PlaceholderVerticalAlign.TextCenter]:
 *
 * - `aboveCenter = ascent - halfCap`
 * - `belowCenter = descent + halfCap`
 * - `halfBox = maxOf(aboveCenter, belowCenter) + safetyPad`
 * - `paddedHeight = ceil(halfBox * 2f)`
 * - `drawTopY = halfBox - aboveCenter`
 *
 * Properties proven algebraically:
 * 1. Top margin: `drawTopY >= safetyPad` (never clips top).
 * 2. Bottom margin: `paddedHeight - (drawTopY + ascent + descent) >= safetyPad` (never clips bottom).
 * 3. Baseline landing: `baselineFromTop = drawTopY + ascent = halfBox + halfCap`; when Compose
 *    `TextCenter` places `paddedHeight / 2 == halfBox` at `B - halfCap`, the TeX baseline lands
 *    strictly on `B` (`(B - halfCap) - halfBox + (halfBox + halfCap) == B`).
 */
internal fun computeInlineBaselineLayout(
    rawWidthPx: Float,
    rawAscentPx: Float,
    rawDescentPx: Float,
    textMidlineAboveBaselinePx: Float,
    horizontalPadPx: Float,
    verticalPadPx: Float = INLINE_SAFETY_PAD_PX
): LatexCanvasLayout {
    val safeW = rawWidthPx.coerceAtLeast(1f)
    val safeAscent = rawAscentPx.coerceAtLeast(0f)
    val safeDescent = rawDescentPx.coerceAtLeast(0f)
    val safetyPad = verticalPadPx.coerceAtLeast(INLINE_SAFETY_PAD_PX)
    val padH = horizontalPadPx.coerceAtLeast(INLINE_SAFETY_PAD_PX)

    val aboveCenter = safeAscent - textMidlineAboveBaselinePx
    val belowCenter = safeDescent + textMidlineAboveBaselinePx
    val halfBox = maxOf(aboveCenter, belowCenter) + safetyPad
    val paddedHeight = ceil(halfBox * 2f).coerceAtLeast(1f)
    val drawTopY = (halfBox - aboveCenter).coerceAtLeast(safetyPad)
    val paddedWidth = ceil(safeW + padH * 2f).coerceAtLeast(1f)
    val baselineFromTop = drawTopY + safeAscent

    return LatexCanvasLayout(
        totalWidthPx = paddedWidth,
        totalHeightPx = paddedHeight,
        drawOffsetXPx = padH,
        drawOffsetYPx = drawTopY,
        baselineFromTopPx = baselineFromTop,
        rawHeightPx = safeAscent + safeDescent
    )
}

/**
 * Symmetric non-clipping padded layout for standalone display LaTeX blocks (matrices, equations).
 */
internal fun computeBlockMathLayout(
    rawWidthPx: Float,
    rawAscentPx: Float,
    rawDescentPx: Float,
    horizontalPadPx: Float = BLOCK_SAFETY_PAD_H_PX,
    verticalPadPx: Float = BLOCK_SAFETY_PAD_V_PX
): LatexCanvasLayout {
    val safeW = rawWidthPx.coerceAtLeast(1f)
    val safeAscent = rawAscentPx.coerceAtLeast(0f)
    val safeDescent = rawDescentPx.coerceAtLeast(0f)
    val padH = horizontalPadPx.coerceAtLeast(BLOCK_SAFETY_PAD_H_PX)
    val padV = verticalPadPx.coerceAtLeast(BLOCK_SAFETY_PAD_V_PX)

    val rawHeight = safeAscent + safeDescent
    val paddedWidth = ceil(safeW + padH * 2f).coerceAtLeast(1f)
    val paddedHeight = ceil(rawHeight + padV * 2f).coerceAtLeast(1f)

    return LatexCanvasLayout(
        totalWidthPx = paddedWidth,
        totalHeightPx = paddedHeight,
        drawOffsetXPx = padH,
        drawOffsetYPx = padV,
        baselineFromTopPx = padV + safeAscent,
        rawHeightPx = rawHeight
    )
}

/**
 * Resets a [TeXIcon]'s insets to exact `(0, 0, 0, 0)` using the 2-argument `setInsets(..., true)`
 * overload. Calling the 1-argument `setInsets(Insets)` silently adds `+(int)(0.18f * size)` to all
 * 4 sides inside JLaTeXMath, shifting drawn glyphs down/right off the bottom of the bitmap.
 */
internal fun applyZeroTrueInsets(icon: TeXIcon) {
    icon.setInsets(JlmInsets(0, 0, 0, 0), true)
}

/**
 * Checks whether all 4 outer 1-pixel perimeter edges (top row, bottom row, left column, right
 * column) of an ARGB pixel buffer are completely transparent (`alpha == 0`).
 */
internal fun hasTransparentBorder(pixels: IntArray, width: Int, height: Int): Boolean {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return false
    val lastRowOffset = (height - 1) * width
    for (x in 0 until width) {
        if ((pixels[x] ushr 24) != 0) return false
        if ((pixels[lastRowOffset + x] ushr 24) != 0) return false
    }
    for (y in 1 until (height - 1)) {
        val rowOffset = y * width
        if ((pixels[rowOffset] ushr 24) != 0) return false
        if ((pixels[rowOffset + width - 1] ushr 24) != 0) return false
    }
    return true
}

/**
 * Fast perimeter-only transparency audit on an Android [Bitmap] (inspects only `2W + 2H` pixels).
 */
internal fun hasTransparentBitmapBorder(bitmap: Bitmap): Boolean {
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
 * Matches Compose `PlaceholderSpan`'s internal `Paint.getFontMetricsInt()` reference point,
 * falling back to `fontSizePx * 0.35f` when live metrics are unavailable.
 */
internal fun measureTextMidlineAboveBaselinePx(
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

/**
 * Density-scaled, supersampled rendered LaTeX formula bitmap stored in [LatexMathEngine]'s LRU cache.
 */
data class RenderedLatex(
    val bitmap: ImageBitmap,
    val widthPx: Int,
    val heightPx: Int,
    val logicalWidthPx: Float = widthPx.toFloat(),
    val logicalHeightPx: Float = heightPx.toFloat(),
    val rawHeightPx: Float = heightPx.toFloat(),
    val baselineFromTopPx: Float = heightPx.toFloat() / 2f
)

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
 *
 * Uses `TeXFormula.createTeXIcon(style, size, true)` + [applyZeroTrueInsets] directly so:
 * - No hidden JLaTeXMath `0.18 * size` inset shift can ever push glyphs off the bottom edge
 * - Inline formulas typeset in `TeXConstants.STYLE_TEXT` with symmetric non-clipping baseline
 *   padding ([computeInlineBaselineLayout]) and generous safety margins (`>= 6px` inline, `>= 12px` block)
 * - Bitmaps render at 2x supersampling with [FilterQuality.High] downsampling and perimeter
 *   alpha==0 verification (with automatic expanded-padding retry if any exotic glyph touches an edge)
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
                // Allow retry if initialization threw unexpectedly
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
            // Runtime anti-clip guard: if any glyph overshoot touches the outer 1px perimeter,
            // re-rasterize once with expanded symmetric padding so clipping is impossible.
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

/**
 * Frameless, natively selectable display LaTeX block:
 * - Centered when it fits the container width (with horizontal scroll disabled so drawer gestures
 *   remain unobstructed)
 * - Smoothly horizontally scrollable without shrinking or clipping when wider than the container
 * - Uses a single PUA sentinel so copying restores full `$$...$$` LaTeX source
 */
@Composable
fun LatexBlockCard(
    rawLatex: String,
    normalizedLatex: String,
    modifier: Modifier = Modifier,
    isIncomplete: Boolean = false,
    copySentinel: Char? = null
) {
    val colors = GeminiTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current

    val bodyFontSize = MaterialTheme.typography.bodyLarge.fontSize
    val displaySp = if (bodyFontSize.isSp) bodyFontSize * 1.12f else 18.sp
    val textSizePx = with(density) { displaySp.toPx() }
    val blockPadHPx = with(density) { 10.dp.toPx() }
    val colorArgb = colors.textPrimary.toArgb()

    val rendered = remember(normalizedLatex, textSizePx, blockPadHPx, colorArgb, isIncomplete) {
        if (isIncomplete) {
            null
        } else {
            LatexMathEngine.render(
                context = context,
                normalizedLatex = normalizedLatex,
                textSizePx = textSizePx,
                colorArgb = colorArgb,
                isBlock = true,
                horizontalPadPx = blockPadHPx
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val containerWidth = maxWidth

        if (rendered != null) {
            val logicalWidthDp = with(density) { rendered.logicalWidthPx.toDp() }
            val needsHorizontalScroll = logicalWidthDp > containerWidth
            val widthSp = computePlaceholderSp(rendered.logicalWidthPx, density.density, density.fontScale)
            val heightSp = computePlaceholderSp(rendered.logicalHeightPx, density.density, density.fontScale)
            val alternate = copySentinel?.toString()
                ?: MathSelectionClipboardMapper.formatBlockCopyText(rawLatex)

            val annotated = remember(alternate) {
                buildAnnotatedString {
                    appendInlineContent(id = BLOCK_MATH_INLINE_ID, alternateText = alternate)
                }
            }
            val inlineContent = remember(rendered, widthSp, heightSp, rawLatex) {
                mapOf(
                    BLOCK_MATH_INLINE_ID to InlineTextContent(
                        placeholder = Placeholder(
                            width = widthSp,
                            height = heightSp,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                        )
                    ) {
                        Image(
                            bitmap = rendered.bitmap,
                            contentDescription = rawLatex,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                )
            }
            val baseBodyStyle = MaterialTheme.typography.bodyLarge
            val blockTextStyle = remember(baseBodyStyle, displaySp) {
                resolveBlockMathTextStyle(baseBodyStyle, displaySp)
            }

            if (needsHorizontalScroll) {
                val scrollState = rememberScrollState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState)
                ) {
                    Box(
                        modifier = Modifier.widthIn(min = containerWidth),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = annotated,
                            inlineContent = inlineContent,
                            style = blockTextStyle,
                            modifier = Modifier.width(logicalWidthDp + 4.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = annotated,
                    inlineContent = inlineContent,
                    style = blockTextStyle,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            val fallbackText = remember(rawLatex, isIncomplete) {
                if (isIncomplete && (rawLatex.contains("\\begin") || rawLatex.contains("{"))) {
                    rawLatex.trim()
                } else {
                    formatLatexToUnicode(rawLatex.trim())
                }
            }
            Text(
                text = fallbackText,
                fontFamily = if (isIncomplete && rawLatex.contains("\\begin")) {
                    GeminiTheme.codeFontFamily
                } else {
                    GeminiTheme.bodyFontFamily
                },
                fontStyle = if (isIncomplete && rawLatex.contains("\\begin")) {
                    FontStyle.Normal
                } else {
                    FontStyle.Italic
                },
                fontSize = if (isIncomplete && rawLatex.contains("\\begin")) 13.sp else 16.sp,
                lineHeight = 24.sp,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Renders an inline LaTeX formula into a baseline-locked [InlineTextContent] aligned to
 * [PlaceholderVerticalAlign.TextCenter], returning `null` if JLaTeXMath cannot render it
 * (so callers append Unicode fallback text).
 *
 * Strictly passes the exact padded width and height in `sp` without artificial height clamping,
 * preserving 1:1 pixel fidelity and exact symmetric baseline alignment.
 */
fun buildInlineLatexContent(
    context: Context,
    segment: MathSegment,
    fontSizePx: Float,
    colorArgb: Int,
    densityScale: Float,
    fontScale: Float,
    textMidlineAboveBaselinePx: Float = fontSizePx * DEFAULT_TEXT_MIDLINE_RATIO
): InlineTextContent? {
    val horizontalPadPx = maxOf(2f * densityScale, INLINE_SAFETY_PAD_PX)
    val initialRendered = LatexMathEngine.render(
        context = context,
        normalizedLatex = segment.normalizedLatex,
        textSizePx = fontSizePx * INLINE_MATH_FONT_SCALE,
        colorArgb = colorArgb,
        isBlock = false,
        textMidlineAboveBaselinePx = textMidlineAboveBaselinePx,
        horizontalPadPx = horizontalPadPx
    ) ?: return null

    // Safety fallback: if a tall formula remained inline (e.g. inside a table cell or heading)
    // and its raw TeX height exceeds 2.0x body font size, compress to 0.8x to prevent line tears.
    val rendered = if (initialRendered.rawHeightPx > fontSizePx * 2.0f) {
        LatexMathEngine.render(
            context = context,
            normalizedLatex = segment.normalizedLatex,
            textSizePx = fontSizePx * COMPACT_TALL_INLINE_MATH_SCALE,
            colorArgb = colorArgb,
            isBlock = false,
            textMidlineAboveBaselinePx = textMidlineAboveBaselinePx,
            horizontalPadPx = horizontalPadPx
        ) ?: initialRendered
    } else {
        initialRendered
    }

    val widthSp = computePlaceholderSp(rendered.logicalWidthPx, densityScale, fontScale)
    val heightSp = computePlaceholderSp(rendered.logicalHeightPx, densityScale, fontScale)

    return InlineTextContent(
        placeholder = Placeholder(
            width = widthSp,
            height = heightSp,
            placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
        )
    ) {
        Image(
            bitmap = rendered.bitmap,
            contentDescription = segment.rawLatex,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize()
        )
    }
}
