package com.geminidesktop.android.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter

private data class PreparedSkiaShadowLayer(
    val offsetX: Float,
    val offsetY: Float,
    val paint: Paint
)

actual fun Modifier.softDiffusedShadow(
    shape: Shape,
    fillColor: Color,
    layers: List<SoftShadowLayer>
): Modifier = if (layers.isEmpty()) {
    this
} else {
    this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)

        val uniformRoundRectRadius: Float? = when (outline) {
            is Outline.Rounded -> {
                val rr = outline.roundRect
                val r = rr.topLeftCornerRadius.x
                val isUniform = rr.topLeftCornerRadius.y == r &&
                    rr.topRightCornerRadius.x == r && rr.topRightCornerRadius.y == r &&
                    rr.bottomRightCornerRadius.x == r && rr.bottomRightCornerRadius.y == r &&
                    rr.bottomLeftCornerRadius.x == r && rr.bottomLeftCornerRadius.y == r
                if (isUniform) r else null
            }
            else -> null
        }

        val composePath: Path? = when (outline) {
            is Outline.Rectangle -> null
            is Outline.Rounded -> if (uniformRoundRectRadius == null) {
                Path().apply { addRoundRect(outline.roundRect) }
            } else {
                null
            }
            is Outline.Generic -> outline.path
        }

        val preparedLayers = layers.mapNotNull { layer ->
            val blurPx = layer.blur.toPx()
            if (blurPx <= 0f || layer.alpha <= 0f) {
                null
            } else {
                // Skia Gaussian blur sigma matching Android Paint.setShadowLayer radius conversion
                val sigma = blurPx * 0.57735f + 0.5f
                val shadowPaint = Paint().apply {
                    isAntiAlias = true
                    style = PaintingStyle.Fill
                    color = layer.color.copy(alpha = layer.alpha.coerceIn(0f, 1f))
                    asFrameworkPaint().maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, sigma)
                }
                PreparedSkiaShadowLayer(
                    offsetX = layer.offsetX.toPx(),
                    offsetY = layer.offsetY.toPx(),
                    paint = shadowPaint
                )
            }
        }

        val fillPaint = if (fillColor.alpha > 0f) {
            Paint().apply {
                isAntiAlias = true
                style = PaintingStyle.Fill
                color = fillColor
            }
        } else {
            null
        }

        onDrawBehind {
            if (preparedLayers.isEmpty()) return@onDrawBehind
            drawIntoCanvas { canvas ->
                for (layer in preparedLayers) {
                    canvas.save()
                    canvas.translate(layer.offsetX, layer.offsetY)
                    when {
                        composePath != null -> canvas.drawPath(composePath, layer.paint)
                        uniformRoundRectRadius != null -> canvas.drawRoundRect(
                            left = 0f,
                            top = 0f,
                            right = size.width,
                            bottom = size.height,
                            radiusX = uniformRoundRectRadius,
                            radiusY = uniformRoundRectRadius,
                            paint = layer.paint
                        )
                        else -> canvas.drawRect(0f, 0f, size.width, size.height, layer.paint)
                    }
                    canvas.restore()
                }
                if (fillPaint != null) {
                    when {
                        composePath != null -> canvas.drawPath(composePath, fillPaint)
                        uniformRoundRectRadius != null -> canvas.drawRoundRect(
                            left = 0f,
                            top = 0f,
                            right = size.width,
                            bottom = size.height,
                            radiusX = uniformRoundRectRadius,
                            radiusY = uniformRoundRectRadius,
                            paint = fillPaint
                        )
                        else -> canvas.drawRect(0f, 0f, size.width, size.height, fillPaint)
                    }
                }
            }
        }
    }
}
