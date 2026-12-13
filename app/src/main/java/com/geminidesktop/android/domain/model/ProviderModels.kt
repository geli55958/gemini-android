package com.geminidesktop.android.domain.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
enum class ProviderProtocol {
    @SerialName("gemini-native") GEMINI_NATIVE,
    @SerialName("openai-compatible") OPENAI_COMPATIBLE
}

@Serializable(with = ThinkingModeSerializer::class)
enum class ThinkingMode(
    val wireValue: String,
    val geminiApiLevel: String
) {
    LOW("low", "LOW"),
    MEDIUM("medium", "MEDIUM"),
    HIGH("high", "HIGH"),
    XHIGH("xhigh", "XHIGH")
}

object ThinkingModeSerializer : KSerializer<ThinkingMode> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor(
            "com.geminidesktop.android.domain.model.ThinkingMode",
            PrimitiveKind.STRING
        )

    override fun serialize(encoder: Encoder, value: ThinkingMode) {
        encoder.encodeString(value.wireValue)
    }

    override fun deserialize(decoder: Decoder): ThinkingMode {
        return when (decoder.decodeString().trim().lowercase()) {
            "low", "minimal", "off" -> ThinkingMode.LOW
            "medium" -> ThinkingMode.MEDIUM
            "high", "auto" -> ThinkingMode.HIGH
            "xhigh", "extra_high", "extra-high" -> ThinkingMode.XHIGH
            else -> ThinkingMode.HIGH
        }
    }
}

object ThinkingPolicy {
    val STANDARD_MODES: List<ThinkingMode> = listOf(
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH
    )

    val EXTENDED_MODES: List<ThinkingMode> = listOf(
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH,
        ThinkingMode.XHIGH
    )

    fun normalizeModelId(modelId: String?): String =
        modelId.orEmpty().trim().lowercase().substringAfterLast('/')

    fun isGemini4(modelId: String?): Boolean {
        val norm = normalizeModelId(modelId)
        return norm.startsWith("gemini-4") || norm.contains("gemini-4-")
    }

    fun supportsXHigh(modelId: String?): Boolean {
        val norm = normalizeModelId(modelId)
        if (norm.isEmpty()) return false
        return (norm.contains("gemini-4") && (norm.contains("neon") || norm.contains("hydrogen"))) ||
            norm == "neon" || norm == "hydrogen"
    }

    fun supportedModesFor(modelId: String?): List<ThinkingMode> =
        if (supportsXHigh(modelId)) EXTENDED_MODES else STANDARD_MODES

    fun coerceForModel(mode: ThinkingMode, modelId: String?): ThinkingMode =
        if (mode == ThinkingMode.XHIGH && !supportsXHigh(modelId)) ThinkingMode.HIGH else mode

    fun usesGeminiThinkingLevel(modelId: String?): Boolean {
        val norm = normalizeModelId(modelId)
        if (norm.isEmpty()) return false
        return norm.startsWith("gemini-4") ||
            norm.startsWith("gemini-3") ||
            norm.contains("gemini-4-") ||
            norm.contains("gemini-3-") ||
            norm.contains("gemini-3.")
    }

    fun inferGeminiCapabilities(
        modelId: String,
        inputTokenLimit: Int? = null,
        outputTokenLimit: Int? = null
    ): ModelCapabilities {
        val lower = normalizeModelId(modelId)
        val isGeminiModern = lower.contains("gemini-1.5") ||
            lower.contains("gemini-2.") ||
            lower.contains("gemini-3") ||
            lower.contains("gemini-4") ||
            lower.contains("gemini-exp")
        val isVision = isGeminiModern || lower.contains("vision") || lower.contains("flash") || lower.contains("pro")
        val isThinking = lower.contains("gemini-2.5") ||
            lower.contains("gemini-3") ||
            lower.contains("gemini-4") ||
            lower.contains("thinking")
        return ModelCapabilities(
            vision = isVision,
            pdfNative = isGeminiModern,
            audioNative = isGeminiModern,
            videoNative = isGeminiModern,
            thinking = isThinking,
            maxContextTokens = inputTokenLimit,
            maxOutputTokens = outputTokenLimit
        )
    }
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
