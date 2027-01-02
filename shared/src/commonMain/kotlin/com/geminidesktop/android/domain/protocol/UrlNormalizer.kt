package com.geminidesktop.android.domain.protocol

object UrlNormalizer {
    const val DEFAULT_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com"
    const val DEFAULT_OPENAI_BASE_URL = "https://api.openai.com/v1"

    fun normalizeBaseUrl(raw: String, fallback: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return fallback.trimEnd('/')
        return trimmed
    }

    fun normalizeGeminiBaseUrl(raw: String): String {
        var url = normalizeBaseUrl(raw, DEFAULT_GEMINI_BASE_URL)
        val suffixes = listOf("/v1beta/models", "/v1/models", "/v1beta", "/v1")
        for (suffix in suffixes) {
            if (url.endsWith(suffix, ignoreCase = true)) {
                url = url.dropLast(suffix.length).trimEnd('/')
                break
            }
        }
        return url
    }

    fun geminiStreamGenerateUrl(baseUrl: String, modelId: String): String {
        val base = normalizeGeminiBaseUrl(baseUrl)
        val cleanModel = modelId.trim().removePrefix("models/")
        return "$base/v1beta/models/$cleanModel:streamGenerateContent?alt=sse"
    }

    fun geminiGenerateUrl(baseUrl: String, modelId: String): String {
        val base = normalizeGeminiBaseUrl(baseUrl)
        val cleanModel = modelId.trim().removePrefix("models/")
        return "$base/v1beta/models/$cleanModel:generateContent"
    }

    fun geminiModelsUrl(baseUrl: String): String {
        val base = normalizeGeminiBaseUrl(baseUrl)
        return "$base/v1beta/models"
    }

    fun geminiUploadUrl(baseUrl: String): String {
        val base = normalizeGeminiBaseUrl(baseUrl)
        return "$base/upload/v1beta/files"
    }

    fun normalizeOpenAiBaseUrl(raw: String): String {
        var url = normalizeBaseUrl(raw, DEFAULT_OPENAI_BASE_URL)
        if (url.endsWith("/chat/completions", ignoreCase = true)) {
            url = url.dropLast("/chat/completions".length).trimEnd('/')
        } else if (url.endsWith("/models", ignoreCase = true)) {
            url = url.dropLast("/models".length).trimEnd('/')
        }
        return url
    }

    fun openAiChatCompletionsUrl(baseUrl: String): String {
        val base = normalizeOpenAiBaseUrl(baseUrl)
        return if (base.endsWith("/v1", ignoreCase = true) ||
            base.matches(Regex(".*/v\\d+$", RegexOption.IGNORE_CASE))
        ) {
            "$base/chat/completions"
        } else {
            "$base/v1/chat/completions"
        }
    }

    fun openAiModelsUrl(baseUrl: String): String {
        val base = normalizeOpenAiBaseUrl(baseUrl)
        return if (base.endsWith("/v1", ignoreCase = true) ||
            base.matches(Regex(".*/v\\d+$", RegexOption.IGNORE_CASE))
        ) {
            "$base/models"
        } else {
            "$base/v1/models"
        }
    }
}
