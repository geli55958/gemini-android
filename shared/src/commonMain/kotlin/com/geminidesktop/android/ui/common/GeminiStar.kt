package com.geminidesktop.android.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.ui.theme.GeminiMotion
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.shared.resources.Res
import com.geminidesktop.shared.resources.ic_brand_mark
import org.jetbrains.compose.resources.painterResource

enum class GeminiStarState {
    IDLE,
    THINKING,
    STREAMING
}

/**
 * Unified app brand mark extracted from the current app launcher icon (`ic_brand_mark`).
 * Preserves the original two-tone interlocking-ring shading in light mode and adapts cleanly
 * in dark mode or with an explicit [tint] via `BlendMode.SrcIn` (preserving per-pixel alpha).
 */
@Composable
fun AppBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color? = null
) {
    val colors = GeminiTheme.colors
    val colorFilter = when {
        tint != null -> ColorFilter.tint(tint, BlendMode.SrcIn)
        colors.isDark -> ColorFilter.tint(colors.textPrimary, BlendMode.SrcIn)
        else -> null
    }

    Image(
        painter = painterResource(Res.drawable.ic_brand_mark),
        contentDescription = null,
        colorFilter = colorFilter,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

/**
 * Animated app brand indicator used during thinking/streaming states.
 * Renders the current app brand mark with smooth rotation and subtle pulse.
 */
@Composable
fun GeminiStar(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    state: GeminiStarState = GeminiStarState.IDLE,
    tint: Color? = null
) {
    val animatedModifier = if (state == GeminiStarState.IDLE) {
        modifier
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "app_brand_indicator")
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
            label = "brand_rotation"
        )
        val pulse by infiniteTransition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "brand_pulse"
        )
        val activeScale = if (state == GeminiStarState.THINKING) pulse else 1f
        modifier.graphicsLayer {
            rotationZ = rotation
            scaleX = activeScale
            scaleY = activeScale
        }
    }

    AppBrandMark(
        modifier = animatedModifier,
        size = size,
        tint = tint
    )
}
