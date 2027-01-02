package com.geminidesktop.android.data.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

actual fun platformGenerateThumbnail(imageBytes: ByteArray, maxDimensionPx: Int): ThumbnailResult? {
    val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, boundsOptions)
    val origWidth = boundsOptions.outWidth
    val origHeight = boundsOptions.outHeight
    if (origWidth <= 0 || origHeight <= 0) return null

    val sampleSize = ImageThumbnailer.computeInSampleSize(origWidth, origHeight, maxDimensionPx)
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

    return try {
        val out = ByteArrayOutputStream()
        val ok = scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        if (!ok) return null
        val pngBytes = out.toByteArray()
        if (pngBytes.isEmpty()) null else ThumbnailResult(pngBytes, origWidth, origHeight)
    } finally {
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
    }
}

actual fun platformDecodeImageDimensions(imageBytes: ByteArray): Pair<Int, Int>? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, opts)
    return if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
}
