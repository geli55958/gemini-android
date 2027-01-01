package com.geminidesktop.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.R
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.ThemeTone
import com.geminidesktop.android.domain.model.normalizeModelDisplayName
import com.geminidesktop.android.ui.chat.DarkComposerPlaceholderColor
import com.geminidesktop.android.ui.chat.DarkThinkingBadgeTextColor
import com.geminidesktop.android.ui.chat.LightComposerPlaceholderColor
import com.geminidesktop.android.ui.chat.LightThinkingBadgeTextColor
import com.geminidesktop.android.ui.theme.AppFontFamily
import com.geminidesktop.android.ui.theme.CodeFontFamily
import com.geminidesktop.android.ui.theme.GeminiCodeTextStyle
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import com.geminidesktop.android.ui.theme.MISANS_WGHT_BOLD
import com.geminidesktop.android.ui.theme.MISANS_WGHT_LIGHT
import com.geminidesktop.android.ui.theme.MISANS_WGHT_MEDIUM
import com.geminidesktop.android.ui.theme.MISANS_WGHT_NORMAL
import com.geminidesktop.android.ui.theme.MISANS_WGHT_SEMIBOLD
import com.geminidesktop.android.ui.theme.geminiColorsFor
import com.geminidesktop.android.ui.theme.geminiTypography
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
        assertEquals(Color(0xFFEFEFEC), light.bgCodeHeader)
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
        assertEquals(Color(0xFF222220), dark.bgCodeHeader)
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
    fun appSettingsDefaultsToWarmToneAndSupportsLegacyJson() {
        val defaults = AppSettings()
        assertEquals(ThemeTone.WARM, defaults.themeTone)

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val encoded = json.encodeToString(defaults.copy(theme = ThemeMode.DARK, themeTone = ThemeTone.COOL))
        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(ThemeMode.DARK, decoded.theme)
        assertEquals(ThemeTone.COOL, decoded.themeTone)

        // Legacy settings payload without themeTone field falls back to WARM
        val legacy = json.decodeFromString<AppSettings>("""{"theme":"dark"}""")
        assertEquals(ThemeMode.DARK, legacy.theme)
        assertEquals(ThemeTone.WARM, legacy.themeTone)
    }

    @OptIn(ExperimentalTextApi::class)
    @Test
    fun unifiedTypographyBindsAllFifteenSlotsToAppFontFamilyAndCodeToMonospace() {
        assertTrue("AppFontFamily must be a bundled FontListFontFamily", AppFontFamily is FontListFontFamily)
        val bundledFonts = (AppFontFamily as FontListFontFamily).fonts.filterIsInstance<ResourceFont>()
        assertEquals(5, bundledFonts.size)
        val expectedWeights = mapOf(
            FontWeight.Light to MISANS_WGHT_LIGHT.toFloat(),
            FontWeight.Normal to MISANS_WGHT_NORMAL.toFloat(),
            FontWeight.Medium to MISANS_WGHT_MEDIUM.toFloat(),
            FontWeight.SemiBold to MISANS_WGHT_SEMIBOLD.toFloat(),
            FontWeight.Bold to MISANS_WGHT_BOLD.toFloat()
        )
        for (font in bundledFonts) {
            assertEquals(R.font.misans_vf, font.resId)
            val expectedAxis = expectedWeights[font.weight]
            assertTrue("Unexpected font weight ${font.weight}", expectedAxis != null)
            val wghtSetting = font.variationSettings.settings.firstOrNull { it.axisName == "wght" }
            assertTrue("Missing wght axis for ${font.weight}", wghtSetting != null)
            assertEquals(expectedAxis!!, wghtSetting!!.toVariationValue(null), 0.01f)
        }
        assertEquals(FontFamily.Monospace, CodeFontFamily)
        assertEquals(CodeFontFamily, GeminiCodeTextStyle.fontFamily)

        val typography = geminiTypography(bodyFontSizeSp = 16.0f)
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
            assertEquals("$name must use AppFontFamily", AppFontFamily, style.fontFamily)
        }

        assertEquals(26.sp, typography.displaySmall.fontSize)
        assertEquals(FontWeight.Medium, typography.displaySmall.fontWeight)
        assertEquals((-0.2).sp, typography.displaySmall.letterSpacing)
        assertEquals(16.sp, typography.bodyLarge.fontSize)
        assertEquals(16.0f * 1.65f, typography.bodyLarge.lineHeight.value, 0.01f)
        assertEquals(13.5.sp, typography.bodySmall.fontSize)
        assertEquals(19.sp, typography.bodySmall.lineHeight)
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
}
