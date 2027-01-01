package com.geminidesktop.android.ui.theme

import android.content.Context
import android.os.Build
import androidx.annotation.FontRes
import androidx.annotation.RequiresApi
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.geminidesktop.android.R
import com.geminidesktop.android.domain.model.AppFontPreset
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.snapBodyFontSizeSp
import java.util.concurrent.ConcurrentHashMap

internal const val MISANS_WGHT_LIGHT = 250
internal const val MISANS_WGHT_NORMAL = 330
internal const val MISANS_WGHT_MEDIUM = 380
internal const val MISANS_WGHT_SEMIBOLD = 520
internal const val MISANS_WGHT_BOLD = 630

internal const val STANDARD_WGHT_NORMAL = 400
internal const val STANDARD_WGHT_MEDIUM = 500
internal const val STANDARD_WGHT_SEMIBOLD = 600
internal const val STANDARD_WGHT_BOLD = 700

/**
 * Custom [AndroidFont] that performs glyph-by-glyph Latin + CJK merging on Android 10+ (API 29+)
 * via [android.graphics.Typeface.CustomFallbackBuilder] with synchronized variable `'wght'` axes
 * and an in-memory [ConcurrentHashMap] typeface cache to prevent scroll jank.
 */
@OptIn(ExperimentalTextApi::class)
internal class MergedVariableAndroidFont(
    @FontRes val primaryResId: Int,
    @FontRes val fallbackResId: Int,
    override val weight: FontWeight,
    override val style: FontStyle = FontStyle.Normal,
    val wghtAxisValue: Int = weight.weight
) : AndroidFont(
    loadingStrategy = FontLoadingStrategy.Blocking,
    typefaceLoader = MergedVariableTypefaceLoader,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(wghtAxisValue)
    )
) {
    internal fun cacheKey(): String =
        "$primaryResId:$fallbackResId:$wghtAxisValue:${if (style == FontStyle.Italic) 1 else 0}"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MergedVariableAndroidFont) return false
        return primaryResId == other.primaryResId &&
            fallbackResId == other.fallbackResId &&
            weight == other.weight &&
            style == other.style &&
            wghtAxisValue == other.wghtAxisValue
    }

    override fun hashCode(): Int {
        var result = primaryResId
        result = 31 * result + fallbackResId
        result = 31 * result + weight.hashCode()
        result = 31 * result + style.hashCode()
        result = 31 * result + wghtAxisValue
        return result
    }
}

private object MergedVariableTypefaceLoader : AndroidFont.TypefaceLoader {
    private val typefaceCache = ConcurrentHashMap<String, android.graphics.Typeface>()

    override fun loadBlocking(context: Context, font: AndroidFont): android.graphics.Typeface? {
        if (font !is MergedVariableAndroidFont) return null
        val key = font.cacheKey()
        typefaceCache[key]?.let { return it }
        val built = buildMergedTypeface(context.applicationContext ?: context, font) ?: return null
        return typefaceCache.putIfAbsent(key, built) ?: built
    }

    override suspend fun awaitLoad(context: Context, font: AndroidFont): android.graphics.Typeface? {
        return loadBlocking(context, font)
    }

    private fun buildMergedTypeface(
        context: Context,
        font: MergedVariableAndroidFont
    ): android.graphics.Typeface? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching {
                buildApi29MergedTypeface(context, font)
            }.getOrElse {
                runCatching { ResourcesCompat.getFont(context, font.fallbackResId) }.getOrNull()
                    ?: android.graphics.Typeface.DEFAULT
            }
        }
        return runCatching {
            ResourcesCompat.getFont(context, font.fallbackResId)
        }.getOrNull() ?: android.graphics.Typeface.DEFAULT
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildApi29MergedTypeface(
        context: Context,
        font: MergedVariableAndroidFont
    ): android.graphics.Typeface {
        val slant = if (font.style == FontStyle.Italic) {
            android.graphics.fonts.FontStyle.FONT_SLANT_ITALIC
        } else {
            android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT
        }
        val variationSettings = "'wght' ${font.wghtAxisValue}"
        val primary = android.graphics.fonts.Font.Builder(context.resources, font.primaryResId)
            .setWeight(font.wghtAxisValue)
            .setSlant(slant)
            .setFontVariationSettings(variationSettings)
            .build()
        val fallback = android.graphics.fonts.Font.Builder(context.resources, font.fallbackResId)
            .setWeight(font.wghtAxisValue)
            .setSlant(slant)
            .setFontVariationSettings(variationSettings)
            .build()
        val primaryFamily = android.graphics.fonts.FontFamily.Builder(primary).build()
        val fallbackFamily = android.graphics.fonts.FontFamily.Builder(fallback).build()
        return android.graphics.Typeface.CustomFallbackBuilder(primaryFamily)
            .addCustomFallback(fallbackFamily)
            .setStyle(android.graphics.fonts.FontStyle(font.wghtAxisValue, slant))
            .setSystemFallback("sans-serif")
            .build()
    }
}

/**
 * Bundled MiSans VF (`wght` axis: 150..700) with calibrated non-standard optical weights.
 */
@OptIn(ExperimentalTextApi::class)
val MiSansFontFamily: FontFamily = FontFamily(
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
 * Google Sans Flex + Noto Sans SC merged font family on API 29+.
 */
internal val GoogleSansMergedApi29FontFamily: FontFamily = FontFamily(
    MergedVariableAndroidFont(
        primaryResId = R.font.google_sans_flex_vf,
        fallbackResId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Normal,
        wghtAxisValue = STANDARD_WGHT_NORMAL
    ),
    MergedVariableAndroidFont(
        primaryResId = R.font.google_sans_flex_vf,
        fallbackResId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Medium,
        wghtAxisValue = STANDARD_WGHT_MEDIUM
    ),
    MergedVariableAndroidFont(
        primaryResId = R.font.google_sans_flex_vf,
        fallbackResId = R.font.noto_sans_sc_vf,
        weight = FontWeight.SemiBold,
        wghtAxisValue = STANDARD_WGHT_SEMIBOLD
    ),
    MergedVariableAndroidFont(
        primaryResId = R.font.google_sans_flex_vf,
        fallbackResId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Bold,
        wghtAxisValue = STANDARD_WGHT_BOLD
    )
)

/**
 * Fallback Google Modern body font family for API < 29 using bundled Noto Sans SC VF.
 */
@OptIn(ExperimentalTextApi::class)
internal val NotoSansScFallbackFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_NORMAL)
        )
    ),
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_MEDIUM)
        )
    ),
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_SEMIBOLD)
        )
    ),
    Font(
        resId = R.font.noto_sans_sc_vf,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_BOLD)
        )
    )
)

/**
 * Google Sans Code VF for code blocks and inline code.
 */
@OptIn(ExperimentalTextApi::class)
val GoogleSansCodeFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.google_sans_code_vf,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_NORMAL)
        )
    ),
    Font(
        resId = R.font.google_sans_code_vf,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_MEDIUM)
        )
    ),
    Font(
        resId = R.font.google_sans_code_vf,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_SEMIBOLD)
        )
    ),
    Font(
        resId = R.font.google_sans_code_vf,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(STANDARD_WGHT_BOLD)
        )
    )
)

/**
 * IBM Plex Sans SC static 3-weight bundle (400 / 500 / 700, with 600 mapped to 700).
 */
val IbmPlexBodyFontFamily: FontFamily = FontFamily(
    Font(resId = R.font.ibm_plex_sans_sc_regular, weight = FontWeight.Normal, style = FontStyle.Normal),
    Font(resId = R.font.ibm_plex_sans_sc_medium, weight = FontWeight.Medium, style = FontStyle.Normal),
    Font(resId = R.font.ibm_plex_sans_sc_bold, weight = FontWeight.SemiBold, style = FontStyle.Normal),
    Font(resId = R.font.ibm_plex_sans_sc_bold, weight = FontWeight.Bold, style = FontStyle.Normal)
)

/**
 * IBM Plex Mono static 2-weight bundle (Regular + Medium).
 */
val IbmPlexCodeFontFamily: FontFamily = FontFamily(
    Font(resId = R.font.ibm_plex_mono_regular, weight = FontWeight.Normal, style = FontStyle.Normal),
    Font(resId = R.font.ibm_plex_mono_medium, weight = FontWeight.Medium, style = FontStyle.Normal),
    Font(resId = R.font.ibm_plex_mono_medium, weight = FontWeight.SemiBold, style = FontStyle.Normal),
    Font(resId = R.font.ibm_plex_mono_medium, weight = FontWeight.Bold, style = FontStyle.Normal)
)

internal fun resolveGoogleSansBodyFontFamily(sdkInt: Int = Build.VERSION.SDK_INT): FontFamily {
    return if (sdkInt >= Build.VERSION_CODES.Q) {
        GoogleSansMergedApi29FontFamily
    } else {
        NotoSansScFallbackFontFamily
    }
}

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

/**
 * Backward-compatible alias for bundled MiSans VF.
 */
val AppFontFamily: FontFamily = MiSansFontFamily

/**
 * Backward-compatible default monospace code font family.
 */
val CodeFontFamily: FontFamily = FontFamily.Monospace

fun resolveAppTypography(
    preset: AppFontPreset = AppFontPreset.GOOGLE_SANS,
    bodyFontSizeSp: Float = 16.0f,
    sdkInt: Int = Build.VERSION.SDK_INT
): ResolvedAppTypography {
    val bodyFamily = when (preset) {
        AppFontPreset.GOOGLE_SANS -> resolveGoogleSansBodyFontFamily(sdkInt)
        AppFontPreset.IBM_PLEX -> IbmPlexBodyFontFamily
        AppFontPreset.MISANS -> MiSansFontFamily
        AppFontPreset.SYSTEM -> FontFamily.Default
    }
    val codeFamily = when (preset) {
        AppFontPreset.GOOGLE_SANS -> GoogleSansCodeFontFamily
        AppFontPreset.IBM_PLEX -> IbmPlexCodeFontFamily
        AppFontPreset.MISANS -> GoogleSansCodeFontFamily
        AppFontPreset.SYSTEM -> FontFamily.Monospace
    }
    val typography = buildGeminiTypography(
        bodyFontFamily = bodyFamily,
        bodyFontSizeSp = bodyFontSizeSp
    )
    val codeStyle = TextStyle(
        fontFamily = codeFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp
    )
    return ResolvedAppTypography(
        preset = preset,
        bodyFontFamily = bodyFamily,
        codeFontFamily = codeFamily,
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

private fun buildGeminiTypography(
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
