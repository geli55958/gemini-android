package com.geminidesktop.android.ui.common

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
 * Draws one or more soft diffused drop-shadow layers behind a composable, replacing
 * Compose `Modifier.shadow()`'s harsh dark elevation ring.
 *
 * Place BEFORE any clipping modifier so the diffused blur extends cleanly beyond bounds.
 */
expect fun Modifier.softDiffusedShadow(
    shape: Shape,
    fillColor: Color,
    layers: List<SoftShadowLayer>
): Modifier
