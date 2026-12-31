package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

const val BODY_FONT_SIZE_MIN_SP = 14.5f
const val BODY_FONT_SIZE_MAX_SP = 17.0f
const val BODY_FONT_SIZE_STEP_SP = 0.5f

fun snapBodyFontSizeSp(value: Float): Float {
    val clamped = value.coerceIn(BODY_FONT_SIZE_MIN_SP, BODY_FONT_SIZE_MAX_SP)
    val stepIndex = ((clamped - BODY_FONT_SIZE_MIN_SP) / BODY_FONT_SIZE_STEP_SP).roundToInt()
    return (BODY_FONT_SIZE_MIN_SP + stepIndex * BODY_FONT_SIZE_STEP_SP)
        .coerceIn(BODY_FONT_SIZE_MIN_SP, BODY_FONT_SIZE_MAX_SP)
}

@Serializable
enum class ThemeMode {
    @SerialName("light") LIGHT,
    @SerialName("dark") DARK,
    @SerialName("system") SYSTEM
}

@Serializable
enum class FontSizeScale {
    @SerialName("sm") SM,
    @SerialName("md") MD,
    @SerialName("lg") LG
}

@Serializable
enum class GlowIntensity {
    @SerialName("standard") STANDARD,
    @SerialName("soft") SOFT,
    @SerialName("off") OFF
}

@Serializable
enum class SidebarFilterScope {
    @SerialName("all") ALL,
    @SerialName("pinned") PINNED,
    @SerialName("with-files") WITH_FILES,
    @SerialName("standalone") STANDALONE
}

@Serializable
data class UserProfile(
    val displayName: String = "Gemini 用户",
    val avatarDataUrl: String? = null
)

@Serializable
data class GenerationDefaults(
    val temperature: Double = 0.7,
    val topP: Double = 0.95,
    val maxOutputTokens: Int? = 8192,
    val thinkingMode: ThinkingMode = ThinkingMode.HIGH,
    val globalSystemPrompt: String = "",
    val autoGenerateTitle: Boolean = true,
    val sendOnEnter: Boolean = true
)

@Serializable
data class AppSettings(
    val schemaVersion: Int = 1,
    val theme: ThemeMode = ThemeMode.LIGHT,
    val fontSize: FontSizeScale = FontSizeScale.MD,
    val bodyFontSizeSp: Float? = null,
    val glowIntensity: GlowIntensity = GlowIntensity.STANDARD,
    val activeProviderId: String? = null,
    val activeModelId: String? = null,
    val profile: UserProfile = UserProfile(),
    val generation: GenerationDefaults = GenerationDefaults(),
    val cnSearch: CnSearchSettings = CnSearchSettings(),
    val memory: GlobalMemorySettings = GlobalMemorySettings()
) {
    fun effectiveBodyFontSizeSp(): Float =
        bodyFontSizeSp?.let { snapBodyFontSizeSp(it) } ?: when (fontSize) {
            FontSizeScale.SM -> 14.5f
            FontSizeScale.MD -> 15.5f
            FontSizeScale.LG -> 17.0f
        }
}

@Serializable
data class WorkspaceBackupArchive(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val settings: AppSettings,
    val providers: List<ProviderConfig>,
    val conversations: List<Conversation>,
    val notebooks: List<Notebook>,
    val memories: List<MemoryEntry> = emptyList()
)
