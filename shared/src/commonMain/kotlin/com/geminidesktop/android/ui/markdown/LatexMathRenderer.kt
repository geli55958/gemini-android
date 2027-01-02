package com.geminidesktop.android.ui.markdown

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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlin.math.ceil

/**
 * Maps rendered inline/block LaTeX formulas to single-character Unicode Private Use Area (PUA)
 * sentinels (`U+E100 + index`) so `SelectionContainer` treats each formula as one atomic
 * selectable unit without word-splitting, and expands sentinels back to `$$...$$` / `$...$`
 * when copied to the clipboard.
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
const val INLINE_MATH_FONT_SCALE = 1.07f

/**
 * Fallback scale when a tall formula cannot be promoted to display math (e.g. inside a table cell
 * or heading) and its raw height still exceeds `2.0x` body font size.
 */
const val COMPACT_TALL_INLINE_MATH_SCALE = 0.80f

/**
 * Default optical midline above baseline (`halfCap = textSizePx * 0.35f`) when live font metrics
 * are unavailable.
 */
const val DEFAULT_TEXT_MIDLINE_RATIO = 0.35f

/**
 * Minimum safety margin (logical px) around inline and block TeX boxes so glyph anti-aliasing,
 * italic overhangs, descender tails (`j`, `g`), and matrix bracket hooks can never touch edges.
 */
const val INLINE_SAFETY_PAD_PX = 6f
const val BLOCK_SAFETY_PAD_V_PX = 12f
const val BLOCK_SAFETY_PAD_H_PX = 12f

/**
 * Applies platform-specific block-math text style adjustments (e.g. `includeFontPadding = false`
 * on Android so `StaticLayout` selection highlight covers the full placeholder height).
 */
expect fun applyBlockMathPlatformTextStyle(style: TextStyle): TextStyle

/**
 * Clears inherited `lineHeight` on standalone display math blocks so selection highlight
 * spans the full height of multi-row matrices without clipping.
 */
fun resolveBlockMathTextStyle(baseStyle: TextStyle, displaySp: TextUnit): TextStyle =
    applyBlockMathPlatformTextStyle(
        baseStyle.copy(
            fontSize = displaySp,
            lineHeight = TextUnit.Unspecified,
            textAlign = TextAlign.Center
        )
    )

/**
 * Uses `LineHeightStyle.Mode.Minimum` for text lines containing inline LaTeX formulas so tall
 * inline fractions expand the selection box cleanly without clipping the formula.
 */
fun resolveInlineMathTextStyle(baseStyle: TextStyle): TextStyle =
    baseStyle.copy(
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Proportional,
            trim = LineHeightStyle.Trim.None,
            mode = LineHeightStyle.Mode.Minimum
        )
    )

fun computePlaceholderSp(
    targetPx: Float,
    densityScale: Float,
    fontScale: Float
): TextUnit = (targetPx.coerceAtLeast(1f) / (densityScale * fontScale).coerceAtLeast(0.5f)).sp

/**
 * Pure geometric layout for placing a TeX formula (true `ascent` above baseline, true `descent`
 * below baseline) inside a padded bitmap with guaranteed transparent safety margins on all 4 sides.
 */
data class LatexCanvasLayout(
    val totalWidthPx: Float,
    val totalHeightPx: Float,
    val drawOffsetXPx: Float,
    val drawOffsetYPx: Float,
    val baselineFromTopPx: Float,
    val rawHeightPx: Float
)

/**
 * Symmetric non-clipping baseline layout for inline LaTeX rendered inside Compose
 * [PlaceholderVerticalAlign.TextCenter].
 */
fun computeInlineBaselineLayout(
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
fun computeBlockMathLayout(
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
 * Checks whether all 4 outer 1-pixel perimeter edges (top row, bottom row, left column, right
 * column) of an ARGB pixel buffer are completely transparent (`alpha == 0`).
 */
fun hasTransparentBorder(pixels: IntArray, width: Int, height: Int): Boolean {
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
 * Density-scaled rendered LaTeX formula bitmap returned by platform engines
 * (JLaTeXMath on Android, optional SwiftMath bridge on iOS).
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

@Composable
expect fun rememberPlatformLatexRenderContext(): Any?

expect fun renderPlatformLatex(
    platformContext: Any?,
    normalizedLatex: String,
    textSizePx: Float,
    colorArgb: Int,
    isBlock: Boolean,
    textMidlineAboveBaselinePx: Float = textSizePx * DEFAULT_TEXT_MIDLINE_RATIO,
    horizontalPadPx: Float = if (isBlock) BLOCK_SAFETY_PAD_H_PX else INLINE_SAFETY_PAD_PX
): RenderedLatex?

@Composable
expect fun rememberPlatformTextMidlineAboveBaselinePx(style: TextStyle): Float

@Composable
expect fun rememberPlatformInlineCodeVerticalMetrics(
    codeFontFamily: FontFamily,
    fontSizePx: Float
): InlineCodeVerticalMetrics

/**
 * Frameless, natively selectable display LaTeX block:
 * - Centered when it fits the container width (with horizontal scroll disabled so drawer gestures
 *   remain unobstructed)
 * - Smoothly horizontally scrollable without shrinking or clipping when wider than the container
 * - Uses a single PUA sentinel so copying restores full `$$...$$` LaTeX source
 * - Gracefully degrades to clean Unicode/monospace math typography when the platform engine
 *   is unavailable or the formula is still streaming.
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
    val platformContext = rememberPlatformLatexRenderContext()
    val density = LocalDensity.current

    val bodyFontSize = MaterialTheme.typography.bodyLarge.fontSize
    val displaySp = if (bodyFontSize.isSp) bodyFontSize * 1.12f else 18.sp
    val textSizePx = with(density) { displaySp.toPx() }
    val blockPadHPx = with(density) { 10.dp.toPx() }
    val colorArgb = colors.textPrimary.toArgb()

    val rendered = remember(platformContext, normalizedLatex, textSizePx, blockPadHPx, colorArgb, isIncomplete) {
        if (isIncomplete) {
            null
        } else {
            renderPlatformLatex(
                platformContext = platformContext,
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
 * [PlaceholderVerticalAlign.TextCenter], returning `null` if the platform renderer cannot render
 * it (so callers append clean Unicode fallback text).
 */
fun buildInlineLatexContent(
    platformContext: Any?,
    segment: MathSegment,
    fontSizePx: Float,
    colorArgb: Int,
    densityScale: Float,
    fontScale: Float,
    textMidlineAboveBaselinePx: Float = fontSizePx * DEFAULT_TEXT_MIDLINE_RATIO
): InlineTextContent? {
    val horizontalPadPx = maxOf(2f * densityScale, INLINE_SAFETY_PAD_PX)
    val initialRendered = renderPlatformLatex(
        platformContext = platformContext,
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
        renderPlatformLatex(
            platformContext = platformContext,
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
