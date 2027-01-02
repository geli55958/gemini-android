package com.geminidesktop.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType

@Stable
actual class GeminiHaptics {
    private val mediumImpact = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)
    private val lightImpact = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
    private val notificationGenerator = UINotificationFeedbackGenerator()

    actual fun longPress() {
        mediumImpact.impactOccurred()
    }

    actual fun tap() {
        lightImpact.impactOccurred()
    }

    actual fun confirm() {
        notificationGenerator.notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
    }
}

@Composable
actual fun rememberGeminiHaptics(): GeminiHaptics = remember { GeminiHaptics() }
