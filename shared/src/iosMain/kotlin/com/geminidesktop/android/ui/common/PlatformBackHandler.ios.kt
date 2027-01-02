package com.geminidesktop.android.ui.common

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformBackHandler(
    enabled: Boolean,
    onBack: () -> Unit
) {
    // iOS uses interactive edge-swipe gestures rather than a hardware back button.
}
