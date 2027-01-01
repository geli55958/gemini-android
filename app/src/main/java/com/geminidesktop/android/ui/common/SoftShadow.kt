package com.geminidesktop.android.ui.common

import android.graphics.Paint
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class SoftShadowLayer(
    val blur: Dp,
    val offsetY: Dp = 0.dp,
    val offsetX: Dp = 0.dp,
    val alpha: Float,
    val color: Color = Color.Black
)

/**
 * Draws one or more soft diffused drop-shadow layers behind a composable via
 * [android.graphics.Paint.setShadowLayer], replacing Compose `Modifier.shadow()`'s
 * harsh dark elevation ring.
 *
 * Place BEFORE any clipping modifier so the diffused blur extends cleanly beyond bounds.
 */
fun Modifier.softDiffusedShadow(
    shape: Shape,
    fillColor: Color,
    layers: List<SoftShadowLayer>
): Modifier = if (layers.isEmpty()) {
    this
} else {
    this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val fillArgb = fillColor.toArgb()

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

        val androidPath: android.graphics.Path? = when (outline) {
            is Outline.Rectangle -> null
            is Outline.Rounded -> if (uniformRoundRectRadius == null) {
                Path().apply { addRoundRect(outline.roundRect) }.asAndroidPath()
            } else {
                null
            }
            is Outline.Generic -> outline.path.asAndroidPath()
        }

        val paints = layers.mapNotNull { layer ->
            val blurPx = layer.blur.toPx()
            if (blurPx <= 0f || layer.alpha <= 0f) {
                null
            } else {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = fillArgb
                    setShadowLayer(
                        blurPx,
                        layer.offsetX.toPx(),
                        layer.offsetY.toPx(),
                        layer.color.copy(alpha = layer.alpha.coerceIn(0f, 1f)).toArgb()
                    )
                }
            }
        }

        onDrawBehind {
            if (paints.isEmpty()) return@onDrawBehind
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                for (paint in paints) {
                    when {
                        androidPath != null -> native.drawPath(androidPath, paint)
                        uniformRoundRectRadius != null -> native.drawRoundRect(
                            0f,
                            0f,
                            size.width,
                            size.height,
                            uniformRoundRectRadius,
                            uniformRoundRectRadius,
                            paint
                        )
                        else -> native.drawRect(0f, 0f, size.width, size.height, paint)
                    }
                }
            }
        }
    }
}
