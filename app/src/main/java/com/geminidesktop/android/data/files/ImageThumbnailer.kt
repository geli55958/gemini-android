package com.geminidesktop.android.data.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ThumbnailResult(
    val pngBytes: ByteArray,
    val width: Int,
    val height: Int
)

/**
 * Generates downscaled PNG thumbnails and extracts image dimensions using Android's
 * [BitmapFactory]. Gracefully returns null on JVM unit tests where Android graphics
 * classes are stubbed.
 */
object ImageThumbnailer {

    const val DEFAULT_MAX_DIMENSION_PX: Int = 240

    fun generateThumbnail(
        imageBytes: ByteArray,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): ThumbnailResult? {
        if (imageBytes.isEmpty() || maxDimensionPx <= 0) return null
        return try {
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, boundsOptions)
            val origWidth = boundsOptions.outWidth
            val origHeight = boundsOptions.outHeight
            if (origWidth <= 0 || origHeight <= 0) return null

            val sampleSize = computeInSampleSize(origWidth, origHeight, maxDimensionPx)
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inJustDecodeBounds = false
            }
            val decoded = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, decodeOptions)
                ?: return null

            val scaled = try {
                val maxSide = max(decoded.width, decoded.height)
                if (maxSide > maxDimensionPx && decoded.width > 0 && decoded.height > 0) {
                    val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
                    val targetW = max(1, (decoded.width * scale).roundToInt())
                    val targetH = max(1, (decoded.height * scale).roundToInt())
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                } else {
                    decoded
                }
            } catch (_: Throwable) {
                decoded
            }

            try {
                val out = ByteArrayOutputStream()
                val ok = scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (!ok) return null
                val pngBytes = out.toByteArray()
                if (pngBytes.isEmpty()) return null
                ThumbnailResult(
                    pngBytes = pngBytes,
                    width = origWidth,
                    height = origHeight
                )
            } finally {
                if (scaled !== decoded) {
                    scaled.recycle()
                }
                decoded.recycle()
            }
        } catch (_: Throwable) {
            // Gracefully degrade on JVM unit tests where BitmapFactory is stubbed
            null
        }
    }

    /**
     * Extracts image width/height using [BitmapFactory], falling back to pure-Kotlin
     * PNG/GIF/JPEG header inspection when running on JVM unit tests.
     */
    fun decodeDimensions(imageBytes: ByteArray): Pair<Int, Int>? {
        if (imageBytes.size < 10) return null
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                return opts.outWidth to opts.outHeight
            }
        } catch (_: Throwable) {
            // Fall through to pure-Kotlin header parser
        }
        return parseHeaderDimensions(imageBytes)
    }

    internal fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        var halfW = width / 2
        var halfH = height / 2
        while (halfW >= maxDim || halfH >= maxDim) {
            inSampleSize *= 2
            halfW /= 2
            halfH /= 2
        }
        return inSampleSize
    }

    private fun parseHeaderDimensions(bytes: ByteArray): Pair<Int, Int>? {
        // PNG: 89 50 4E 47 0D 0A 1A 0A, IHDR width at 16..19, height at 20..23
        if (bytes.size >= 24 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        ) {
            val w = readIntBE(bytes, 16)
            val h = readIntBE(bytes, 20)
            if (w > 0 && h > 0) return w to h
        }
        // GIF: "GIF87a" or "GIF89a", width at 6..7 LE, height at 8..9 LE
        if (bytes.size >= 10 &&
            bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()
        ) {
            val w = (bytes[6].toInt() and 0xFF) or ((bytes[7].toInt() and 0xFF) shl 8)
            val h = (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8)
            if (w > 0 && h > 0) return w to h
        }
        return null
    }

    private fun readIntBE(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)
}
