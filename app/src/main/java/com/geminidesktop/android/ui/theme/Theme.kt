package com.geminidesktop.android.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.core.view.WindowCompat
import com.geminidesktop.android.domain.model.AppFontPreset
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.ThemeTone

val LocalGeminiColors = staticCompositionLocalOf { WarmLightGeminiColors }
val LocalGeminiTypography = staticCompositionLocalOf {
    resolveAppTypography(preset = AppFontPreset.GOOGLE_SANS, bodyFontSizeSp = 16.0f)
}

private fun materialColorSchemeFrom(tokens: GeminiColorTokens): ColorScheme {
    return if (tokens.isDark) {
        darkColorScheme(
            primary = tokens.accentPrimary,
            onPrimary = tokens.accentFg,
            primaryContainer = tokens.bgSurfaceActive,
            onPrimaryContainer = tokens.textPrimary,
            secondary = tokens.accentFab,
            onSecondary = tokens.accentFg,
            background = tokens.bgCanvas,
            onBackground = tokens.textPrimary,
            surface = tokens.bgSurface,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.bgSurfaceTonal,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.borderDefault,
            outlineVariant = tokens.borderSubtle,
            error = tokens.statusDanger,
            onError = tokens.onStatusDanger
        )
    } else {
        lightColorScheme(
            primary = tokens.accentPrimary,
            onPrimary = tokens.accentFg,
            primaryContainer = tokens.bgSurfaceActive,
            onPrimaryContainer = tokens.textPrimary,
            secondary = tokens.accentFab,
            onSecondary = tokens.accentFg,
            background = tokens.bgCanvas,
            onBackground = tokens.textPrimary,
            surface = tokens.bgSurface,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.bgSurfaceTonal,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.borderDefault,
            outlineVariant = tokens.borderSubtle,
            error = tokens.statusDanger,
            onError = tokens.onStatusDanger
        )
    }
}

object GeminiTheme {
    val colors: GeminiColorTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalGeminiColors.current

    val typographyBundle: ResolvedAppTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalGeminiTypography.current

    val bodyFontFamily: FontFamily
        @Composable
        @ReadOnlyComposable
        get() = LocalGeminiTypography.current.bodyFontFamily

    val codeFontFamily: FontFamily
        @Composable
        @ReadOnlyComposable
        get() = LocalGeminiTypography.current.codeFontFamily

    val codeTextStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalGeminiTypography.current.codeTextStyle
}

@Composable
fun GeminiAndroidTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    themeTone: ThemeTone = ThemeTone.WARM,
    fontPreset: AppFontPreset = AppFontPreset.GOOGLE_SANS,
    fontSizeScale: FontSizeScale = FontSizeScale.MD,
    bodyFontSizeSp: Float = when (fontSizeScale) {
        FontSizeScale.SM -> 14.5f
        FontSizeScale.MD -> 16.0f
        FontSizeScale.LG -> 17.0f
    },
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val geminiColors = remember(themeTone, useDark) {
        geminiColorsFor(tone = themeTone, isDark = useDark)
    }
    val colorScheme = remember(geminiColors) {
        materialColorSchemeFrom(geminiColors)
    }
    val resolvedTypography = remember(fontPreset, bodyFontSizeSp) {
        resolveAppTypography(preset = fontPreset, bodyFontSizeSp = bodyFontSizeSp)
    }
    val textSelectionColors = remember(geminiColors.accentPrimary) {
        TextSelectionColors(
            handleColor = geminiColors.accentPrimary,
            backgroundColor = geminiColors.accentPrimary.copy(alpha = 0.28f)
        )
    }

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

    CompositionLocalProvider(
        LocalGeminiColors provides geminiColors,
        LocalGeminiTypography provides resolvedTypography,
        LocalTextSelectionColors provides textSelectionColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = resolvedTypography.typography
        ) {
            ProvideTextStyle(
                value = TextStyle(fontFamily = resolvedTypography.bodyFontFamily),
                content = content
            )
        }
    }
}
