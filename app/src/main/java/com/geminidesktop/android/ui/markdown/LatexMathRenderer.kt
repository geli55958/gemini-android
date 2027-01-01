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
 * Default optical midline above baseline (`-(ascent + descent) / 2`) as a fraction of font size
 * when live font metrics are unavailable.
 */
internal const val DEFAULT_TEXT_MIDLINE_RATIO = 0.34f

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
 * Pure geometric layout solution for placing a TeX formula (with true mathematical `ascent` above
 * baseline and `descent` below baseline) inside an inline bitmap so that Compose's
 * [PlaceholderVerticalAlign.TextCenter] aligns the TeX baseline **strictly** to the surrounding
 * text's alphabetic baseline.
 *
 * Derivation:
 * - Compose `PlaceholderVerticalAlign.TextCenter` places the vertical midpoint of the placeholder
 *   box (`totalHeight / 2`) at `B - textMidlineAboveBaselinePx`, where `B` is the line baseline
 *   and `textMidlineAboveBaselinePx = -(fm.ascent + fm.descent) / 2`.
 * - The TeX baseline sits at `baselineFromTopPx = aboveBaseline` from the top of the bitmap.
 * - For the TeX baseline to land at `B`:
 *     `(B - textMidlineAboveBaselinePx) - (aboveBaseline + belowBaseline) / 2 + aboveBaseline == B`
 *     `<=> aboveBaseline - belowBaseline == 2 * textMidlineAboveBaselinePx`.
 * - Enforcing this identity via minimal top/bottom transparent padding locks every formula
 *   (`a`, `A`, `a_{ij}`, `A^{-1}`, `x^T A x > 0`, `\frac{a}{b}`) onto the exact same baseline.
 */
internal data class InlineLatexLayout(
    val totalWidthPx: Float,
    val totalHeightPx: Float,
    val drawOffsetXPx: Float,
    val drawOffsetYPx: Float,
    val baselineFromTopPx: Float,
    val rawHeightPx: Float
)

internal fun computeInlineBaselineLayout(
    rawWidthPx: Float,
    rawAscentPx: Float,
    rawDescentPx: Float,
    textMidlineAboveBaselinePx: Float,
    horizontalPadPx: Float,
    verticalPadPx: Float = 1.5f
): InlineLatexLayout {
    val safeW = rawWidthPx.coerceAtLeast(1f)
    val safeAscent = rawAscentPx.coerceAtLeast(0f)
    val safeDescent = rawDescentPx.coerceAtLeast(0f)
    val padH = horizontalPadPx.coerceAtLeast(0f)
    val padV = verticalPadPx.coerceAtLeast(0f)

    val minAbove = safeAscent + padV
    val minBelow = safeDescent + padV
    val targetDelta = 2f * textMidlineAboveBaselinePx

    val aboveBaseline: Float
    val belowBaseline: Float
    if (minAbove - minBelow >= targetDelta) {
        aboveBaseline = minAbove
        belowBaseline = (minAbove - targetDelta).coerceAtLeast(minBelow)
    } else {
        belowBaseline = minBelow
        aboveBaseline = (minBelow + targetDelta).coerceAtLeast(minAbove)
    }

    val totalWidth = safeW + padH * 2f
    val totalHeight = (aboveBaseline + belowBaseline).coerceAtLeast(1f)
    val drawOffsetY = (aboveBaseline - safeAscent).coerceAtLeast(0f)

    return InlineLatexLayout(
        totalWidthPx = totalWidth,
        totalHeightPx = totalHeight,
        drawOffsetXPx = padH,
        drawOffsetYPx = drawOffsetY,
        baselineFromTopPx = aboveBaseline,
        rawHeightPx = safeAscent + safeDescent
    )
}

/**
 * Measures the active text paint's exact optical midline distance above the baseline:
 * `-(fontMetricsInt.ascent + fontMetricsInt.descent) / 2f`.
 * Matches Compose `PlaceholderSpan`'s internal `Paint.getFontMetricsInt()` reference point.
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
 * Uses `TeXFormula` + `TeXIcon` directly (rather than `JLatexMathDrawable`) so:
 * - Inline formulas typeset in `TeXConstants.STYLE_TEXT` while display formulas use `STYLE_DISPLAY`
 * - Real TeX `ascent` (`box.height * size`) and `descent` (`box.depth * size`) lock inline formulas
 *   to the exact line baseline via [computeInlineBaselineLayout]
 * - Bitmaps render at 2x supersampling with [FilterQuality.High] downsampling for crisp strokes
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
        horizontalPadPx: Float = if (isBlock) 16f else 6f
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
            val measureIcon = formula.createTeXIcon(texStyle, clampedSize)

            val rawWidthPx = measureIcon.trueIconWidth
            val rawTotalH = measureIcon.trueIconHeight
            val rawDescentPx = measureIcon.trueIconDepth.coerceAtLeast(0f)
            val rawAscentPx = (rawTotalH - rawDescentPx).coerceAtLeast(0f)

            if (rawWidthPx <= 0f || (rawAscentPx + rawDescentPx) <= 0f) return null

            val logicalWidthPx: Float
            val logicalHeightPx: Float
            val drawOffsetXPx: Float
            val drawOffsetYPx: Float
            val baselineFromTopPx: Float
            val rawHeightPx = rawAscentPx + rawDescentPx

            if (isBlock) {
                val padV = 6f
                logicalWidthPx = rawWidthPx + clampedPadH * 2f
                logicalHeightPx = rawHeightPx + padV * 2f
                drawOffsetXPx = clampedPadH
                drawOffsetYPx = padV
                baselineFromTopPx = padV + rawAscentPx
            } else {
                val layout = computeInlineBaselineLayout(
                    rawWidthPx = rawWidthPx,
                    rawAscentPx = rawAscentPx,
                    rawDescentPx = rawDescentPx,
                    textMidlineAboveBaselinePx = clampedMidline,
                    horizontalPadPx = clampedPadH,
                    verticalPadPx = 1.5f
                )
                logicalWidthPx = layout.totalWidthPx
                logicalHeightPx = layout.totalHeightPx
                drawOffsetXPx = layout.drawOffsetXPx
                drawOffsetYPx = layout.drawOffsetYPx
                baselineFromTopPx = layout.baselineFromTopPx
            }

            val maxScaleW = MAX_BITMAP_WIDTH_PX.toFloat() / logicalWidthPx.coerceAtLeast(1f)
            val maxScaleH = MAX_BITMAP_HEIGHT_PX.toFloat() / logicalHeightPx.coerceAtLeast(1f)
            val effectiveScale = minOf(SUPERSAMPLE_FACTOR, maxScaleW, maxScaleH).coerceAtLeast(0.25f)

            val bmpW = ceil(logicalWidthPx * effectiveScale).toInt().coerceIn(1, MAX_BITMAP_WIDTH_PX)
            val bmpH = ceil(logicalHeightPx * effectiveScale).toInt().coerceIn(1, MAX_BITMAP_HEIGHT_PX)

            val renderIcon = formula.createTeXIcon(texStyle, clampedSize * effectiveScale).apply {
                setInsets(JlmInsets(0, 0, 0, 0))
                setForeground(JlmColor(colorArgb))
            }

            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val g2 = AndroidGraphics2D().apply { setCanvas(canvas) }
            val drawX = (drawOffsetXPx * effectiveScale).roundToInt()
            val drawY = (drawOffsetYPx * effectiveScale).roundToInt()
            renderIcon.paintIcon(null, g2, drawX, drawY)

            val rendered = RenderedLatex(
                bitmap = bitmap.asImageBitmap(),
                widthPx = bmpW,
                heightPx = bmpH,
                logicalWidthPx = bmpW / effectiveScale,
                logicalHeightPx = bmpH / effectiveScale,
                rawHeightPx = rawHeightPx,
                baselineFromTopPx = baselineFromTopPx
            )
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
    val blockPadHPx = with(density) { 6.dp.toPx() }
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
    val horizontalPadPx = 2f * densityScale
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

    val effectiveSpPerPx = 1f / (densityScale * fontScale).coerceAtLeast(0.5f)
    var widthSpVal = (rendered.logicalWidthPx * effectiveSpPerPx).coerceAtLeast(4f)
    var heightSpVal = (rendered.logicalHeightPx * effectiveSpPerPx).coerceAtLeast(8f)

    // Preserve exact aspect ratio if clamping extremely wide/tall formulas so baseline never shifts
    val maxWidthSp = 340f
    val maxHeightSp = 140f
    val clampScale = minOf(
        if (widthSpVal > maxWidthSp) maxWidthSp / widthSpVal else 1f,
        if (heightSpVal > maxHeightSp) maxHeightSp / heightSpVal else 1f
    )
    if (clampScale < 1f) {
        widthSpVal *= clampScale
        heightSpVal *= clampScale
    }

    return InlineTextContent(
        placeholder = Placeholder(
            width = widthSpVal.sp,
            height = heightSpVal.sp,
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
