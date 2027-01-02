package com.geminidesktop.android.data.files

data class ThumbnailResult(
    val pngBytes: ByteArray,
    val width: Int,
    val height: Int
)

expect fun platformGenerateThumbnail(imageBytes: ByteArray, maxDimensionPx: Int): ThumbnailResult?

expect fun platformDecodeImageDimensions(imageBytes: ByteArray): Pair<Int, Int>?

/**
 * Cross-platform image thumbnail generator and dimension extractor.
 * Delegates bitmap scaling to Android `BitmapFactory` / iOS `UIImage` with a pure-Kotlin
 * PNG/GIF header fallback for headless unit tests.
 */
object ImageThumbnailer {

    const val DEFAULT_MAX_DIMENSION_PX: Int = 240

    fun generateThumbnail(
        imageBytes: ByteArray,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): ThumbnailResult? {
        if (imageBytes.isEmpty() || maxDimensionPx <= 0) return null
        return runCatching { platformGenerateThumbnail(imageBytes, maxDimensionPx) }.getOrNull()
    }

    fun decodeDimensions(imageBytes: ByteArray): Pair<Int, Int>? {
        if (imageBytes.size < 10) return null
        runCatching { platformDecodeImageDimensions(imageBytes) }.getOrNull()?.let { return it }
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
        if (bytes.size >= 24 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        ) {
            val w = readIntBE(bytes, 16)
            val h = readIntBE(bytes, 20)
            if (w > 0 && h > 0) return w to h
        }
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
