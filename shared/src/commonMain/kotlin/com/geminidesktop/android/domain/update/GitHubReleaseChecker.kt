package com.geminidesktop.android.domain.update

import kotlinx.serialization.json.Json

/**
 * Pure-Kotlin GitHub Releases update checker with:
 * - Anonymous requests (`Accept: application/vnd.github+json`, `User-Agent`, zero tokens)
 * - Persistent ETag (`If-None-Match`) + `304 Not Modified` cache reuse
 * - Strict SemVer comparison
 * - 12-hour auto-check cooldown & version ignore support (bypassed on manual checks)
 */
class GitHubReleaseChecker(
    private val httpClient: UpdateHttpClient,
    private val stateStore: UpdateStateStore,
    private val apiUrl: String = UpdateConfig.LATEST_RELEASE_API_URL,
    private val releasesWebUrl: String = UpdateConfig.RELEASES_WEB_URL,
    private val cooldownMs: Long = UpdateConfig.AUTO_CHECK_COOLDOWN_MS,
    private val nowEpochMs: () -> Long = { 0L },
    private val json: Json = defaultJson()
) {

    suspend fun getCachedAvailableUpdate(currentVersion: String): Pair<ReleaseUpdateInfo?, Boolean> {
        val state = stateStore.read()
        val summary = state.cachedRelease ?: return null to false
        val currentSemVer = SemVer.parseOrNull(currentVersion) ?: return null to false
        val info = summary.toUpdateInfoOrNull(currentSemVer) ?: return null to false
        val ignored = isTagIgnored(info.tagName, state.ignoredTag)
        return info to ignored
    }

    suspend fun ignoreVersion(tagName: String) {
        val state = stateStore.read()
        stateStore.write(state.copy(ignoredTag = tagName.trim()))
    }

    suspend fun checkForUpdates(
        currentVersion: String,
        manual: Boolean
    ): UpdateCheckResult {
        val currentSemVer = SemVer.parseOrNull(currentVersion)
            ?: return UpdateCheckResult.UpToDate(currentVersion = currentVersion)

        val state = stateStore.read()
        val now = nowEpochMs()

        if (!manual && state.lastCheckEpochMs > 0L && now >= state.lastCheckEpochMs) {
            val elapsed = now - state.lastCheckEpochMs
            if (elapsed < cooldownMs) {
                val cachedUpdate = state.cachedRelease?.toUpdateInfoOrNull(currentSemVer)
                val ignored = cachedUpdate != null && isTagIgnored(cachedUpdate.tagName, state.ignoredTag)
                return UpdateCheckResult.SkippedCooldown(
                    cachedAvailableUpdate = cachedUpdate,
                    isIgnored = ignored
                )
            }
        }

        val headers = buildMap {
            put("Accept", UpdateConfig.ACCEPT_HEADER)
            put("X-GitHub-Api-Version", UpdateConfig.API_VERSION_HEADER)
            put("User-Agent", UpdateConfig.userAgent(currentVersion))
            if (!state.etag.isNullOrBlank() && state.cachedRelease != null) {
                put("If-None-Match", state.etag)
            }
        }

        val response = try {
            httpClient.get(apiUrl, headers)
        } catch (t: Throwable) {
            return UpdateCheckResult.NetworkOrRateLimited(
                isRateLimited = false,
                message = "无法连接 GitHub 检查更新，请检查网络或前往浏览器查看。",
                releasesWebUrl = releasesWebUrl
            )
        }

        return when (response.statusCode) {
            304 -> {
                val cached = state.cachedRelease
                if (cached == null) {
                    UpdateCheckResult.NetworkOrRateLimited(
                        isRateLimited = false,
                        message = "更新缓存不可用，请重试或前往浏览器查看。",
                        releasesWebUrl = releasesWebUrl
                    )
                } else {
                    stateStore.write(
                        state.copy(
                            etag = response.etag ?: state.etag,
                            lastCheckEpochMs = now
                        )
                    )
                    evaluateSummary(
                        summary = cached,
                        currentVersion = currentVersion,
                        currentSemVer = currentSemVer,
                        ignoredTag = state.ignoredTag,
                        manual = manual
                    )
                }
            }

            200 -> {
                val dto = runCatching {
                    json.decodeFromString<GitHubReleaseDto>(response.body)
                }.getOrNull() ?: return UpdateCheckResult.NetworkOrRateLimited(
                    isRateLimited = false,
                    message = "解析更新信息失败，请稍后重试或前往浏览器查看。",
                    releasesWebUrl = releasesWebUrl
                )

                val summary = dto.toCachedSummary(releasesWebUrl)
                stateStore.write(
                    state.copy(
                        etag = response.etag ?: state.etag,
                        lastCheckEpochMs = now,
                        cachedRelease = summary
                    )
                )
                evaluateSummary(
                    summary = summary,
                    currentVersion = currentVersion,
                    currentSemVer = currentSemVer,
                    ignoredTag = state.ignoredTag,
                    manual = manual
                )
            }

            404 -> {
                stateStore.write(state.copy(lastCheckEpochMs = now))
                UpdateCheckResult.UpToDate(currentVersion = currentVersion, latestTag = null)
            }

            403, 429 -> {
                val isRateLimited = response.statusCode == 429 ||
                    response.rateLimitRemaining == 0 ||
                    response.body.contains("rate limit", ignoreCase = true)
                val msg = if (isRateLimited) {
                    "GitHub API 请求频率受限，请稍后再试或直接通过浏览器打开 Releases 页面。"
                } else {
                    "访问 GitHub 受限（HTTP ${response.statusCode}），可通过浏览器查看 Releases 页面。"
                }
                UpdateCheckResult.NetworkOrRateLimited(
                    isRateLimited = isRateLimited,
                    message = msg,
                    releasesWebUrl = releasesWebUrl
                )
            }

            else -> {
                UpdateCheckResult.NetworkOrRateLimited(
                    isRateLimited = false,
                    message = response.errorMessage?.takeIf { it.isNotBlank() }
                        ?: "网络受限（HTTP ${response.statusCode}），可通过浏览器查看 GitHub Releases。",
                    releasesWebUrl = releasesWebUrl
                )
            }
        }
    }

    private fun evaluateSummary(
        summary: CachedReleaseSummary,
        currentVersion: String,
        currentSemVer: SemVer,
        ignoredTag: String?,
        manual: Boolean
    ): UpdateCheckResult {
        val remoteSemVer = SemVer.parseOrNull(summary.tagName)
            ?: return UpdateCheckResult.UpToDate(
                currentVersion = currentVersion,
                latestTag = summary.tagName.takeIf { it.isNotBlank() }
            )

        if (!remoteSemVer.isNewerThan(currentSemVer)) {
            return UpdateCheckResult.UpToDate(
                currentVersion = currentVersion,
                latestTag = summary.tagName
            )
        }

        val info = summary.toUpdateInfoOrNull(currentSemVer)
            ?: return UpdateCheckResult.NoAndroidAsset(
                latestTag = summary.tagName,
                htmlUrl = summary.htmlUrl.ifBlank { releasesWebUrl }
            )

        if (!manual && isTagIgnored(info.tagName, ignoredTag)) {
            return UpdateCheckResult.Ignored(info)
        }

        return UpdateCheckResult.UpdateAvailable(info)
    }

    private fun GitHubReleaseDto.toCachedSummary(fallbackUrl: String): CachedReleaseSummary {
        val selected = ReleaseAssetSelector.selectAndroidApk(assets)
        return CachedReleaseSummary(
            tagName = tagName.trim(),
            releaseName = name?.trim().orEmpty().ifEmpty { tagName.trim() },
            body = body?.trim().orEmpty(),
            htmlUrl = htmlUrl.trim().ifEmpty { fallbackUrl },
            publishedAt = publishedAt?.trim().orEmpty(),
            apkAssetName = selected?.apk?.name,
            apkDownloadUrl = selected?.apk?.browserDownloadUrl,
            apkSizeBytes = selected?.apk?.size ?: 0L,
            sha256AssetName = selected?.sha256?.name,
            sha256DownloadUrl = selected?.sha256?.browserDownloadUrl
        )
    }

    private fun CachedReleaseSummary.toUpdateInfoOrNull(currentSemVer: SemVer): ReleaseUpdateInfo? {
        val remoteSemVer = SemVer.parseOrNull(tagName) ?: return null
        if (!remoteSemVer.isNewerThan(currentSemVer)) return null
        val apkName = apkAssetName?.takeIf { it.isNotBlank() } ?: return null
        val apkUrl = apkDownloadUrl?.takeIf { it.isNotBlank() } ?: return null

        val apkAsset = GitHubReleaseAsset(
            name = apkName,
            browserDownloadUrl = apkUrl,
            size = apkSizeBytes
        )
        val shaAsset = if (!sha256AssetName.isNullOrBlank() && !sha256DownloadUrl.isNullOrBlank()) {
            GitHubReleaseAsset(
                name = sha256AssetName,
                browserDownloadUrl = sha256DownloadUrl
            )
        } else {
            null
        }
        return ReleaseUpdateInfo(
            tagName = tagName.ifBlank { remoteSemVer.displayTag },
            version = remoteSemVer,
            releaseName = releaseName.ifBlank { tagName },
            releaseNotes = body,
            htmlUrl = htmlUrl.ifBlank { releasesWebUrl },
            publishedAt = publishedAt,
            apkAsset = apkAsset,
            sha256Asset = shaAsset
        )
    }

    private fun isTagIgnored(remoteTag: String, ignoredTag: String?): Boolean {
        if (ignoredTag.isNullOrBlank()) return false
        val remoteVer = SemVer.parseOrNull(remoteTag)
        val ignoredVer = SemVer.parseOrNull(ignoredTag)
        return if (remoteVer != null && ignoredVer != null) {
            remoteVer.compareTo(ignoredVer) <= 0
        } else {
            remoteTag.trim().equals(ignoredTag.trim(), ignoreCase = true)
        }
    }

    companion object {
        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
    }
}
