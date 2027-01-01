package com.geminidesktop.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.R
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.snapBodyFontSizeSp

internal const val MISANS_WGHT_LIGHT = 250
internal const val MISANS_WGHT_NORMAL = 330
internal const val MISANS_WGHT_MEDIUM = 380
internal const val MISANS_WGHT_SEMIBOLD = 520
internal const val MISANS_WGHT_BOLD = 630

/**
 * Global unified UI & reading font family backed by bundled MiSans VF (`wght` axis: 150..700).
 * Eliminates OEM/system custom theme font hijacking across all screens.
 */
@OptIn(ExperimentalTextApi::class)
val AppFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.misans_vf,
        weight = FontWeight.Light,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(MISANS_WGHT_LIGHT)
        )
    ),
    Font(
        resId = R.font.misans_vf,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(MISANS_WGHT_NORMAL)
        )
    ),
    Font(
        resId = R.font.misans_vf,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(MISANS_WGHT_MEDIUM)
        )
    ),
    Font(
        resId = R.font.misans_vf,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(MISANS_WGHT_SEMIBOLD)
        )
    ),
    Font(
        resId = R.font.misans_vf,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(MISANS_WGHT_BOLD)
        )
    )
)

/**
 * Monospace font family strictly reserved for code blocks, inline code, and code/log previews.
 */
val CodeFontFamily: FontFamily = FontFamily.Monospace

fun geminiTypography(scale: FontSizeScale = FontSizeScale.MD): Typography {
    val mappedSp = when (scale) {
        FontSizeScale.SM -> 14.5f
        FontSizeScale.MD -> 16.0f
        FontSizeScale.LG -> 17.0f
    }
    return geminiTypography(bodyFontSizeSp = mappedSp)
}

fun geminiTypography(bodyFontSizeSp: Float): Typography {
    val chatBodySp = snapBodyFontSizeSp(bodyFontSizeSp)
    val chatLineSp = chatBodySp * 1.65f

    return Typography(
        displayLarge = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 36.sp,
            lineHeight = 44.sp
        ),
        displayMedium = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 30.sp,
            lineHeight = 38.sp
        ),
        displaySmall = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 26.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.2).sp
        ),
        headlineLarge = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 26.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.2).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 22.sp,
            lineHeight = 29.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp
        ),
        titleLarge = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp
        ),
        titleMedium = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp
        ),
        titleSmall = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.5.sp,
            lineHeight = 22.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = chatBodySp.sp,
            lineHeight = chatLineSp.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.5.sp,
            lineHeight = 22.sp
        ),
        bodySmall = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.5.sp,
            lineHeight = 19.sp
        ),
        labelLarge = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        labelMedium = TextStyle(
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelSmall = TextStyle(
            fontFamily = AppFontFamily,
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
