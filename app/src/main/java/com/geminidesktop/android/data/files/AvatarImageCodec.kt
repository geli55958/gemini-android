package com.geminidesktop.android.data.files

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.max
import kotlin.math.min

/**
 * Encodes, decodes, and caches local user avatars as compact `data:image/...;base64,...` strings.
 * Uses [java.util.Base64] so pure data-URL helpers run on both Android (`minSdk = 26`) and JVM tests.
 */
object AvatarImageCodec {

    const val DEFAULT_AVATAR_SIZE_PX: Int = 256
    const val MAX_DECODED_BYTES: Int = 2 * 1024 * 1024
    const val JPEG_QUALITY: Int = 90
    private const val MAX_DECODED_SIDE_PX: Int = 4096
    private const val CACHE_CAPACITY: Int = 4

    private val cacheLock = Any()
    private val imageBitmapCache = object : LinkedHashMap<String, ImageBitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
            return size > CACHE_CAPACITY
        }
    }

    fun getCachedImageBitmap(avatarDataUrl: String?): ImageBitmap? {
        if (avatarDataUrl.isNullOrBlank()) return null
        return synchronized(cacheLock) {
            imageBitmapCache[avatarDataUrl]
        }
    }

    fun clearCache() {
        synchronized(cacheLock) {
            imageBitmapCache.clear()
        }
    }

    fun formatDataUrl(mimeType: String, imageBytes: ByteArray): String {
        val encoded = Base64.getEncoder().encodeToString(imageBytes)
        return "data:$mimeType;base64,$encoded"
    }

    fun decodeDataUrlBytes(dataUrl: String?): ByteArray? {
        if (dataUrl.isNullOrBlank()) return null
        val commaIndex = dataUrl.indexOf(',')
        if (commaIndex <= 0 || commaIndex >= dataUrl.lastIndex) return null

        val header = dataUrl.substring(0, commaIndex).trim().lowercase()
        if (!header.startsWith("data:image/") || !header.endsWith(";base64")) {
            return null
        }

        val payload = dataUrl.substring(commaIndex + 1).filterNot { it.isWhitespace() }
        val bytes = runCatching {
            Base64.getDecoder().decode(payload)
        }.getOrNull() ?: return null

        if (bytes.isEmpty() || bytes.size > MAX_DECODED_BYTES) {
            return null
        }
        return bytes
    }

    fun decodeImageBitmap(avatarDataUrl: String?): ImageBitmap? {
        if (avatarDataUrl.isNullOrBlank()) return null
        getCachedImageBitmap(avatarDataUrl)?.let { return it }

        val bytes = decodeDataUrlBytes(avatarDataUrl) ?: return null
        val imageBitmap = runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull() ?: return null

        synchronized(cacheLock) {
            imageBitmapCache[avatarDataUrl] = imageBitmap
        }
        return imageBitmap
    }

    internal fun computeAvatarSampleSize(width: Int, height: Int, targetSquarePx: Int): Int {
        if (width <= 0 || height <= 0 || targetSquarePx <= 0) return 1
        val minSide = min(width, height)
        val maxSide = max(width, height)
        var sampleSize = 1
        while (minSide / (sampleSize * 2) >= targetSquarePx) {
            sampleSize *= 2
        }
        while (maxSide / sampleSize > MAX_DECODED_SIDE_PX) {
            sampleSize *= 2
        }
        return sampleSize
    }

    fun encodeAvatarFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        maxSizePx: Int = DEFAULT_AVATAR_SIZE_PX
    ): String? {
        if (maxSizePx <= 0) return null
        return runCatching {
            // Pass 1: read EXIF orientation (best-effort)
            val orientation = runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

            // Pass 2: read image bounds without allocating pixel memory
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            // Pass 3: sampled decode
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = computeAvatarSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
                inJustDecodeBounds = false
            }
            val decoded = contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@runCatching null

            var oriented: Bitmap = decoded
            var cropped: Bitmap = decoded
            var finalBitmap: Bitmap = decoded
            try {
                oriented = applyExifOrientation(decoded, orientation)

                val side = min(oriented.width, oriented.height)
                if (side <= 0) return@runCatching null
                val left = (oriented.width - side) / 2
                val top = (oriented.height - side) / 2
                cropped = if (left == 0 && top == 0 && oriented.width == side && oriented.height == side) {
                    oriented
                } else {
                    Bitmap.createBitmap(oriented, left, top, side, side)
                }

                finalBitmap = if (side > maxSizePx) {
                    Bitmap.createScaledBitmap(cropped, maxSizePx, maxSizePx, true)
                } else {
                    cropped
                }

                val preserveAlpha = hasTransparentPixel(finalBitmap)
                val out = ByteArrayOutputStream()
                val (format, quality, mimeType) = if (preserveAlpha) {
                    Triple(Bitmap.CompressFormat.PNG, 100, "image/png")
                } else {
                    Triple(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, "image/jpeg")
                }
                val compressed = finalBitmap.compress(format, quality, out)
                if (!compressed) return@runCatching null

                val bytes = out.toByteArray()
                if (bytes.isEmpty() || bytes.size > MAX_DECODED_BYTES) return@runCatching null

                formatDataUrl(mimeType, bytes)
            } finally {
                if (finalBitmap !== cropped && finalBitmap !== oriented && finalBitmap !== decoded) {
                    finalBitmap.recycle()
                }
                if (cropped !== oriented && cropped !== decoded) {
                    cropped.recycle()
                }
                if (oriented !== decoded) {
                    oriented.recycle()
                }
                decoded.recycle()
            }
        }.getOrNull()
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun hasTransparentPixel(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (pixel in pixels) {
            if ((pixel ushr 24) < 255) return true
        }
        return false
    }
}
