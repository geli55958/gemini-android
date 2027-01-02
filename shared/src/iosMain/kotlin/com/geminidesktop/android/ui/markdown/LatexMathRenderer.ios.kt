@file:OptIn(ExperimentalForeignApi::class)

package com.geminidesktop.android.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.util.PlatformLock
import com.geminidesktop.android.ui.common.decodeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.posix.memcpy
import kotlin.math.roundToInt

/**
 * Callback signature for an optional native iOS SwiftMath renderer registered by the Swift host.
 * Receives `(latex, fontSizePx, textColorArgb, displayMode)` and returns a rasterized
 * [ImageBitmap] (or `null` to gracefully fall back to clean Unicode/italic math typography).
 */
typealias IosSwiftMathRenderer = (
    latex: String,
    fontSizePx: Float,
    textColorArgb: Int,
    displayMode: Boolean
) -> ImageBitmap?

/**
 * Unboxed Kotlin/Native ObjC-exportable protocol for Swift hosts so primitive arguments
 * (`Float`, `Int`, `Boolean`) bridge directly to Swift `Float`, `Int32`, `Bool` without
 * `KotlinFloat`/`KotlinInt`/`KotlinBoolean` lambda boxing.
 */
interface IosSwiftMathPngRenderer {
    fun renderPng(
        latex: String,
        fontSizePx: Float,
        textColorArgb: Int,
        displayMode: Boolean
    ): NSData?
}

/**
 * Bridge allowing the iOS Swift host (Phase 3) to register a `SwiftMath` rasterizer without
 * introducing a hard CocoaPods/SPM link dependency into `:shared`.
 *
 * When unregistered or when rendering returns `null`, [LatexBlockCard] and [buildInlineLatexContent]
 * fall back seamlessly to clean formatted Unicode/monospace math typography.
 */
object IosSwiftMathBridge {
    private const val MAX_CACHE_ENTRIES = 128

    private val lock = PlatformLock()
    private var renderer: IosSwiftMathRenderer? = null
    private val cache = LinkedHashMap<String, RenderedLatex>()

    fun registerRenderer(renderer: IosSwiftMathRenderer?) {
        lock.withLock {
            this.renderer = renderer
            cache.clear()
        }
    }

    /**
     * Swift-friendly entry point accepting an unboxed [IosSwiftMathPngRenderer] backed by
     * `SwiftMath`'s `MTMathImage`, decoding returned PNG [NSData] to a Compose [ImageBitmap]
     * via Skia internally.
     */
    fun registerPngRenderer(renderer: IosSwiftMathPngRenderer?) {
        if (renderer == null) {
            registerRenderer(null)
            return
        }
        registerRenderer { latex, fontSizePx, textColorArgb, displayMode ->
            val data = renderer.renderPng(
                latex = latex,
                fontSizePx = fontSizePx,
                textColorArgb = textColorArgb,
                displayMode = displayMode
            ) ?: return@registerRenderer null
            val bytes = nsDataToByteArray(data)
            if (bytes.isEmpty()) null else decodeImageBitmap(bytes)
        }
    }

    fun clearCache() {
        lock.withLock {
            cache.clear()
        }
    }

    internal fun render(
        normalizedLatex: String,
        textSizePx: Float,
        colorArgb: Int,
        isBlock: Boolean
    ): RenderedLatex? {
        val trimmed = normalizedLatex.trim()
        if (trimmed.isEmpty()) return null
        val activeRenderer = lock.withLock { renderer } ?: return null
        val clampedSize = textSizePx.coerceIn(8f, 256f)
        val cacheKey = "$trimmed|${(clampedSize * 2f).roundToInt()}|$colorArgb|$isBlock"

        lock.withLock {
            cache.remove(cacheKey)?.let { hit ->
                cache[cacheKey] = hit
                return hit
            }
        }

        val bitmap = runCatching {
            activeRenderer(trimmed, clampedSize, colorArgb, isBlock)
        }.getOrNull() ?: return null

        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null

        val rendered = RenderedLatex(
            bitmap = bitmap,
            widthPx = w,
            heightPx = h,
            logicalWidthPx = w.toFloat(),
            logicalHeightPx = h.toFloat(),
            rawHeightPx = h.toFloat(),
            baselineFromTopPx = h.toFloat() / 2f
        )

        lock.withLock {
            cache.remove(cacheKey)
            cache[cacheKey] = rendered
            while (cache.size > MAX_CACHE_ENTRIES) {
                val eldest = cache.keys.firstOrNull() ?: break
                cache.remove(eldest)
            }
        }
        return rendered
    }
}

private fun nsDataToByteArray(data: NSData): ByteArray {
    val len = data.length.toInt()
    if (len <= 0) return ByteArray(0)
    val src = data.bytes ?: return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), src, data.length)
    }
    return out
}

actual fun applyBlockMathPlatformTextStyle(style: TextStyle): TextStyle = style

@Composable
actual fun rememberPlatformLatexRenderContext(): Any? = Unit

actual fun renderPlatformLatex(
    platformContext: Any?,
    normalizedLatex: String,
    textSizePx: Float,
    colorArgb: Int,
    isBlock: Boolean,
    textMidlineAboveBaselinePx: Float,
    horizontalPadPx: Float
): RenderedLatex? = IosSwiftMathBridge.render(
    normalizedLatex = normalizedLatex,
    textSizePx = textSizePx,
    colorArgb = colorArgb,
    isBlock = isBlock
)

@Composable
actual fun rememberPlatformTextMidlineAboveBaselinePx(style: TextStyle): Float {
    val density = LocalDensity.current
    val fontSizeSp = if (style.fontSize.isSp) style.fontSize else 16.sp
    val fontSizePx = with(density) { fontSizeSp.toPx() }
    return fontSizePx * DEFAULT_TEXT_MIDLINE_RATIO
}

@Composable
actual fun rememberPlatformInlineCodeVerticalMetrics(
    codeFontFamily: FontFamily,
    fontSizePx: Float
): InlineCodeVerticalMetrics = computeInlineCodeVerticalMetrics(fontSizePx = fontSizePx)
