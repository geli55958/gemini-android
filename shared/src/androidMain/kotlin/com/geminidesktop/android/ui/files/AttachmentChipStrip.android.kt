package com.geminidesktop.android.ui.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * Android file-backed sampled bitmap decoder kept for Phase 2B `:app` consumers
 * such as `FilePreviewSheet`.
 */
fun decodeSampledBitmap(file: File, maxDimPx: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimPx * 2 || bounds.outHeight / sampleSize > maxDimPx * 2) {
        sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    BitmapFactory.decodeFile(file.absolutePath, opts)
}.getOrNull()
