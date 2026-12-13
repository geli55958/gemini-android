package com.geminidesktop.android.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.ui.theme.GeminiMotion
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Subtle floating circular down-arrow pill that appears when the user scrolls
 * away from the bottom of the chat thread.
 */
@Composable
fun ScrollToBottomFab(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(GeminiMotion.standardTween(GeminiMotion.DURATION_FAST_MS)) +
            scaleIn(
                initialScale = 0.85f,
                animationSpec = GeminiMotion.standardTween(GeminiMotion.DURATION_FAST_MS)
            ),
        exit = fadeOut(GeminiMotion.standardTween(GeminiMotion.DURATION_FAST_MS)) +
            scaleOut(
                targetScale = 0.85f,
                animationSpec = GeminiMotion.standardTween(GeminiMotion.DURATION_FAST_MS)
            )
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = colors.bgSurfaceElevated,
            border = BorderStroke(1.dp, colors.borderSubtle),
            shadowElevation = 4.dp,
            modifier = Modifier.size(40.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "回到底部",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
