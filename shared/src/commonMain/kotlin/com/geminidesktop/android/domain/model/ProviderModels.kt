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
    val geminiApiLevel: String,
    val apiDisplayName: String
) {
    NONE("none", "NONE", "None"),
    MINIMAL("minimal", "MINIMAL", "Minimal"),
    LOW("low", "LOW", "Low"),
    MEDIUM("medium", "MEDIUM", "Medium"),
    HIGH("high", "HIGH", "High"),
    XHIGH("xhigh", "XHIGH", "XHigh"),
    MAX("max", "MAX", "Max")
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
            "none", "off", "disabled", "no" -> ThinkingMode.NONE
            "minimal", "min" -> ThinkingMode.MINIMAL
            "low" -> ThinkingMode.LOW
            "medium", "med" -> ThinkingMode.MEDIUM
            "high", "auto" -> ThinkingMode.HIGH
            "xhigh", "extra_high", "extra-high", "very_high", "very-high" -> ThinkingMode.XHIGH
            "max", "maximum", "ultra" -> ThinkingMode.MAX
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

    private val O_SERIES_REGEX = Regex("(^|-)o[134](-|$|\\.)")

    private val NONE_ONLY = listOf(ThinkingMode.NONE)
    private val LOW_HIGH = listOf(ThinkingMode.LOW, ThinkingMode.HIGH)
    private val LOW_HIGH_MAX = listOf(ThinkingMode.LOW, ThinkingMode.HIGH, ThinkingMode.MAX)
    private val NONE_LOW_HIGH_MAX = listOf(
        ThinkingMode.NONE,
        ThinkingMode.LOW,
        ThinkingMode.HIGH,
        ThinkingMode.MAX
    )
    private val LOW_MEDIUM_HIGH_XHIGH_MAX = listOf(
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH,
        ThinkingMode.XHIGH,
        ThinkingMode.MAX
    )
    private val NONE_LOW_MEDIUM_HIGH = listOf(
        ThinkingMode.NONE,
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH
    )
    private val NONE_LOW_MEDIUM_HIGH_XHIGH = listOf(
        ThinkingMode.NONE,
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH,
        ThinkingMode.XHIGH
    )
    private val NONE_LOW_MEDIUM_HIGH_MAX = listOf(
        ThinkingMode.NONE,
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH,
        ThinkingMode.MAX
    )
    private val NONE_LOW_MEDIUM_HIGH_XHIGH_MAX = listOf(
        ThinkingMode.NONE,
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH,
        ThinkingMode.XHIGH,
        ThinkingMode.MAX
    )
    private val MINIMAL_LOW_MEDIUM_HIGH = listOf(
        ThinkingMode.MINIMAL,
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH
    )
    private val MINIMAL_LOW_MEDIUM_HIGH_XHIGH = listOf(
        ThinkingMode.MINIMAL,
        ThinkingMode.LOW,
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH,
        ThinkingMode.XHIGH
    )
    private val MEDIUM_HIGH_XHIGH = listOf(
        ThinkingMode.MEDIUM,
        ThinkingMode.HIGH,
        ThinkingMode.XHIGH
    )

    fun normalizeModelId(modelId: String?): String =
        modelId.orEmpty().trim().lowercase().substringAfterLast('/')

    private fun canonicalBaseModelId(modelId: String?): String =
        normalizeModelId(modelId).substringBefore(':').replace('_', '-').replace(' ', '-')

    private fun matchesGemini4Element(base: String, element: String): Boolean =
        (base.contains("gemini") && base.contains(element)) ||
            base == element ||
            base.startsWith("$element-")

    fun isGemini4(modelId: String?): Boolean {
        val base = canonicalBaseModelId(modelId)
        if (base.isEmpty()) return false
        return base.startsWith("gemini-4") ||
            base.contains("gemini-4-") ||
            matchesGemini4Element(base, "helium") ||
            matchesGemini4Element(base, "neon") ||
            matchesGemini4Element(base, "hydrogen") ||
            matchesGemini4Element(base, "carbon") ||
            matchesGemini4Element(base, "argon")
    }

    fun supportsGeminiThinkingBudgetZero(modelId: String?): Boolean {
        val base = canonicalBaseModelId(modelId)
        return (base.contains("gemini-2.5") || base.contains("gemini-2-5")) && base.contains("flash")
    }

    fun supports(mode: ThinkingMode, modelId: String?): Boolean =
        mode in supportedModesFor(modelId)

    fun supportsXHigh(modelId: String?): Boolean =
        supports(ThinkingMode.XHIGH, modelId)

    fun supportedModesFor(modelId: String?): List<ThinkingMode> {
        val base = canonicalBaseModelId(modelId)
        if (base.isEmpty()) return ThinkingMode.entries

        // 2. Gemini 4
        if (matchesGemini4Element(base, "helium")) {
            return MINIMAL_LOW_MEDIUM_HIGH_XHIGH
        }
        if (matchesGemini4Element(base, "neon") || matchesGemini4Element(base, "hydrogen")) {
            return EXTENDED_MODES
        }
        if (matchesGemini4Element(base, "carbon") || matchesGemini4Element(base, "argon")) {
            return STANDARD_MODES
        }
        if (base.startsWith("gemini-4") || base.contains("gemini-4-")) {
            return EXTENDED_MODES
        }

        // 3. Gemini 3 / 3.1
        if (base.contains("gemini-3")) {
            return when {
                base.contains("flash") -> MINIMAL_LOW_MEDIUM_HIGH
                base.contains("gemini-3.1") || base.contains("gemini-3-1") -> STANDARD_MODES
                base.contains("pro") -> LOW_HIGH
                else -> STANDARD_MODES
            }
        }

        // 4. Gemini 2.5
        if (base.contains("gemini-2.5") || base.contains("gemini-2-5")) {
            return if (base.contains("flash")) NONE_LOW_MEDIUM_HIGH else STANDARD_MODES
        }

        // 5. Older Gemini
        if (base.contains("gemini")) {
            return if (base.contains("thinking")) STANDARD_MODES else NONE_ONLY
        }

        // 6. MiniMax
        if (base.contains("minimax")) {
            return if (base.contains("m4")) LOW_MEDIUM_HIGH_XHIGH_MAX else STANDARD_MODES
        }

        // 7. DeepSeek
        if (base.contains("deepseek")) {
            if (base.contains("v2") &&
                !base.contains("r1") &&
                !base.contains("reasoner") &&
                !base.contains("thinking")
            ) {
                return NONE_ONLY
            }
            return if (base.contains("reasoner") || base.contains("r1")) {
                LOW_HIGH_MAX
            } else {
                NONE_LOW_HIGH_MAX
            }
        }

        // 8. Anthropic Claude
        if (base.contains("claude")) {
            val isClaude47Plus = base.contains("4-7") || base.contains("4.7") ||
                base.contains("4-8") || base.contains("4.8") ||
                base.contains("4-9") || base.contains("4.9") ||
                base.contains("claude-5") || base.contains("-5-") || base.contains("-5.")
            if (isClaude47Plus) return NONE_LOW_MEDIUM_HIGH_XHIGH_MAX
            if (base.contains("4-6") || base.contains("4.6")) return NONE_LOW_MEDIUM_HIGH_MAX
            val isClaude4OrThinking = base.contains("claude-4") ||
                base.contains("-4-") ||
                base.contains("-4.") ||
                base.endsWith("-4") ||
                base.contains("4-5") || base.contains("4.5") ||
                base.contains("3-7") || base.contains("3.7") ||
                base.contains("thinking")
            return if (isClaude4OrThinking) NONE_LOW_MEDIUM_HIGH else NONE_ONLY
        }

        // 9. OpenAI GPT-5 / o-series / GPT-4
        if (base.startsWith("gpt-5.2-pro") || base.startsWith("gpt-5.3-pro") || base.startsWith("gpt-5.4-pro") ||
            base.startsWith("gpt-5-2-pro") || base.startsWith("gpt-5-3-pro") || base.startsWith("gpt-5-4-pro")
        ) {
            return MEDIUM_HIGH_XHIGH
        }
        if (base.startsWith("gpt-5.2") || base.startsWith("gpt-5.3") || base.startsWith("gpt-5.4") ||
            base.startsWith("gpt-5-2") || base.startsWith("gpt-5-3") || base.startsWith("gpt-5-4") ||
            base.startsWith("gpt-5.1-codex-max") || base.startsWith("gpt-5-1-codex-max") ||
            base.startsWith("gpt-5-codex")
        ) {
            return NONE_LOW_MEDIUM_HIGH_XHIGH
        }
        if (base.startsWith("gpt-5.1") || base.startsWith("gpt-5-1")) {
            return NONE_LOW_MEDIUM_HIGH
        }
        if (base.startsWith("gpt-5")) {
            return MINIMAL_LOW_MEDIUM_HIGH
        }
        if (O_SERIES_REGEX.containsMatchIn(base)) {
            return STANDARD_MODES
        }
        if ((base.startsWith("gpt-4") || base.startsWith("gpt-3")) &&
            !base.contains("thinking") &&
            !base.contains("reasoning")
        ) {
            return NONE_ONLY
        }

        // 10. Zhipu GLM
        if (base.startsWith("glm-5") || base.startsWith("glm5")) {
            return LOW_HIGH_MAX
        }
        if (base.startsWith("glm-4.5") || base.startsWith("glm-4.6") || base.startsWith("glm-4.7") ||
            base.startsWith("glm-4-5") || base.startsWith("glm-4-6") || base.startsWith("glm-4-7") ||
            base.startsWith("glm-z1")
        ) {
            return NONE_LOW_MEDIUM_HIGH
        }
        if (base.startsWith("glm-4") || base.startsWith("glm-3")) {
            return NONE_ONLY
        }

        // 11. Moonshot Kimi
        if (base.startsWith("kimi-k3") || base.startsWith("kimi-3")) {
            return LOW_HIGH_MAX
        }
        if (base.startsWith("kimi-k2-thinking") || base.startsWith("kimi-k2.5-thinking")) {
            return STANDARD_MODES
        }
        if (base.startsWith("kimi-k2")) {
            return NONE_LOW_MEDIUM_HIGH
        }

        // 12. Alibaba Qwen
        if (base.startsWith("qwq")) {
            return STANDARD_MODES
        }
        if (base.startsWith("qwen3.7") || base.startsWith("qwen-3.7") || base.startsWith("qwen3-7") ||
            base.startsWith("qwen3.8") || base.startsWith("qwen-3.8") || base.startsWith("qwen3-8") ||
            base.startsWith("qwen3-max") || base.startsWith("qwen-3-max")
        ) {
            return NONE_LOW_MEDIUM_HIGH_XHIGH
        }
        if (base.startsWith("qwen3") || base.startsWith("qwen-3")) {
            return NONE_LOW_MEDIUM_HIGH
        }
        if ((base.startsWith("qwen2") || base.startsWith("qwen-2") ||
                base.startsWith("qwen1.5") || base.startsWith("qwen-1.5") ||
                base.startsWith("qwen-turbo")) &&
            !base.contains("thinking")
        ) {
            return NONE_ONLY
        }

        // 13. xAI Grok
        if (base.startsWith("grok-4.3") || base.startsWith("grok-4-3")) {
            return NONE_LOW_MEDIUM_HIGH_XHIGH
        }
        if (base.startsWith("grok-4")) {
            return EXTENDED_MODES
        }
        if (base.startsWith("grok-3-mini")) {
            return LOW_HIGH
        }
        if (base.startsWith("grok-3") || base.startsWith("grok-2")) {
            return NONE_ONLY
        }

        // 14. ByteDance Doubao Seed
        if (base.startsWith("doubao-seed") || base.startsWith("seed-2") ||
            base.startsWith("doubao-2") ||
            base.startsWith("doubao-1.5-thinking") || base.startsWith("doubao-1-5-thinking")
        ) {
            return MINIMAL_LOW_MEDIUM_HIGH
        }

        // 15. Known non-thinking open models
        if ((base.startsWith("llama") || base.startsWith("mistral") ||
                base.startsWith("mixtral") || base.startsWith("gemma")) &&
            !base.contains("thinking") &&
            !base.contains("reasoning") &&
            !base.contains("r1")
        ) {
            return NONE_ONLY
        }

        // 16. Fallback for custom/unknown models
        return if (base.contains("thinking") || base.contains("reasoner") || base.contains("reasoning")) {
            STANDARD_MODES
        } else {
            NONE_LOW_MEDIUM_HIGH
        }
    }

    fun coerceForModel(mode: ThinkingMode, modelId: String?): ThinkingMode {
        val supported = supportedModesFor(modelId)
        if (mode in supported) return mode
        if (supported.isEmpty()) return ThinkingMode.NONE
        if (mode == ThinkingMode.MINIMAL && ThinkingMode.LOW in supported) return ThinkingMode.LOW
        if (mode == ThinkingMode.MEDIUM && ThinkingMode.HIGH in supported) return ThinkingMode.HIGH
        return supported.lastOrNull { it.ordinal < mode.ordinal } ?: supported.first()
    }

    fun usesGeminiThinkingLevel(modelId: String?): Boolean {
        val base = canonicalBaseModelId(modelId)
        if (base.isEmpty()) return false
        return isGemini4(base) ||
            base.startsWith("gemini-3") ||
            base.contains("gemini-3-") ||
            base.contains("gemini-3.")
    }

    fun inferGeminiCapabilities(
        modelId: String,
        inputTokenLimit: Int? = null,
        outputTokenLimit: Int? = null
    ): ModelCapabilities {
        val lower = normalizeModelId(modelId)
        val gemini4 = isGemini4(modelId)
        val isGeminiModern = gemini4 ||
            lower.contains("gemini-1.5") ||
            lower.contains("gemini-2.") ||
            lower.contains("gemini-3") ||
            lower.contains("gemini-4") ||
            lower.contains("gemini-exp")
        val isVision = isGeminiModern || lower.contains("vision") || lower.contains("flash") || lower.contains("pro")
        val isThinking = gemini4 ||
            lower.contains("gemini-2.5") ||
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

private val DEEPSEEK_BRAND_REGEX = Regex("(?i)deepseek")

/**
 * Normalizes known brand capitalization in model display labels (e.g. "Deepseek" -> "DeepSeek").
 */
fun normalizeModelDisplayName(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return DEEPSEEK_BRAND_REGEX.replace(trimmed, "DeepSeek")
}

@Serializable
data class ModelConfig(
    val id: String,
    val displayName: String,
    val providerId: String,
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
    val capabilities: ModelCapabilities = ModelCapabilities(),
    val defaultThinkingMode: ThinkingMode? = null,
    val customDisplayName: String? = null
) {
    val effectiveDisplayName: String
        get() = normalizeModelDisplayName(
            customDisplayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: displayName.trim().ifEmpty { id }
        )
}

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
