package com.geminidesktop.android.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/**
 * Crisp tactile feedback helper wrapping Compose [LocalHapticFeedback] and Android [View]
 * haptic constants for drawer snap, long-press sheets, send, copy, and branch switch.
 */
@Stable
class GeminiHaptics(
    private val hapticFeedback: HapticFeedback,
    private val view: View
) {
    /** Tactile feedback for long-press menus, bottom sheets, and drawer snap. */
    fun longPress() {
        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    /** Light crisp tap for send, copy, and branch switch actions. */
    fun tap() {
        val performed = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (!performed) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    /** Subtle confirmation pulse for completed or committed actions. */
    fun confirm() {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        val performed = view.performHapticFeedback(constant)
        if (!performed) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
}

@Composable
fun rememberGeminiHaptics(): GeminiHaptics {
    val hapticFeedback = LocalHapticFeedback.current
    val view = LocalView.current
    return remember(hapticFeedback, view) {
        GeminiHaptics(
            hapticFeedback = hapticFeedback,
            view = view
        )
    }
}
