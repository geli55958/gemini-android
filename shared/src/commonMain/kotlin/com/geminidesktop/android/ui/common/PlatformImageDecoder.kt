package com.geminidesktop.android.ui.common

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Decodes encoded image bytes (PNG/JPEG/WebP/etc.) into a Compose [ImageBitmap].
 */
expect fun decodeImageBitmap(bytes: ByteArray): ImageBitmap?

/**
 * Decodes encoded image bytes into a Compose [ImageBitmap], optionally downsampling
 * large images so the longer edge stays near [maxDimPx] to avoid excess memory allocation.
 */
expect fun decodeSampledImageBitmap(bytes: ByteArray, maxDimPx: Int): ImageBitmap?
