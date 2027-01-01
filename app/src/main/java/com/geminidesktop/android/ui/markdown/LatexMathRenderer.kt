package com.geminidesktop.android.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import com.geminidesktop.android.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.geminidesktop.android.ui.theme.AppFontFamily
import com.geminidesktop.android.ui.theme.CodeFontFamily
import com.geminidesktop.android.ui.theme.GeminiTheme
import org.scilab.forge.jlatexmath.TeXFormula
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable
import java.util.concurrent.atomic.AtomicBoolean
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
 * inline matrices/fractions expand the selection box to enclose the entire formula.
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
 * Density-scaled rendered LaTeX formula bitmap stored in [LatexMathEngine]'s LRU cache.
 */
data class RenderedLatex(
    val bitmap: ImageBitmap,
    val widthPx: Int,
    val heightPx: Int
)

private data class MathRenderKey(
    val normalizedLatex: String,
    val textSizePx: Int,
    val colorArgb: Int,
    val isBlock: Boolean
)

/**
 * Thread-safe native JLaTeXMath renderer backed by a ~10 MB byte-budget LRU bitmap cache.
 * Zero WebView overhead; falls back gracefully (`null`) on malformed or unsupported formulas.
 */
object LatexMathEngine {

    private const val MAX_CACHE_BYTES = 10 * 1024 * 1024 // 10 MB
    private const val MAX_BITMAP_WIDTH_PX = 3600
    private const val MAX_BITMAP_HEIGHT_PX = 1800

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
            // Reflectively invoke TeXFormula.registerExternalFont if present in this build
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
        isBlock: Boolean
    ): RenderedLatex? {
        val trimmed = normalizedLatex.trim()
        if (trimmed.isEmpty()) return null

        val roundedSize = textSizePx.roundToInt().coerceIn(8, 256)
        val key = MathRenderKey(
            normalizedLatex = trimmed,
            textSizePx = roundedSize,
            colorArgb = colorArgb,
            isBlock = isBlock
        )

        cache.get(key)?.let { return it }

        ensureInitialized(context)

        val paddingPx = if (isBlock) 8 else 2
        return runCatching {
            val drawable = JLatexMathDrawable.builder(trimmed)
                .textSize(roundedSize.toFloat())
                .color(colorArgb)
                .padding(paddingPx)
                .align(JLatexMathDrawable.ALIGN_LEFT)
                .build()

            val intrinsicW = drawable.intrinsicWidth
            val intrinsicH = drawable.intrinsicHeight
            if (intrinsicW <= 0 || intrinsicH <= 0) return null

            val scaleW = if (intrinsicW > MAX_BITMAP_WIDTH_PX) {
                MAX_BITMAP_WIDTH_PX.toFloat() / intrinsicW.toFloat()
            } else {
                1f
            }
            val scaleH = if (intrinsicH > MAX_BITMAP_HEIGHT_PX) {
                MAX_BITMAP_HEIGHT_PX.toFloat() / intrinsicH.toFloat()
            } else {
                1f
            }
            val scale = minOf(scaleW, scaleH)
            val bmpW = (intrinsicW * scale).roundToInt().coerceAtLeast(1)
            val bmpH = (intrinsicH * scale).roundToInt().coerceAtLeast(1)

            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            if (scale < 1f) {
                canvas.scale(scale, scale)
            }
            drawable.setBounds(0, 0, intrinsicW, intrinsicH)
            drawable.draw(canvas)

            val rendered = RenderedLatex(
                bitmap = bitmap.asImageBitmap(),
                widthPx = bmpW,
                heightPx = bmpH
            )
            cache.put(key, rendered)
            rendered
        }.getOrNull()
    }
}

/**
 * Frameless, natively selectable display LaTeX block that scales wide formulas down to at most
 * `minOf(maxWidth, 340.dp)` (two side-by-side 3x3 matrices) without breaking `SelectionContainer`
 * handles, and uses a single PUA sentinel so copying restores full `$$...$$` LaTeX source.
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
    val colorArgb = colors.textPrimary.toArgb()

    val rendered = remember(normalizedLatex, textSizePx, colorArgb, isIncomplete) {
        if (isIncomplete) {
            null
        } else {
            LatexMathEngine.render(
                context = context,
                normalizedLatex = normalizedLatex,
                textSizePx = textSizePx,
                colorArgb = colorArgb,
                isBlock = true
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (rendered != null) {
            val padPx = with(density) { 4.dp.toPx() }
            val maxMathWidthDp = minOf(maxWidth, 340.dp)
            val maxMathWidthPx = with(density) { maxMathWidthDp.toPx() }.coerceAtLeast(1f)
            val maxContentWidthPx = (maxMathWidthPx - padPx * 2f).coerceAtLeast(1f)
            val scale = if (rendered.widthPx > maxContentWidthPx) {
                maxContentWidthPx / rendered.widthPx.toFloat()
            } else {
                1f
            }
            val targetWidthPx = (rendered.widthPx * scale).coerceAtLeast(1f)
            val targetHeightPx = (rendered.heightPx * scale).coerceAtLeast(1f)
            val placeholderWidthPx = targetWidthPx + padPx * 2f
            val placeholderHeightPx = targetHeightPx + padPx * 2f
            val widthSp = computePlaceholderSp(placeholderWidthPx, density.density, density.fontScale)
            val heightSp = computePlaceholderSp(placeholderHeightPx, density.density, density.fontScale)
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
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = rendered.bitmap,
                                contentDescription = rawLatex,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                )
            }
            val baseBodyStyle = MaterialTheme.typography.bodyLarge
            val blockTextStyle = remember(baseBodyStyle, displaySp) {
                resolveBlockMathTextStyle(baseBodyStyle, displaySp)
            }

            Text(
                text = annotated,
                inlineContent = inlineContent,
                style = blockTextStyle,
                modifier = Modifier.fillMaxWidth()
            )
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
                    CodeFontFamily
                } else {
                    AppFontFamily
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            )
        }
    }
}

/**
 * Renders an inline LaTeX formula into an [InlineTextContent] aligned to `TextCenter`,
 * returning `null` if JLaTeXMath cannot render it (so callers append Unicode fallback text).
 */
fun buildInlineLatexContent(
    context: Context,
    segment: MathSegment,
    fontSizePx: Float,
    colorArgb: Int,
    densityScale: Float,
    fontScale: Float
): InlineTextContent? {
    val rendered = LatexMathEngine.render(
        context = context,
        normalizedLatex = segment.normalizedLatex,
        textSizePx = fontSizePx * 1.04f,
        colorArgb = colorArgb,
        isBlock = false
    ) ?: return null

    val effectiveSpPerPx = 1f / (densityScale * fontScale).coerceAtLeast(0.5f)
    val widthSp = (rendered.widthPx * effectiveSpPerPx).coerceIn(6f, 340f).sp
    val heightSp = (rendered.heightPx * effectiveSpPerPx).coerceIn(10f, 120f).sp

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
            modifier = Modifier.fillMaxSize()
        )
    }
}
