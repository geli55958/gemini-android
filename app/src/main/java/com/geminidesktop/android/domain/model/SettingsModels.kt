package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    val glowIntensity: GlowIntensity = GlowIntensity.STANDARD,
    val activeProviderId: String? = null,
    val activeModelId: String? = null,
    val profile: UserProfile = UserProfile(),
    val generation: GenerationDefaults = GenerationDefaults(),
    val cnSearch: CnSearchSettings = CnSearchSettings(),
    val memory: GlobalMemorySettings = GlobalMemorySettings()
)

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
