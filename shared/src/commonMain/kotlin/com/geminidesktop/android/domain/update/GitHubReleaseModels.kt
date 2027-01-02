package com.geminidesktop.android.domain.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GitHubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
    @SerialName("content_type")
    val contentType: String = ""
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url")
    val htmlUrl: String = "",
    @SerialName("published_at")
    val publishedAt: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubReleaseAsset> = emptyList()
)

data class SelectedAndroidAssets(
    val apk: GitHubReleaseAsset,
    val sha256: GitHubReleaseAsset? = null
)

@Serializable
data class CachedReleaseSummary(
    val tagName: String,
    val releaseName: String = "",
    val body: String = "",
    val htmlUrl: String = "",
    val publishedAt: String = "",
    val apkAssetName: String? = null,
    val apkDownloadUrl: String? = null,
    val apkSizeBytes: Long = 0L,
    val sha256AssetName: String? = null,
    val sha256DownloadUrl: String? = null
)

@Serializable
data class UpdateCacheState(
    val etag: String? = null,
    val lastCheckEpochMs: Long = 0L,
    val ignoredTag: String? = null,
    val cachedRelease: CachedReleaseSummary? = null
)

data class ReleaseUpdateInfo(
    val tagName: String,
    val version: SemVer,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkAsset: GitHubReleaseAsset,
    val sha256Asset: GitHubReleaseAsset? = null
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseUpdateInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestTag: String? = null) : UpdateCheckResult
    data class Ignored(val release: ReleaseUpdateInfo) : UpdateCheckResult
    data class SkippedCooldown(
        val cachedAvailableUpdate: ReleaseUpdateInfo? = null,
        val isIgnored: Boolean = false
    ) : UpdateCheckResult
    data class NoAndroidAsset(
        val latestTag: String,
        val htmlUrl: String
    ) : UpdateCheckResult
    data class NetworkOrRateLimited(
        val isRateLimited: Boolean,
        val message: String,
        val releasesWebUrl: String = UpdateConfig.RELEASES_WEB_URL
    ) : UpdateCheckResult
}

data class UpdateHttpResponse(
    val statusCode: Int,
    val body: String = "",
    val etag: String? = null,
    val rateLimitRemaining: Int? = null,
    val errorMessage: String? = null
)

interface UpdateHttpClient {
    suspend fun get(url: String, headers: Map<String, String>): UpdateHttpResponse
}

interface UpdateStateStore {
    suspend fun read(): UpdateCacheState
    suspend fun write(state: UpdateCacheState)
}
