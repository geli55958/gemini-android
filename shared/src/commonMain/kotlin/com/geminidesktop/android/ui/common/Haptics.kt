package com.geminidesktop.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable

/**
 * Cross-platform tactile feedback helper for drawer snap, long-press sheets,
 * send, copy, and branch switch actions.
 */
@Stable
expect class GeminiHaptics {
    /** Tactile feedback for long-press menus, bottom sheets, and drawer snap. */
    fun longPress()

    /** Light crisp tap for send, copy, and branch switch actions. */
    fun tap()

    /** Subtle confirmation pulse for completed or committed actions. */
    fun confirm()
}

@Composable
expect fun rememberGeminiHaptics(): GeminiHaptics
