package com.geminidesktop.android.ui.drawer

import com.geminidesktop.android.ui.common.PlatformBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.ui.theme.GeminiMotion
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.launch

/**
 * Horizontal Push/Slide Navigation Drawer container.
 *
 * Swiping right from the left edge (or toggling [isOpen]) smoothly translates both the
 * full-screen drawer in from the left with subtle parallax and pushes the main canvas to
 * the right using spring physics (`DampingRatioNoBouncy`, `StiffnessMediumLow`).
 */
@Composable
fun PushSlideDrawerContainer(
    isOpen: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    gesturesEnabled: Boolean = true,
    edgeSwipeWidth: Dp = 36.dp,
    drawerContent: @Composable () -> Unit,
    mainContent: @Composable () -> Unit
) {
    val colors = GeminiTheme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // 0f = closed (mainContent visible), 1f = fully open (drawerContent visible)
    val progress = remember { Animatable(if (isOpen) 1f else 0f) }

    LaunchedEffect(isOpen) {
        val target = if (isOpen) 1f else 0f
        if (progress.targetValue != target) {
            progress.animateTo(
                targetValue = target,
                animationSpec = GeminiMotion.drawerSpring()
            )
        }
    }

    PlatformBackHandler(enabled = isOpen) {
        onOpenChange(false)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val edgeSwipePx = with(density) { edgeSwipeWidth.toPx() }

        val gestureModifier = if (gesturesEnabled) {
            Modifier.pointerInput(isOpen, widthPx) {
                var trackingDrag = false
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        trackingDrag = isOpen || offset.x <= edgeSwipePx
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!trackingDrag) return@detectHorizontalDragGestures
                        change.consume()
                        val next = (progress.value + dragAmount / widthPx).coerceIn(0f, 1f)
                        scope.launch {
                            progress.snapTo(next)
                        }
                    },
                    onDragEnd = {
                        if (!trackingDrag) return@detectHorizontalDragGestures
                        trackingDrag = false
                        val shouldOpen = if (isOpen) {
                            progress.value > 0.72f
                        } else {
                            progress.value > 0.25f
                        }
                        if (shouldOpen != isOpen) {
                            onOpenChange(shouldOpen)
                        } else {
                            scope.launch {
                                progress.animateTo(
                                    targetValue = if (shouldOpen) 1f else 0f,
                                    animationSpec = GeminiMotion.drawerSpring()
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        if (!trackingDrag) return@detectHorizontalDragGestures
                        trackingDrag = false
                        scope.launch {
                            progress.animateTo(
                                targetValue = if (isOpen) 1f else 0f,
                                animationSpec = GeminiMotion.drawerSpring()
                            )
                        }
                    }
                )
            }
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(gestureModifier)
        ) {
            // Drawer layer with subtle horizontal parallax underneath the pushed canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value
                        translationX = -0.20f * (1f - p) * widthPx
                        alpha = (0.65f + 0.35f * p).coerceIn(0f, 1f)
                    }
            ) {
                drawerContent()
            }

            // Subtle scrim during transition
            if (progress.value in 0.001f..0.999f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.drawerScrim.copy(alpha = colors.drawerScrim.alpha * (1f - progress.value)))
                )
            }

            // Main content layer pushed horizontally to the right
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = progress.value * widthPx
                    }
                    .shadow(
                        elevation = if (progress.value > 0.005f) 8.dp else 0.dp,
                        clip = false
                    )
            ) {
                mainContent()

                // Subtle 1dp left edge divider on the pushed main canvas
                if (progress.value > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(colors.borderSubtle)
                    )
                }
            }
        }
    }
}
