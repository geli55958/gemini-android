package com.geminidesktop.android.ui.theme

import androidx.compose.ui.text.font.FontFamily
import com.geminidesktop.android.domain.model.AppFontPreset

/**
 * Lightweight iOS font strategy: avoids bundling ~65MB CJK variable fonts into
 * `commonMain/composeResources` and delegates to native iOS SF Pro + PingFang SC
 * (`FontFamily.SansSerif`) and SF Mono / Menlo (`FontFamily.Monospace`).
 */
actual val AppFontFamily: FontFamily = FontFamily.SansSerif

actual fun resolvePlatformFontFamilies(preset: AppFontPreset): PlatformFontFamilies {
    val bodyFamily = when (preset) {
        AppFontPreset.SYSTEM -> FontFamily.Default
        AppFontPreset.GOOGLE_SANS,
        AppFontPreset.IBM_PLEX,
        AppFontPreset.MISANS -> FontFamily.SansSerif
    }
    return PlatformFontFamilies(
        bodyFontFamily = bodyFamily,
        codeFontFamily = FontFamily.Monospace
    )
}
