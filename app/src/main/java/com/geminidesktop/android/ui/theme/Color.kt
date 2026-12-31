package com.geminidesktop.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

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

@Immutable
data class GeminiColorTokens(
    val isDark: Boolean,
    val bgCanvas: Color,
    val bgBackdrop: Color,
    val bgChatCard: Color,
    val bgFloatingPill: Color,
    val bgMathBlock: Color,
    val bgDrawer: Color,
    val bgSurface: Color,
    val bgSurfaceElevated: Color,
    val bgSurfaceTonal: Color,
    val bgSurfacePressed: Color,
    val bgSurfaceActive: Color,
    val bgUserBubble: Color,
    val bgThinking: Color,
    val bgCode: Color,
    val bgInlineCode: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accentPrimary: Color,
    val accentFab: Color,
    val borderSubtle: Color,
    val borderDefault: Color,
    val statusSuccess: Color,
    val statusWarning: Color,
    val statusDanger: Color,
    val glowBottomCore: Color,
    val glowBottomMid: Color,
    val glowBottomEdge: Color,
    val code: GeminiCodeColors
)

val LightGeminiColors = GeminiColorTokens(
    isDark = false,
    bgCanvas = Color(0xFFFFFFFF),
    bgBackdrop = Color(0xFFEFEFEF),
    bgChatCard = Color(0xFFFFFFFF),
    bgFloatingPill = Color(0xFFFFFFFF),
    bgMathBlock = Color(0xFFF7F8FA),
    bgDrawer = Color(0xFFFFFFFF),
    bgSurface = Color(0xFFFFFFFF),
    bgSurfaceElevated = Color(0xFFFFFFFF),
    bgSurfaceTonal = Color(0xFFF1F2F4),
    bgSurfacePressed = Color(0xFFE8EAED),
    bgSurfaceActive = Color(0xFFE8F0FE),
    bgUserBubble = Color(0xFFEDF2FA),
    bgThinking = Color(0xFFF6F7F9),
    bgCode = Color(0xFFF5F7FA),
    bgInlineCode = Color(0xFFEEF1F6),
    textPrimary = Color(0xFF1A1A1C),
    textSecondary = Color(0xFF5C6066),
    textTertiary = Color(0xFF838890),
    accentPrimary = Color(0xFF0B57D0),
    accentFab = Color(0xFF2B7DE9),
    borderSubtle = Color(0xFFECEEF2),
    borderDefault = Color(0xFFE0E3E8),
    statusSuccess = Color(0xFF188038),
    statusWarning = Color(0xFFB06000),
    statusDanger = Color(0xFFC5221F),
    glowBottomCore = Color(0xE0C5E3FB),
    glowBottomMid = Color(0x8FE2F0FD),
    glowBottomEdge = Color(0x00FFFFFF),
    code = GeminiCodeColors(
        keyword = Color(0xFFCF222E),
        string = Color(0xFF0A3069),
        function = Color(0xFF8250DF),
        number = Color(0xFF0550AE),
        type = Color(0xFF953800),
        comment = Color(0xFF6E7781),
        plain = Color(0xFF1F2328)
    )
)

val DarkGeminiColors = GeminiColorTokens(
    isDark = true,
    bgCanvas = Color(0xFF131314),
    bgBackdrop = Color(0xFF0E0F11),
    bgChatCard = Color(0xFF1A1B1E),
    bgFloatingPill = Color(0xFF242629),
    bgMathBlock = Color(0xFF222428),
    bgDrawer = Color(0xFF1E1F20),
    bgSurface = Color(0xFF1E1F20),
    bgSurfaceElevated = Color(0xFF282A2C),
    bgSurfaceTonal = Color(0xFF282A2C),
    bgSurfacePressed = Color(0xFF333537),
    bgSurfaceActive = Color(0xFF004A77),
    bgUserBubble = Color(0xFF2A2C30),
    bgThinking = Color(0xFF202226),
    bgCode = Color(0xFF1A1B1D),
    bgInlineCode = Color(0xFF2C2E30),
    textPrimary = Color(0xFFE8E8EA),
    textSecondary = Color(0xFFC4C7C5),
    textTertiary = Color(0xFF8E918F),
    accentPrimary = Color(0xFFA8C7FA),
    accentFab = Color(0xFF2B7DE9),
    borderSubtle = Color(0xFF2C2E30),
    borderDefault = Color(0xFF3C4043),
    statusSuccess = Color(0xFF81C995),
    statusWarning = Color(0xFFFDD663),
    statusDanger = Color(0xFFF28B82),
    glowBottomCore = Color(0x333186FF),
    glowBottomMid = Color(0x1C1C4EA6),
    glowBottomEdge = Color(0x00131314),
    code = GeminiCodeColors(
        keyword = Color(0xFFFF7B72),
        string = Color(0xFFA5D6FF),
        function = Color(0xFFD2A8FF),
        number = Color(0xFF79C0FF),
        type = Color(0xFFFFA657),
        comment = Color(0xFF8B949E),
        plain = Color(0xFFE6EDF3)
    )
)
