package com.geminidesktop.android.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.ThemeMode

val LocalGeminiColors = staticCompositionLocalOf { LightGeminiColors }

private val LightMaterialColorScheme = lightColorScheme(
    primary = LightGeminiColors.accentPrimary,
    onPrimary = Color.White,
    primaryContainer = LightGeminiColors.bgSurfaceActive,
    onPrimaryContainer = LightGeminiColors.textPrimary,
    secondary = LightGeminiColors.accentFab,
    onSecondary = Color.White,
    background = LightGeminiColors.bgCanvas,
    onBackground = LightGeminiColors.textPrimary,
    surface = LightGeminiColors.bgSurface,
    onSurface = LightGeminiColors.textPrimary,
    surfaceVariant = LightGeminiColors.bgSurfaceTonal,
    onSurfaceVariant = LightGeminiColors.textSecondary,
    outline = LightGeminiColors.borderDefault,
    outlineVariant = LightGeminiColors.borderSubtle,
    error = LightGeminiColors.statusDanger,
    onError = Color.White
)

private val DarkMaterialColorScheme = darkColorScheme(
    primary = DarkGeminiColors.accentPrimary,
    onPrimary = Color(0xFF062E6F),
    primaryContainer = DarkGeminiColors.bgSurfaceActive,
    onPrimaryContainer = DarkGeminiColors.textPrimary,
    secondary = DarkGeminiColors.accentFab,
    onSecondary = Color.White,
    background = DarkGeminiColors.bgCanvas,
    onBackground = DarkGeminiColors.textPrimary,
    surface = DarkGeminiColors.bgSurface,
    onSurface = DarkGeminiColors.textPrimary,
    surfaceVariant = DarkGeminiColors.bgSurfaceTonal,
    onSurfaceVariant = DarkGeminiColors.textSecondary,
    outline = DarkGeminiColors.borderDefault,
    outlineVariant = DarkGeminiColors.borderSubtle,
    error = DarkGeminiColors.statusDanger,
    onError = Color(0xFF601410)
)

object GeminiTheme {
    val colors: GeminiColorTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalGeminiColors.current
}

@Composable
fun GeminiAndroidTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    fontSizeScale: FontSizeScale = FontSizeScale.MD,
    bodyFontSizeSp: Float = when (fontSizeScale) {
        FontSizeScale.SM -> 14.5f
        FontSizeScale.MD -> 15.5f
        FontSizeScale.LG -> 17.0f
    },
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val geminiColors = if (useDark) DarkGeminiColors else LightGeminiColors
    val colorScheme = if (useDark) DarkMaterialColorScheme else LightMaterialColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalGeminiColors provides geminiColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = geminiTypography(bodyFontSizeSp = bodyFontSizeSp),
            content = content
        )
    }
}
