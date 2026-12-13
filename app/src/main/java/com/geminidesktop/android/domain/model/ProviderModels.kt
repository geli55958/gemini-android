package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ProviderProtocol {
    @SerialName("gemini-native") GEMINI_NATIVE,
    @SerialName("openai-compatible") OPENAI_COMPATIBLE
}

@Serializable
enum class ThinkingMode {
    @SerialName("off") OFF,
    @SerialName("auto") AUTO,
    @SerialName("low") LOW,
    @SerialName("medium") MEDIUM,
    @SerialName("high") HIGH
}

@Serializable
data class ModelCapabilities(
    val vision: Boolean = false,
    val pdfNative: Boolean = false,
    val audioNative: Boolean = false,
    val videoNative: Boolean = false,
    val thinking: Boolean = false,
    val maxContextTokens: Int? = null,
    val maxOutputTokens: Int? = null
)

@Serializable
data class ModelConfig(
    val id: String,
    val displayName: String,
    val providerId: String,
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
    val capabilities: ModelCapabilities = ModelCapabilities(),
    val defaultThinkingMode: ThinkingMode? = null
)

@Serializable
data class ProviderConfig(
    val id: String,
    val name: String,
    val protocol: ProviderProtocol,
    val baseUrl: String,
    val enabled: Boolean = true,
    val apiKeyRef: String,
    val hasApiKey: Boolean = false,
    val apiKeyPreview: String = "",
    val customHeaders: Map<String, String>? = null,
    val models: List<ModelConfig> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long
)
