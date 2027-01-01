package com.geminidesktop.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.geminidesktop.android.domain.model.ThemeTone

@Immutable
data class FileBadgeColorPair(
    val bg: Color,
    val fg: Color
)

/**
 * Industry-recognized file type badge colors.
 * Adjusts luminance/saturation for Light vs Dark mode only; preserves hue across tones.
 */
@Immutable
data class GeminiFileBadgeColors(
    val image: FileBadgeColorPair,
    val pdf: FileBadgeColorPair,
    val docx: FileBadgeColorPair,
    val spreadsheet: FileBadgeColorPair,
    val presentation: FileBadgeColorPair,
    val audio: FileBadgeColorPair,
    val video: FileBadgeColorPair,
    val code: FileBadgeColorPair,
    val text: FileBadgeColorPair,
    val archive: FileBadgeColorPair,
    val unknown: FileBadgeColorPair
)

val LightFileBadgeColors = GeminiFileBadgeColors(
    image = FileBadgeColorPair(bg = Color(0xFFEEF1F6), fg = Color(0xFF1A73E8)),
    pdf = FileBadgeColorPair(bg = Color(0xFFFCE8E6), fg = Color(0xFFD93025)),
    docx = FileBadgeColorPair(bg = Color(0xFFE8F0FE), fg = Color(0xFF1A73E8)),
    spreadsheet = FileBadgeColorPair(bg = Color(0xFFE6F4EA), fg = Color(0xFF188038)),
    presentation = FileBadgeColorPair(bg = Color(0xFFFEF7E0), fg = Color(0xFFE37400)),
    audio = FileBadgeColorPair(bg = Color(0xFFF3E8FD), fg = Color(0xFF9334E6)),
    video = FileBadgeColorPair(bg = Color(0xFFE4F7FB), fg = Color(0xFF007B83)),
    code = FileBadgeColorPair(bg = Color(0xFFE4F4F6), fg = Color(0xFF006D77)),
    text = FileBadgeColorPair(bg = Color(0xFFEDE7F6), fg = Color(0xFF5E35B1)),
    archive = FileBadgeColorPair(bg = Color(0xFFFEF3E2), fg = Color(0xFFB06000)),
    unknown = FileBadgeColorPair(bg = Color(0xFFF1F2F4), fg = Color(0xFF5F6368))
)

val DarkFileBadgeColors = GeminiFileBadgeColors(
    image = FileBadgeColorPair(bg = Color(0xFF242B36), fg = Color(0xFF8AB4F8)),
    pdf = FileBadgeColorPair(bg = Color(0xFF382423), fg = Color(0xFFE8928A)),
    docx = FileBadgeColorPair(bg = Color(0xFF1F2B3D), fg = Color(0xFF8AB4F8)),
    spreadsheet = FileBadgeColorPair(bg = Color(0xFF1E3024), fg = Color(0xFF82C496)),
    presentation = FileBadgeColorPair(bg = Color(0xFF382F1C), fg = Color(0xFFECC96B)),
    audio = FileBadgeColorPair(bg = Color(0xFF2F213B), fg = Color(0xFFCDA5F2)),
    video = FileBadgeColorPair(bg = Color(0xFF1C3035), fg = Color(0xFF7BCAD9)),
    code = FileBadgeColorPair(bg = Color(0xFF1D3033), fg = Color(0xFF7EC8CE)),
    text = FileBadgeColorPair(bg = Color(0xFF2B2338), fg = Color(0xFFC09BE8)),
    archive = FileBadgeColorPair(bg = Color(0xFF362B19), fg = Color(0xFFECC96B)),
    unknown = FileBadgeColorPair(bg = Color(0xFF282A2C), fg = Color(0xFFBDC1C6))
)

@Immutable
data class GeminiCodeColors(
    val keyword: Color,
    val string: Color,
    val function: Color,
    val number: Color,
    val type: Color,
    val comment: Color,
    val plain: Color
)

private val LightCodeColors = GeminiCodeColors(
    keyword = Color(0xFFCF222E),
    string = Color(0xFF0A3069),
    function = Color(0xFF8250DF),
    number = Color(0xFF0550AE),
    type = Color(0xFF953800),
    comment = Color(0xFF6E7781),
    plain = Color(0xFF1F2328)
)

private val DarkCodeColors = GeminiCodeColors(
    keyword = Color(0xFFFF7B72),
    string = Color(0xFFA5D6FF),
    function = Color(0xFFD2A8FF),
    number = Color(0xFF79C0FF),
    type = Color(0xFFFFA657),
    comment = Color(0xFF8B949E),
    plain = Color(0xFFE6EDF3)
)

/**
 * Semantic Color Token System supporting 2 themes (Light / Dark) x 3 tones (Warm / Neutral / Cool).
 *
 * 4-layer Surface Hierarchy:
 * - Light: bgDrawer (deepest) -> bgCanvas -> bgUserBubble -> bgSurfaceElevated (pure white float)
 * - Dark:  bgDrawer (deepest) -> bgCanvas -> bgSurfaceElevated (elevated lighter) -> bgUserBubble
 */
@Immutable
data class GeminiColorTokens(
    val isDark: Boolean,
    val tone: ThemeTone,
    // 4-layer surface hierarchy
    val bgCanvas: Color,
    val bgBackdrop: Color,
    val bgChatCard: Color,
    val bgFloatingPill: Color,
    val bgDrawer: Color,
    val bgSurface: Color,
    val bgSurfaceElevated: Color,
    val bgSurfaceTonal: Color,
    val bgHover: Color,
    val bgSurfacePressed: Color,
    val bgSurfaceActive: Color,
    val bgUserBubble: Color,
    // Content & code surfaces
    val bgThinking: Color,
    val bgMathBlock: Color,
    val bgCode: Color,
    val bgCodeHeader: Color,
    val bgInlineCode: Color,
    // Typography
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    // Brand accent & interactive states
    val accentPrimary: Color,
    val accentHover: Color,
    val accentFg: Color,
    val accentFab: Color,
    // Borders
    val borderSubtle: Color,
    val borderDefault: Color,
    val borderFocus: Color,
    // Composer shadows (temperature-matched in Light, subdued in Dark)
    val composerShadowAmbient: Color,
    val composerShadowSpot: Color,
    // Overlays & utility surfaces
    val scrim: Color,
    val drawerScrim: Color,
    val mediaOverlayBg: Color,
    val mediaOverlayFg: Color,
    val documentPaperBg: Color,
    // Disabled controls
    val disabledBg: Color,
    val disabledBorder: Color,
    val disabledTitle: Color,
    val disabledSubtitle: Color,
    // Semantic status
    val statusSuccess: Color,
    val statusWarning: Color,
    val statusDanger: Color,
    val onStatusDanger: Color,
    // Grouped sub-tokens
    val code: GeminiCodeColors,
    val fileBadges: GeminiFileBadgeColors
)

// =============================================================================
// 1. Default Preset: WARM (Claude Android pure white + ultra-subtle warm gray)
// =============================================================================

val WarmLightGeminiColors = GeminiColorTokens(
    isDark = false,
    tone = ThemeTone.WARM,
    bgCanvas = Color(0xFFFFFFFF),
    bgBackdrop = Color(0xFFF3F3F1),
    bgChatCard = Color(0xFFFFFFFF),
    bgFloatingPill = Color(0xFFFFFFFF),
    bgDrawer = Color(0xFFF3F3F1),
    bgSurface = Color(0xFFFFFFFF),
    bgSurfaceElevated = Color(0xFFFFFFFF),
    bgSurfaceTonal = Color(0xFFF4F4F2),
    bgHover = Color(0xFFEBEBE8),
    bgSurfacePressed = Color(0xFFEBEBE8),
    bgSurfaceActive = Color(0xFFE4E4E0),
    bgUserBubble = Color(0xFFF4F4F2),
    bgThinking = Color(0xFFF7F7F5),
    bgMathBlock = Color(0xFFF7F7F5),
    bgCode = Color(0xFFF7F7F5),
    bgCodeHeader = Color(0xFFEFEFEC),
    bgInlineCode = Color(0xFFF4F4F2),
    textPrimary = Color(0xFF1A1A19),
    textSecondary = Color(0xFF666663),
    textTertiary = Color(0xFF8E8E8A),
    accentPrimary = Color(0xFF1A1A19),
    accentHover = Color(0xFF2E2E2C),
    accentFg = Color(0xFFFFFFFF),
    accentFab = Color(0xFF1A1A19),
    borderSubtle = Color(0x0D1A1A19),   // rgba(26, 26, 25, 0.05)
    borderDefault = Color(0x181A1A19),  // rgba(26, 26, 25, 0.09)
    borderFocus = Color(0x181A1A19),    // neutral subtle border (no colored outline)
    composerShadowAmbient = Color(0x0A000000),
    composerShadowSpot = Color(0x12000000),
    scrim = Color(0x521A1A19),
    drawerScrim = Color(0x141A1A19),
    mediaOverlayBg = Color(0x591A1A19),
    mediaOverlayFg = Color(0xFFFFFFFF),
    documentPaperBg = Color(0xFFFFFFFF),
    disabledBg = Color(0xFFF3F3F1),
    disabledBorder = Color(0x0D1A1A19),
    disabledTitle = Color(0xFFB5B5B0),
    disabledSubtitle = Color(0xFFC4C4BF),
    statusSuccess = Color(0xFF188038),
    statusWarning = Color(0xFFB06000),
    statusDanger = Color(0xFFC5221F),
    onStatusDanger = Color(0xFFFFFFFF),
    code = LightCodeColors,
    fileBadges = LightFileBadgeColors
)

val WarmDarkGeminiColors = GeminiColorTokens(
    isDark = true,
    tone = ThemeTone.WARM,
    bgCanvas = Color(0xFF1E1E1D),
    bgBackdrop = Color(0xFF151514),
    bgChatCard = Color(0xFF1E1E1D),
    bgFloatingPill = Color(0xFF2A2A28),
    bgDrawer = Color(0xFF151514),
    bgSurface = Color(0xFF2A2A28),
    bgSurfaceElevated = Color(0xFF2A2A28),
    bgSurfaceTonal = Color(0xFF2C2C2A),
    bgHover = Color(0xFF343432),
    bgSurfacePressed = Color(0xFF343432),
    bgSurfaceActive = Color(0xFF3D3D3A),
    bgUserBubble = Color(0xFF2C2C2A),
    bgThinking = Color(0xFF1A1A19),
    bgMathBlock = Color(0xFF161615),
    bgCode = Color(0xFF161615),
    bgCodeHeader = Color(0xFF222220),
    bgInlineCode = Color(0xFF2C2C2A),
    textPrimary = Color(0xFFF0F0ED),
    textSecondary = Color(0xFFA3A39E),
    textTertiary = Color(0xFF73736E),
    accentPrimary = Color(0xFFF0F0ED),
    accentHover = Color(0xFFDFDFDB),
    accentFg = Color(0xFF1A1A19),
    accentFab = Color(0xFFF0F0ED),
    borderSubtle = Color(0x12F0F0ED),   // rgba(240, 240, 237, 0.07)
    borderDefault = Color(0x21F0F0ED),  // rgba(240, 240, 237, 0.13)
    borderFocus = Color(0x21F0F0ED),    // neutral subtle border
    composerShadowAmbient = Color(0x1A000000),
    composerShadowSpot = Color(0x24000000),
    scrim = Color(0x66000000),
    drawerScrim = Color(0x26000000),
    mediaOverlayBg = Color(0x59000000),
    mediaOverlayFg = Color(0xFFF0F0ED),
    documentPaperBg = Color(0xFFFFFFFF),
    disabledBg = Color(0xFF1B1B1A),
    disabledBorder = Color(0x12F0F0ED),
    disabledTitle = Color(0xFF63635E),
    disabledSubtitle = Color(0xFF52524D),
    statusSuccess = Color(0xFF81C995),
    statusWarning = Color(0xFFFDD663),
    statusDanger = Color(0xFFF28B82),
    onStatusDanger = Color(0xFF601410),
    code = DarkCodeColors,
    fileBadges = DarkFileBadgeColors
)

// =============================================================================
// 2. Neutral Preset: NEUTRAL (ChatGPT pure neutral minimalist)
// =============================================================================

val NeutralLightGeminiColors = GeminiColorTokens(
    isDark = false,
    tone = ThemeTone.NEUTRAL,
    bgCanvas = Color(0xFFFFFFFF),
    bgBackdrop = Color(0xFFF9F9F9),
    bgChatCard = Color(0xFFFFFFFF),
    bgFloatingPill = Color(0xFFFFFFFF),
    bgDrawer = Color(0xFFF9F9F9),
    bgSurface = Color(0xFFFFFFFF),
    bgSurfaceElevated = Color(0xFFFFFFFF),
    bgSurfaceTonal = Color(0xFFF4F4F4),
    bgHover = Color(0xFFECECEC),
    bgSurfacePressed = Color(0xFFECECEC),
    bgSurfaceActive = Color(0xFFE3E3E3),
    bgUserBubble = Color(0xFFF4F4F4),
    bgThinking = Color(0xFFF7F7F7),
    bgMathBlock = Color(0xFFF7F7F7),
    bgCode = Color(0xFFF7F7F7),
    bgCodeHeader = Color(0xFFECECEC),
    bgInlineCode = Color(0xFFF4F4F4),
    textPrimary = Color(0xFF0D0D0D),
    textSecondary = Color(0xFF5D5D5D),
    textTertiary = Color(0xFF8E8E8E),
    accentPrimary = Color(0xFF0D0D0D),
    accentHover = Color(0xFF2B2B2B),
    accentFg = Color(0xFFFFFFFF),
    accentFab = Color(0xFF0D0D0D),
    borderSubtle = Color(0x12000000),   // rgba(0, 0, 0, 0.07)
    borderDefault = Color(0x1F000000),  // rgba(0, 0, 0, 0.12)
    borderFocus = Color(0x660D0D0D),    // rgba(13, 13, 13, 0.40)
    composerShadowAmbient = Color(0x12000000),
    composerShadowSpot = Color(0x1C000000),
    scrim = Color(0x52000000),
    drawerScrim = Color(0x12000000),
    mediaOverlayBg = Color(0x59000000),
    mediaOverlayFg = Color(0xFFFFFFFF),
    documentPaperBg = Color(0xFFFFFFFF),
    disabledBg = Color(0xFFF4F4F4),
    disabledBorder = Color(0x12000000),
    disabledTitle = Color(0xFFB5B5B5),
    disabledSubtitle = Color(0xFFC4C4C4),
    statusSuccess = Color(0xFF188038),
    statusWarning = Color(0xFFB06000),
    statusDanger = Color(0xFFC5221F),
    onStatusDanger = Color(0xFFFFFFFF),
    code = LightCodeColors,
    fileBadges = LightFileBadgeColors
)

val NeutralDarkGeminiColors = GeminiColorTokens(
    isDark = true,
    tone = ThemeTone.NEUTRAL,
    bgCanvas = Color(0xFF212121),
    bgBackdrop = Color(0xFF171717),
    bgChatCard = Color(0xFF212121),
    bgFloatingPill = Color(0xFF2F2F2F),
    bgDrawer = Color(0xFF171717),
    bgSurface = Color(0xFF2F2F2F),
    bgSurfaceElevated = Color(0xFF2F2F2F),
    bgSurfaceTonal = Color(0xFF2A2A2A),
    bgHover = Color(0xFF2A2A2A),
    bgSurfacePressed = Color(0xFF2A2A2A),
    bgSurfaceActive = Color(0xFF3A3A3A),
    bgUserBubble = Color(0xFF2F2F2F),
    bgThinking = Color(0xFF1B1B1B),
    bgMathBlock = Color(0xFF141414),
    bgCode = Color(0xFF141414),
    bgCodeHeader = Color(0xFF1E1E1E),
    bgInlineCode = Color(0xFF2F2F2F),
    textPrimary = Color(0xFFECECEC),
    textSecondary = Color(0xFF9B9B9B),
    textTertiary = Color(0xFF737373),
    accentPrimary = Color(0xFFFFFFFF),
    accentHover = Color(0xFFE0E0E0),
    accentFg = Color(0xFF0D0D0D),
    accentFab = Color(0xFFFFFFFF),
    borderSubtle = Color(0x14FFFFFF),   // rgba(255, 255, 255, 0.08)
    borderDefault = Color(0x24FFFFFF),  // rgba(255, 255, 255, 0.14)
    borderFocus = Color(0x73FFFFFF),    // rgba(255, 255, 255, 0.45)
    composerShadowAmbient = Color(0x1A000000),
    composerShadowSpot = Color(0x24000000),
    scrim = Color(0x66000000),
    drawerScrim = Color(0x26000000),
    mediaOverlayBg = Color(0x59000000),
    mediaOverlayFg = Color(0xFFECECEC),
    documentPaperBg = Color(0xFFFFFFFF),
    disabledBg = Color(0xFF1C1C1C),
    disabledBorder = Color(0x14FFFFFF),
    disabledTitle = Color(0xFF5E5E5E),
    disabledSubtitle = Color(0xFF4D4D4D),
    statusSuccess = Color(0xFF81C995),
    statusWarning = Color(0xFFFDD663),
    statusDanger = Color(0xFFF28B82),
    onStatusDanger = Color(0xFF601410),
    code = DarkCodeColors,
    fileBadges = DarkFileBadgeColors
)

// =============================================================================
// 3. Cool Preset: COOL (Gemini cool tech)
// =============================================================================

val CoolLightGeminiColors = GeminiColorTokens(
    isDark = false,
    tone = ThemeTone.COOL,
    bgCanvas = Color(0xFFFFFFFF),
    bgBackdrop = Color(0xFFF0F4F9),
    bgChatCard = Color(0xFFFFFFFF),
    bgFloatingPill = Color(0xFFFFFFFF),
    bgDrawer = Color(0xFFF0F4F9),
    bgSurface = Color(0xFFFFFFFF),
    bgSurfaceElevated = Color(0xFFFFFFFF),
    bgSurfaceTonal = Color(0xFFF0F4F9),
    bgHover = Color(0xFFE1E7F0),
    bgSurfacePressed = Color(0xFFE1E7F0),
    bgSurfaceActive = Color(0xFFD3E3FD),
    bgUserBubble = Color(0xFFE9EEF6),
    bgThinking = Color(0xFFF3F6FA),
    bgMathBlock = Color(0xFFF3F6FA),
    bgCode = Color(0xFFF3F6FA),
    bgCodeHeader = Color(0xFFE6ECF5),
    bgInlineCode = Color(0xFFE9EEF6),
    textPrimary = Color(0xFF1F1F1F),
    textSecondary = Color(0xFF444746),
    textTertiary = Color(0xFF747775),
    accentPrimary = Color(0xFF0B57D0),
    accentHover = Color(0xFF0842A0),
    accentFg = Color(0xFFFFFFFF),
    accentFab = Color(0xFF0B57D0),
    borderSubtle = Color(0x141F1F1F),   // rgba(31, 31, 31, 0.08)
    borderDefault = Color(0x241F1F1F),  // rgba(31, 31, 31, 0.14)
    borderFocus = Color(0x730B57D0),    // rgba(11, 87, 208, 0.45)
    composerShadowAmbient = Color(0x141F2937),
    composerShadowSpot = Color(0x1F1F2937),
    scrim = Color(0x521F1F1F),
    drawerScrim = Color(0x141F1F1F),
    mediaOverlayBg = Color(0x591F1F1F),
    mediaOverlayFg = Color(0xFFFFFFFF),
    documentPaperBg = Color(0xFFFFFFFF),
    disabledBg = Color(0xFFF0F4F9),
    disabledBorder = Color(0x141F1F1F),
    disabledTitle = Color(0xFFB5BDC7),
    disabledSubtitle = Color(0xFFC4CBD4),
    statusSuccess = Color(0xFF188038),
    statusWarning = Color(0xFFB06000),
    statusDanger = Color(0xFFC5221F),
    onStatusDanger = Color(0xFFFFFFFF),
    code = LightCodeColors,
    fileBadges = LightFileBadgeColors
)

val CoolDarkGeminiColors = GeminiColorTokens(
    isDark = true,
    tone = ThemeTone.COOL,
    bgCanvas = Color(0xFF131314),
    bgBackdrop = Color(0xFF1E1F20),
    bgChatCard = Color(0xFF131314),
    bgFloatingPill = Color(0xFF1E1F20),
    bgDrawer = Color(0xFF1E1F20),
    bgSurface = Color(0xFF1E1F20),
    bgSurfaceElevated = Color(0xFF1E1F20),
    bgSurfaceTonal = Color(0xFF242629),
    bgHover = Color(0xFF303235),
    bgSurfacePressed = Color(0xFF303235),
    bgSurfaceActive = Color(0xFF004A77),
    bgUserBubble = Color(0xFF282A2C),
    bgThinking = Color(0xFF1B1C1D),
    bgMathBlock = Color(0xFF1B1C1D),
    bgCode = Color(0xFF1B1C1D),
    bgCodeHeader = Color(0xFF242527),
    bgInlineCode = Color(0xFF282A2C),
    textPrimary = Color(0xFFE3E3E3),
    textSecondary = Color(0xFFC4C7C5),
    textTertiary = Color(0xFF8E918F),
    accentPrimary = Color(0xFFA8C7FA),
    accentHover = Color(0xFFC2DAFC),
    accentFg = Color(0xFF062E6F),
    accentFab = Color(0xFFA8C7FA),
    borderSubtle = Color(0x14E3E3E3),   // rgba(227, 227, 227, 0.08)
    borderDefault = Color(0x26E3E3E3),  // rgba(227, 227, 227, 0.15)
    borderFocus = Color(0x80A8C7FA),    // rgba(168, 199, 250, 0.50)
    composerShadowAmbient = Color(0x1A000000),
    composerShadowSpot = Color(0x24000000),
    scrim = Color(0x66000000),
    drawerScrim = Color(0x26000000),
    mediaOverlayBg = Color(0x59000000),
    mediaOverlayFg = Color(0xFFE3E3E3),
    documentPaperBg = Color(0xFFFFFFFF),
    disabledBg = Color(0xFF1F2022),
    disabledBorder = Color(0x14E3E3E3),
    disabledTitle = Color(0xFF5A5E62),
    disabledSubtitle = Color(0xFF474B4F),
    statusSuccess = Color(0xFF81C995),
    statusWarning = Color(0xFFFDD663),
    statusDanger = Color(0xFFF28B82),
    onStatusDanger = Color(0xFF601410),
    code = DarkCodeColors,
    fileBadges = DarkFileBadgeColors
)

val LightGeminiColors: GeminiColorTokens = WarmLightGeminiColors
val DarkGeminiColors: GeminiColorTokens = WarmDarkGeminiColors

fun geminiColorsFor(tone: ThemeTone, isDark: Boolean): GeminiColorTokens = when (tone) {
    ThemeTone.WARM -> if (isDark) WarmDarkGeminiColors else WarmLightGeminiColors
    ThemeTone.NEUTRAL -> if (isDark) NeutralDarkGeminiColors else NeutralLightGeminiColors
    ThemeTone.COOL -> if (isDark) CoolDarkGeminiColors else CoolLightGeminiColors
}
