package com.geminidesktop.android.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.ui.theme.GeminiMotion

enum class GeminiStarState {
    IDLE,
    THINKING,
    STREAMING
}

private val StarRed = Color(0xFFEA4335)
private val StarYellow = Color(0xFFFBBC04)
private val StarGreen = Color(0xFF34A853)
private val StarBlue = Color(0xFF4285F4)

/**
 * Clean-room 4-point 4-color Gemini sparkle rendered via Compose Canvas:
 * Top = Red (#EA4335), Left = Yellow (#FBBC04), Bottom = Green (#34A853),
 * Right = Blue (#4285F4) with a soft luminous center.
 */
@Composable
fun GeminiStar(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    state: GeminiStarState = GeminiStarState.IDLE
) {
    val infiniteTransition = rememberInfiniteTransition(label = "gemini_star")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == GeminiStarState.THINKING) 1800 else GeminiMotion.STAR_ROTATION_MS,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "star_rotation"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "star_pulse"
    )

    val activeRotation = if (state == GeminiStarState.IDLE) 0f else rotation
    val activeScale = if (state == GeminiStarState.THINKING) pulse else 1f

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sx = w / 24f
        val sy = h / 24f

        val starPath = Path().apply {
            moveTo(12f * sx, 1f * sy)
            cubicTo(12.35f * sx, 7.35f * sy, 16.65f * sx, 11.65f * sy, 23f * sx, 12f * sy)
            cubicTo(16.65f * sx, 12.35f * sy, 12.35f * sx, 16.65f * sy, 12f * sx, 23f * sy)
            cubicTo(11.65f * sx, 16.65f * sy, 7.35f * sx, 12.35f * sy, 1f * sx, 12f * sy)
            cubicTo(7.35f * sx, 11.65f * sy, 11.65f * sx, 7.35f * sy, 12f * sx, 1f * sy)
            close()
        }

        rotate(degrees = activeRotation) {
            scale(scale = activeScale) {
                clipPath(starPath) {
                    // Base blue fill
                    drawRect(color = StarBlue)

                    // Top Red radial lobe
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(StarRed, StarRed.copy(alpha = 0f)),
                            center = Offset(w * 0.5f, h * 0.08f),
                            radius = w * 0.62f
                        )
                    )

                    // Left Yellow radial lobe
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(StarYellow, StarYellow.copy(alpha = 0f)),
                            center = Offset(w * 0.08f, h * 0.5f),
                            radius = w * 0.62f
                        )
                    )

                    // Bottom Green radial lobe
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(StarGreen, StarGreen.copy(alpha = 0f)),
                            center = Offset(w * 0.5f, h * 0.92f),
                            radius = w * 0.62f
                        )
                    )

                    // Right Blue radial lobe
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(StarBlue, StarBlue.copy(alpha = 0f)),
                            center = Offset(w * 0.92f, h * 0.5f),
                            radius = w * 0.62f
                        )
                    )

                    // Soft luminous center
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                            center = Offset(w * 0.5f, h * 0.5f),
                            radius = w * 0.24f
                        )
                    )
                }
            }
        }
    }
}
