package com.geminidesktop.android.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.delay
import org.scilab.forge.jlatexmath.TeXFormula
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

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
                JLatexMathAndroid.init(context.applicationContext)
                registerCjkFallbackFonts()
            }.onFailure {
                // Allow retry if initialization threw unexpectedly
                initialized.set(false)
            }
        }
    }

    private fun registerCjkFallbackFonts() {
        runCatching {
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
                        method.invoke(null, block, Typeface.SANS_SERIF)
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
 * Clean Claude-inspired display math card hosting a horizontally scrollable JLaTeXMath bitmap
 * with tap-to-copy raw LaTeX and graceful Unicode fallback while streaming or on parse error.
 */
@Composable
fun LatexBlockCard(
    rawLatex: String,
    normalizedLatex: String,
    modifier: Modifier = Modifier,
    isIncomplete: Boolean = false
) {
    val colors = GeminiTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    var copied by remember(rawLatex) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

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

    val cardShape = RoundedCornerShape(14.dp)

    DisableSelection {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clickable {
                    clipboard.setText(AnnotatedString(rawLatex))
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    copied = true
                },
            shape = cardShape,
            color = colors.bgMathBlock,
            border = BorderStroke(0.8.dp, colors.borderSubtle)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (rendered != null) {
                    val widthDp = with(density) { rendered.widthPx.toDp() }
                    val heightDp = with(density) { rendered.heightPx.toDp() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 40.dp, top = 16.dp, bottom = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = rendered.bitmap,
                            contentDescription = rawLatex,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(width = widthDp, height = heightDp)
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 40.dp, top = 14.dp, bottom = 14.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = fallbackText,
                            fontFamily = if (isIncomplete && rawLatex.contains("\\begin")) {
                                FontFamily.Monospace
                            } else {
                                FontFamily.Serif
                            },
                            fontStyle = if (isIncomplete && rawLatex.contains("\\begin")) {
                                FontStyle.Normal
                            } else {
                                FontStyle.Italic
                            },
                            fontSize = if (isIncomplete && rawLatex.contains("\\begin")) 13.sp else 16.sp,
                            lineHeight = 24.sp,
                            color = colors.textPrimary
                        )
                    }
                }

                // Subtle copy indicator in top-right corner
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (copied) {
                        Text(
                            text = "已复制",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = colors.statusSuccess
                        )
                    }
                    Icon(
                        imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                        contentDescription = "复制 LaTeX 源码",
                        tint = if (copied) colors.statusSuccess else colors.textTertiary.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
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
            modifier = Modifier.size(
                width = (rendered.widthPx / densityScale).dp,
                height = (rendered.heightPx / densityScale).dp
            )
        )
    }
}
