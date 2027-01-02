package com.geminidesktop.android.domain.update

/**
 * Pure-Kotlin GitHub Releases update configuration (KMP-ready).
 *
 * No GitHub token is ever embedded in the client; public repository metadata
 * is queried anonymously with ETag (`If-None-Match`) caching to preserve rate limits.
 */
object UpdateConfig {
    const val GITHUB_OWNER: String = "lige55958"
    const val GITHUB_REPO: String = "gemini-android"

    const val LATEST_RELEASE_API_URL: String =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

    const val RELEASES_WEB_URL: String =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

    const val ACCEPT_HEADER: String = "application/vnd.github+json"
    const val API_VERSION_HEADER: String = "2022-11-28"
    const val AUTO_CHECK_COOLDOWN_MS: Long = 12L * 60L * 60L * 1000L

    fun userAgent(appVersion: String): String {
        val clean = appVersion.trim().ifEmpty { "0.0.0" }
        return "GeminiAndroid/$clean (https://github.com/$GITHUB_OWNER/$GITHUB_REPO)"
    }
}
