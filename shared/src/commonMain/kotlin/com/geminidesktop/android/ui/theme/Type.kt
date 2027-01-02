package com.geminidesktop.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.AppFontPreset
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.snapBodyFontSizeSp

@Immutable
data class PlatformFontFamilies(
    val bodyFontFamily: FontFamily,
    val codeFontFamily: FontFamily
)

expect fun resolvePlatformFontFamilies(preset: AppFontPreset): PlatformFontFamilies

/**
 * Backward-compatible alias for primary bundled/platform reading font family.
 */
expect val AppFontFamily: FontFamily

/**
 * Backward-compatible default monospace code font family.
 */
val CodeFontFamily: FontFamily = FontFamily.Monospace

/**
 * Resolved typography package binding both main UI/reading font family and code font family
 * across all 15 Material 3 text styles and Markdown/code components.
 */
@Immutable
data class ResolvedAppTypography(
    val preset: AppFontPreset,
    val bodyFontFamily: FontFamily,
    val codeFontFamily: FontFamily,
    val typography: Typography,
    val codeTextStyle: TextStyle
)

fun resolveAppTypography(
    preset: AppFontPreset = AppFontPreset.GOOGLE_SANS,
    bodyFontSizeSp: Float = 16.0f
): ResolvedAppTypography {
    val families = resolvePlatformFontFamilies(preset)
    val typography = buildGeminiTypography(
        bodyFontFamily = families.bodyFontFamily,
        bodyFontSizeSp = bodyFontSizeSp
    )
    val codeStyle = TextStyle(
        fontFamily = families.codeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp
    )
    return ResolvedAppTypography(
        preset = preset,
        bodyFontFamily = families.bodyFontFamily,
        codeFontFamily = families.codeFontFamily,
        typography = typography,
        codeTextStyle = codeStyle
    )
}

fun geminiTypography(
    scale: FontSizeScale = FontSizeScale.MD,
    preset: AppFontPreset = AppFontPreset.GOOGLE_SANS
): Typography {
    val mappedSp = when (scale) {
        FontSizeScale.SM -> 14.5f
        FontSizeScale.MD -> 16.0f
        FontSizeScale.LG -> 17.0f
    }
    return resolveAppTypography(preset = preset, bodyFontSizeSp = mappedSp).typography
}

fun geminiTypography(
    bodyFontSizeSp: Float,
    preset: AppFontPreset = AppFontPreset.GOOGLE_SANS
): Typography = resolveAppTypography(preset = preset, bodyFontSizeSp = bodyFontSizeSp).typography

internal fun buildGeminiTypography(
    bodyFontFamily: FontFamily,
    bodyFontSizeSp: Float
): Typography {
    val chatBodySp = snapBodyFontSizeSp(bodyFontSizeSp)
    val chatLineSp = chatBodySp * 1.65f

    return Typography(
        displayLarge = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 36.sp,
            lineHeight = 44.sp
        ),
        displayMedium = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 30.sp,
            lineHeight = 38.sp
        ),
        displaySmall = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 26.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.2).sp
        ),
        headlineLarge = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 26.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.2).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 22.sp,
            lineHeight = 29.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp
        ),
        titleLarge = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp
        ),
        titleMedium = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp
        ),
        titleSmall = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.5.sp,
            lineHeight = 22.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = chatBodySp.sp,
            lineHeight = chatLineSp.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.5.sp,
            lineHeight = 22.sp
        ),
        bodySmall = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.5.sp,
            lineHeight = 19.sp
        ),
        labelLarge = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        labelMedium = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelSmall = TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    )
}

val GeminiCodeTextStyle = TextStyle(
    fontFamily = CodeFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 13.sp,
    lineHeight = 20.sp
)
