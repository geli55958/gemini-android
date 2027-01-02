package com.geminidesktop.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.R
import com.geminidesktop.android.domain.model.AppFontPreset
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.ThemeTone
import com.geminidesktop.android.domain.model.normalizeModelDisplayName
import com.geminidesktop.android.ui.chat.DarkComposerPlaceholderColor
import com.geminidesktop.android.ui.chat.DarkThinkingBadgeTextColor
import com.geminidesktop.android.ui.chat.LightComposerPlaceholderColor
import com.geminidesktop.android.ui.chat.LightThinkingBadgeTextColor
import com.geminidesktop.android.ui.chat.homeGreetingTextStyle
import com.geminidesktop.android.ui.chat.resolveHomeGreetingText
import com.geminidesktop.android.ui.chat.topBarModelNameTextStyle
import com.geminidesktop.android.ui.chat.topBarThinkingBadgeTextStyle
import com.geminidesktop.android.ui.theme.AppFontFamily
import com.geminidesktop.android.ui.theme.CodeFontFamily
import com.geminidesktop.android.ui.theme.GeminiCodeTextStyle
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import com.geminidesktop.android.ui.theme.GoogleSansCodeFontFamily
import com.geminidesktop.android.ui.theme.IbmPlexBodyFontFamily
import com.geminidesktop.android.ui.theme.IbmPlexCodeFontFamily
import com.geminidesktop.android.ui.theme.MISANS_WGHT_BOLD
import com.geminidesktop.android.ui.theme.MISANS_WGHT_LIGHT
import com.geminidesktop.android.ui.theme.MISANS_WGHT_MEDIUM
import com.geminidesktop.android.ui.theme.MISANS_WGHT_NORMAL
import com.geminidesktop.android.ui.theme.MISANS_WGHT_SEMIBOLD
import com.geminidesktop.android.ui.theme.MergedVariableAndroidFont
import com.geminidesktop.android.ui.theme.MiSansFontFamily
import com.geminidesktop.android.ui.theme.STANDARD_WGHT_BOLD
import com.geminidesktop.android.ui.theme.STANDARD_WGHT_MEDIUM
import com.geminidesktop.android.ui.theme.STANDARD_WGHT_NORMAL
import com.geminidesktop.android.ui.theme.STANDARD_WGHT_SEMIBOLD
import com.geminidesktop.android.ui.theme.geminiColorsFor
import com.geminidesktop.android.ui.theme.geminiTypography
import com.geminidesktop.android.ui.theme.resolveAppTypography
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ColorTokensContrastTest {

    private fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun allPalettes(): List<Pair<String, GeminiColorTokens>> = buildList {
        for (tone in ThemeTone.entries) {
            add("${tone.name}_LIGHT" to geminiColorsFor(tone, isDark = false))
            add("${tone.name}_DARK" to geminiColorsFor(tone, isDark = true))
        }
    }

    @Test
    fun allSixPalettesMeetWcagAaForPrimaryAndSecondaryText() {
        val minAa = 4.5
        for ((label, tokens) in allPalettes()) {
            val surfaces = listOf(
                "bgCanvas" to tokens.bgCanvas,
                "bgBackdrop" to tokens.bgBackdrop,
                "bgDrawer" to tokens.bgDrawer,
                "bgSurfaceElevated" to tokens.bgSurfaceElevated,
                "bgUserBubble" to tokens.bgUserBubble
            )
            for ((surfaceName, bg) in surfaces) {
                val primaryRatio = contrastRatio(tokens.textPrimary, bg)
                assertTrue(
                    "$label textPrimary on $surfaceName contrast=$primaryRatio (< $minAa)",
                    primaryRatio >= minAa
                )
                val secondaryRatio = contrastRatio(tokens.textSecondary, bg)
                assertTrue(
                    "$label textSecondary on $surfaceName contrast=$secondaryRatio (< $minAa)",
                    secondaryRatio >= minAa
                )
            }
        }
    }

    @Test
    fun warmPaletteMatchesCalibratedClaudeAndroidSpec() {
        val light = geminiColorsFor(ThemeTone.WARM, isDark = false)
        assertEquals(Color(0xFFFFFFFF), light.bgCanvas)
        assertEquals(Color(0xFFFFFFFF), light.bgChatCard)
        assertEquals(Color(0xFFF3F3F1), light.bgDrawer)
        assertEquals(Color(0xFFF3F3F1), light.bgBackdrop)
        assertEquals(Color(0xFFFFFFFF), light.bgSurfaceElevated)
        assertEquals(Color(0xFFF4F4F2), light.bgUserBubble)
        assertEquals(Color(0xFFEBEBE8), light.bgHover)
        assertEquals(Color(0xFFE4E4E0), light.bgSurfaceActive)
        assertEquals(Color(0xFFF7F7F5), light.bgCode)
        assertEquals(Color(0xFFF7F7F5), light.bgCodeHeader)
        assertEquals(Color(0xFF1A1A19), light.textPrimary)
        assertEquals(Color(0xFF666663), light.textSecondary)
        assertEquals(Color(0xFF8E8E8A), light.textTertiary)
        assertEquals(Color(0x0D1A1A19), light.borderSubtle)
        assertEquals(Color(0x181A1A19), light.borderDefault)
        assertEquals(Color(0xFF1A1A19), light.accentPrimary)
        assertEquals(Color(0xFFFFFFFF), light.accentFg)

        // Thinking badge contrast on Warm Light (#666663 on #EBEBE8) >= 4.5 AA
        assertTrue(
            "WARM_LIGHT thinking badge contrast must meet WCAG AA",
            contrastRatio(light.textSecondary, light.bgHover) >= 4.5
        )

        val dark = geminiColorsFor(ThemeTone.WARM, isDark = true)
        assertEquals(Color(0xFF1E1E1D), dark.bgCanvas)
        assertEquals(Color(0xFF1E1E1D), dark.bgChatCard)
        assertEquals(Color(0xFF151514), dark.bgDrawer)
        assertEquals(Color(0xFF151514), dark.bgBackdrop)
        assertEquals(Color(0xFF2A2A28), dark.bgSurfaceElevated)
        assertEquals(Color(0xFF2C2C2A), dark.bgUserBubble)
        assertEquals(Color(0xFF343432), dark.bgHover)
        assertEquals(Color(0xFF161615), dark.bgCode)
        assertEquals(Color(0xFF161615), dark.bgCodeHeader)
        assertEquals(Color(0xFFF0F0ED), dark.textPrimary)
        assertEquals(Color(0xFFA3A39E), dark.textSecondary)
        assertEquals(Color(0xFF73736E), dark.textTertiary)
        assertEquals(Color(0x12F0F0ED), dark.borderSubtle)
        assertEquals(Color(0x21F0F0ED), dark.borderDefault)

        // Thinking badge contrast on Warm Dark (#A3A39E on #2C2C2A) >= 4.5 AA
        assertTrue(
            "WARM_DARK thinking badge contrast must meet WCAG AA",
            contrastRatio(dark.textSecondary, dark.bgUserBubble) >= 4.5
        )
    }

    @Test
    fun codeHeaderBackgroundMatchesCodeBodyAcrossAllPalettes() {
        for ((label, tokens) in allPalettes()) {
            assertEquals(
                "$label bgCodeHeader must match bgCode",
                tokens.bgCode,
                tokens.bgCodeHeader
            )
        }
    }

    @Test
    fun darkModePalettesAvoidPureBlackCanvasAndPureWhiteText() {
        for (tone in ThemeTone.entries) {
            val dark = geminiColorsFor(tone, isDark = true)
            assertNotEquals("${tone.name}_DARK bgCanvas must not be pure black", Color(0xFF000000), dark.bgCanvas)
            assertNotEquals("${tone.name}_DARK textPrimary must not be pure white", Color(0xFFFFFFFF), dark.textPrimary)
        }
    }

    @Test
    fun modelDisplayNameNormalizesDeepSeekSpelling() {
        assertEquals("DeepSeek", normalizeModelDisplayName("Deepseek"))
        assertEquals("DeepSeek", normalizeModelDisplayName("deepseek"))
        assertEquals("DeepSeek R1", normalizeModelDisplayName("Deepseek R1"))
        assertEquals("DeepSeek-V3", normalizeModelDisplayName("deepseek-V3"))
        assertEquals("Gemini 2.5 Pro", normalizeModelDisplayName("Gemini 2.5 Pro"))

        val model = ModelConfig(
            id = "deepseek-reasoner",
            displayName = "Deepseek",
            providerId = "p1"
        )
        assertEquals("DeepSeek", model.effectiveDisplayName)
    }

    @Test
    fun appSettingsDefaultsToWarmToneAndGoogleSansAndSupportsLegacyJson() {
        val defaults = AppSettings()
        assertEquals(ThemeTone.WARM, defaults.themeTone)
        assertEquals(AppFontPreset.GOOGLE_SANS, defaults.fontPreset)

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        for (preset in AppFontPreset.entries) {
            val encoded = json.encodeToString(
                defaults.copy(theme = ThemeMode.DARK, themeTone = ThemeTone.COOL, fontPreset = preset)
            )
            val decoded = json.decodeFromString<AppSettings>(encoded)
            assertEquals(ThemeMode.DARK, decoded.theme)
            assertEquals(ThemeTone.COOL, decoded.themeTone)
            assertEquals(preset, decoded.fontPreset)
        }

        // Legacy settings payload without themeTone / fontPreset falls back cleanly
        val legacy = json.decodeFromString<AppSettings>("""{"theme":"dark"}""")
        assertEquals(ThemeMode.DARK, legacy.theme)
        assertEquals(ThemeTone.WARM, legacy.themeTone)
        assertEquals(AppFontPreset.GOOGLE_SANS, legacy.fontPreset)
    }

    @OptIn(ExperimentalTextApi::class)
    @Test
    fun resolveAppTypographyBindsAllPresetsAndFifteenMaterialSlots() {
        // 1. MiSans VF calibrated axes preserved
        assertTrue("MiSansFontFamily must be a bundled FontListFontFamily", MiSansFontFamily is FontListFontFamily)
        assertEquals(MiSansFontFamily, AppFontFamily)
        val misansFonts = (MiSansFontFamily as FontListFontFamily).fonts.filterIsInstance<ResourceFont>()
        assertEquals(5, misansFonts.size)
        val expectedMiSansWeights = mapOf(
            FontWeight.Light to MISANS_WGHT_LIGHT.toFloat(),
            FontWeight.Normal to MISANS_WGHT_NORMAL.toFloat(),
            FontWeight.Medium to MISANS_WGHT_MEDIUM.toFloat(),
            FontWeight.SemiBold to MISANS_WGHT_SEMIBOLD.toFloat(),
            FontWeight.Bold to MISANS_WGHT_BOLD.toFloat()
        )
        for (font in misansFonts) {
            assertEquals(R.font.misans_vf, font.resId)
            val expectedAxis = expectedMiSansWeights[font.weight]
            assertTrue("Unexpected MiSans weight ${font.weight}", expectedAxis != null)
            val wghtSetting = font.variationSettings.settings.firstOrNull { it.axisName == "wght" }
            assertTrue("Missing wght axis for ${font.weight}", wghtSetting != null)
            assertEquals(expectedAxis!!, wghtSetting!!.toVariationValue(null), 0.01f)
        }

        // 2. GOOGLE_SANS API 29+ glyph-merged AndroidFont (Google Sans Flex + Noto Sans SC)
        val googleApi29 = resolveAppTypography(
            preset = AppFontPreset.GOOGLE_SANS,
            bodyFontSizeSp = 16.0f,
            sdkInt = 29
        )
        assertTrue(googleApi29.bodyFontFamily is FontListFontFamily)
        val mergedFonts = (googleApi29.bodyFontFamily as FontListFontFamily).fonts
            .filterIsInstance<MergedVariableAndroidFont>()
        assertEquals(4, mergedFonts.size)
        val expectedStandardWeights = mapOf(
            FontWeight.Normal to STANDARD_WGHT_NORMAL,
            FontWeight.Medium to STANDARD_WGHT_MEDIUM,
            FontWeight.SemiBold to STANDARD_WGHT_SEMIBOLD,
            FontWeight.Bold to STANDARD_WGHT_BOLD
        )
        for (font in mergedFonts) {
            assertEquals(R.font.google_sans_flex_vf, font.primaryResId)
            assertEquals(R.font.noto_sans_sc_vf, font.fallbackResId)
            assertEquals(expectedStandardWeights[font.weight], font.wghtAxisValue)
        }
        assertEquals(GoogleSansCodeFontFamily, googleApi29.codeFontFamily)
        assertEquals(GoogleSansCodeFontFamily, googleApi29.codeTextStyle.fontFamily)

        // 3. GOOGLE_SANS API < 29 degrades directly to Noto Sans SC VF
        val googleApi28 = resolveAppTypography(
            preset = AppFontPreset.GOOGLE_SANS,
            bodyFontSizeSp = 16.0f,
            sdkInt = 28
        )
        val fallbackFonts = (googleApi28.bodyFontFamily as FontListFontFamily).fonts
            .filterIsInstance<ResourceFont>()
        assertEquals(4, fallbackFonts.size)
        assertTrue(fallbackFonts.all { it.resId == R.font.noto_sans_sc_vf })

        // 4. IBM_PLEX 3 static weights (400 / 500 / 600->700 / 700) + IBM Plex Mono
        val ibm = resolveAppTypography(preset = AppFontPreset.IBM_PLEX, bodyFontSizeSp = 16.0f)
        assertEquals(IbmPlexBodyFontFamily, ibm.bodyFontFamily)
        assertEquals(IbmPlexCodeFontFamily, ibm.codeFontFamily)
        val ibmBodyFonts = (ibm.bodyFontFamily as FontListFontFamily).fonts.filterIsInstance<ResourceFont>()
        assertEquals(4, ibmBodyFonts.size)
        assertEquals(R.font.ibm_plex_sans_sc_regular, ibmBodyFonts.first { it.weight == FontWeight.Normal }.resId)
        assertEquals(R.font.ibm_plex_sans_sc_medium, ibmBodyFonts.first { it.weight == FontWeight.Medium }.resId)
        assertEquals(R.font.ibm_plex_sans_sc_bold, ibmBodyFonts.first { it.weight == FontWeight.SemiBold }.resId)
        assertEquals(R.font.ibm_plex_sans_sc_bold, ibmBodyFonts.first { it.weight == FontWeight.Bold }.resId)
        val ibmCodeFonts = (ibm.codeFontFamily as FontListFontFamily).fonts.filterIsInstance<ResourceFont>()
        assertEquals(R.font.ibm_plex_mono_regular, ibmCodeFonts.first { it.weight == FontWeight.Normal }.resId)
        assertEquals(R.font.ibm_plex_mono_medium, ibmCodeFonts.first { it.weight == FontWeight.Medium }.resId)

        // 5. MISANS preset
        val misans = resolveAppTypography(preset = AppFontPreset.MISANS, bodyFontSizeSp = 16.0f)
        assertEquals(MiSansFontFamily, misans.bodyFontFamily)
        assertEquals(GoogleSansCodeFontFamily, misans.codeFontFamily)

        // 6. SYSTEM preset
        val system = resolveAppTypography(preset = AppFontPreset.SYSTEM, bodyFontSizeSp = 16.0f)
        assertEquals(FontFamily.Default, system.bodyFontFamily)
        assertEquals(FontFamily.Monospace, system.codeFontFamily)

        // Legacy constants intact
        assertEquals(FontFamily.Monospace, CodeFontFamily)
        assertEquals(CodeFontFamily, GeminiCodeTextStyle.fontFamily)

        // 7. Every preset binds all 15 Material3 typography slots to its own bodyFontFamily
        for (preset in AppFontPreset.entries) {
            val resolved = resolveAppTypography(preset = preset, bodyFontSizeSp = 16.0f, sdkInt = 29)
            val typography = resolved.typography
            val allFifteenStyles = listOf(
                "displayLarge" to typography.displayLarge,
                "displayMedium" to typography.displayMedium,
                "displaySmall" to typography.displaySmall,
                "headlineLarge" to typography.headlineLarge,
                "headlineMedium" to typography.headlineMedium,
                "headlineSmall" to typography.headlineSmall,
                "titleLarge" to typography.titleLarge,
                "titleMedium" to typography.titleMedium,
                "titleSmall" to typography.titleSmall,
                "bodyLarge" to typography.bodyLarge,
                "bodyMedium" to typography.bodyMedium,
                "bodySmall" to typography.bodySmall,
                "labelLarge" to typography.labelLarge,
                "labelMedium" to typography.labelMedium,
                "labelSmall" to typography.labelSmall
            )
            for ((name, style) in allFifteenStyles) {
                assertEquals("${preset.name}.$name must use resolved bodyFontFamily", resolved.bodyFontFamily, style.fontFamily)
            }
            assertEquals(resolved.codeFontFamily, resolved.codeTextStyle.fontFamily)
            assertEquals(26.sp, typography.displaySmall.fontSize)
            assertEquals(FontWeight.Medium, typography.displaySmall.fontWeight)
            assertEquals((-0.2).sp, typography.displaySmall.letterSpacing)
            assertEquals(16.sp, typography.bodyLarge.fontSize)
            assertEquals(16.0f * 1.65f, typography.bodyLarge.lineHeight.value, 0.01f)
            assertEquals(13.5.sp, typography.bodySmall.fontSize)
            assertEquals(19.sp, typography.bodySmall.lineHeight)
        }
        assertEquals(16.0f, AppSettings().effectiveBodyFontSizeSp(), 0.001f)
    }

    @Test
    fun refinedThinkingBadgeAndComposerPlaceholderMeetContrastTargets() {
        for (tone in ThemeTone.entries) {
            val light = geminiColorsFor(tone, isDark = false)
            assertTrue(
                "${tone.name}_LIGHT thinking badge contrast must meet WCAG AA",
                contrastRatio(LightThinkingBadgeTextColor, light.bgHover) >= 4.5
            )
            assertTrue(
                "${tone.name}_LIGHT composer placeholder contrast must meet WCAG AA",
                contrastRatio(LightComposerPlaceholderColor, light.bgSurfaceElevated) >= 4.5
            )

            val dark = geminiColorsFor(tone, isDark = true)
            assertTrue(
                "${tone.name}_DARK thinking badge contrast must meet WCAG AA",
                contrastRatio(DarkThinkingBadgeTextColor, dark.bgUserBubble) >= 4.5
            )
            assertTrue(
                "${tone.name}_DARK composer placeholder contrast must be legible (>= 3.5)",
                contrastRatio(DarkComposerPlaceholderColor, dark.bgSurfaceElevated) >= 3.5
            )
        }
    }

    @Test
    fun homeHeroAndTopBarUseLightweightTypographyWithoutAlteringChatTypography() {
        val resolved = resolveAppTypography(
            preset = AppFontPreset.GOOGLE_SANS,
            bodyFontSizeSp = 16.0f,
            sdkInt = 29
        )

        val greetingStyle = homeGreetingTextStyle(
            baseStyle = resolved.typography.displaySmall,
            bodyFontFamily = resolved.bodyFontFamily
        )
        assertEquals(resolved.bodyFontFamily, greetingStyle.fontFamily)
        assertEquals(FontWeight.Normal, greetingStyle.fontWeight)
        assertEquals(24.sp, greetingStyle.fontSize)
        assertEquals(0.3.sp, greetingStyle.letterSpacing)
        assertEquals(32.sp, greetingStyle.lineHeight)

        val defaultGreeting = resolveHomeGreetingText("")
        val fallbackGreeting = resolveHomeGreetingText("Gemini 用户")
        val namedGreeting = resolveHomeGreetingText("小明")
        assertEquals("需要我为你做些什么？", defaultGreeting)
        assertEquals("需要我为你做些什么？", fallbackGreeting)
        assertEquals("小明，今天有什么安排？", namedGreeting)
        for (greeting in listOf(defaultGreeting, fallbackGreeting, namedGreeting)) {
            assertTrue("Greeting must end with full-width Chinese question mark", greeting.endsWith("？"))
            assertTrue("Greeting must not contain half-width ASCII question mark", !greeting.contains('?'))
        }

        val modelStyle = topBarModelNameTextStyle(
            baseStyle = resolved.typography.titleMedium,
            bodyFontFamily = resolved.bodyFontFamily
        )
        assertEquals(resolved.bodyFontFamily, modelStyle.fontFamily)
        assertEquals(FontWeight.Normal, modelStyle.fontWeight)
        assertEquals(18.5.sp, modelStyle.fontSize)
        assertEquals(0.sp, modelStyle.letterSpacing)
        assertEquals(23.sp, modelStyle.lineHeight)

        val badgeStyle = topBarThinkingBadgeTextStyle(
            baseStyle = resolved.typography.labelSmall,
            bodyFontFamily = resolved.bodyFontFamily
        )
        assertEquals(resolved.bodyFontFamily, badgeStyle.fontFamily)
        assertEquals(FontWeight.Normal, badgeStyle.fontWeight)
        assertEquals(12.5.sp, badgeStyle.fontSize)
        assertEquals(16.sp, badgeStyle.lineHeight)

        // Ensure shared Material3 chat typography slots remain bold/medium for Markdown & headings
        assertEquals(FontWeight.SemiBold, resolved.typography.headlineSmall.fontWeight)
        assertEquals(FontWeight.SemiBold, resolved.typography.titleLarge.fontWeight)
        assertEquals(FontWeight.SemiBold, resolved.typography.titleMedium.fontWeight)
    }
}
