@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.geminidesktop.android.data.files

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.memcpy
import kotlin.math.max
import kotlin.math.roundToInt

actual fun platformGenerateThumbnail(imageBytes: ByteArray, maxDimensionPx: Int): ThumbnailResult? {
    if (imageBytes.isEmpty()) return null
    val data = imageBytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = imageBytes.size.toULong())
    }
    val image = UIImage.imageWithData(data) ?: return null
    val origW = image.size.useContents { width * image.scale }.roundToInt()
    val origH = image.size.useContents { height * image.scale }.roundToInt()
    if (origW <= 0 || origH <= 0) return null

    val maxSide = max(origW, origH)
    val scale = if (maxSide > maxDimensionPx) maxDimensionPx.toDouble() / maxSide.toDouble() else 1.0
    val targetW = max(1, (origW * scale).roundToInt())
    val targetH = max(1, (origH * scale).roundToInt())

    val format = UIGraphicsImageRendererFormat.defaultFormat().apply {
        this.scale = 1.0
    }
    val renderer = UIGraphicsImageRenderer(
        size = CGSizeMake(targetW.toDouble(), targetH.toDouble()),
        format = format
    )
    val resized = renderer.imageWithActions { _ ->
        image.drawInRect(CGRectMake(0.0, 0.0, targetW.toDouble(), targetH.toDouble()))
    }
    val pngData = UIImagePNGRepresentation(resized) ?: return null
    val pngBytes = nsDataToByteArray(pngData)
    if (pngBytes.isEmpty()) return null
    return ThumbnailResult(pngBytes = pngBytes, width = origW, height = origH)
}

actual fun platformDecodeImageDimensions(imageBytes: ByteArray): Pair<Int, Int>? {
    if (imageBytes.isEmpty()) return null
    val data = imageBytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = imageBytes.size.toULong())
    }
    val image = UIImage.imageWithData(data) ?: return null
    val w = image.size.useContents { width * image.scale }.roundToInt()
    val h = image.size.useContents { height * image.scale }.roundToInt()
    return if (w > 0 && h > 0) w to h else null
}

private fun nsDataToByteArray(data: NSData): ByteArray {
    val len = data.length.toInt()
    if (len == 0) return ByteArray(0)
    val out = ByteArray(len)
    val src = data.bytes ?: return ByteArray(0)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), src, data.length)
    }
    return out
}
