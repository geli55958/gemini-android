package com.geminidesktop.android.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

object GeminiMotion {
    const val DURATION_FAST_MS = 150
    const val DURATION_MEDIUM_MS = 260
    const val DURATION_SLOW_MS = 380
    const val STAR_ROTATION_MS = 2400

    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    fun <T> drawerSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> standardTween(durationMs: Int = DURATION_MEDIUM_MS) = tween<T>(
        durationMillis = durationMs,
        easing = StandardEasing
    )
}
