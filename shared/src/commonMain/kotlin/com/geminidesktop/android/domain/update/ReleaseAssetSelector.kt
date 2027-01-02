package com.geminidesktop.android.domain.update

/**
 * Selects the best Android `.apk` release asset and optional companion `.sha256`
 * checksum asset from a multi-platform GitHub Release asset list.
 */
object ReleaseAssetSelector {

    fun selectAndroidApk(assets: List<GitHubReleaseAsset>): SelectedAndroidAssets? {
        val validAssets = assets.filter {
            it.name.isNotBlank() && isHttpUrl(it.browserDownloadUrl)
        }
        val apkCandidates = validAssets.filter { isAndroidApkAsset(it.name) }
        if (apkCandidates.isEmpty()) return null

        val bestApk = apkCandidates.withIndex()
            .maxWithOrNull(
                compareBy<IndexedValue<GitHubReleaseAsset>>(
                    { scoreApkCandidate(it.value.name) },
                    { -it.index }
                )
            )
            ?.value ?: return null

        val matchedSha256 = findCompanionSha256(bestApk.name, validAssets)
        return SelectedAndroidAssets(apk = bestApk, sha256 = matchedSha256)
    }

    private fun isAndroidApkAsset(fileName: String): Boolean {
        val lower = fileName.trim().lowercase()
        if (!lower.endsWith(".apk")) return false
        if (lower.endsWith(".ipa") || lower.endsWith(".sha256") || lower.endsWith(".sha256sum")) {
            return false
        }
        return true
    }

    private fun scoreApkCandidate(fileName: String): Int {
        val lower = fileName.trim().lowercase()
        var score = 0
        val hasRelease = lower.contains("release")
        val hasDebug = lower.contains("debug")
        val hasUnsigned = lower.contains("unsigned")

        if (hasRelease && !hasDebug && !hasUnsigned) score += 100
        if (!hasDebug) score += 40
        if (!hasUnsigned) score += 30
        if (lower.contains("universal")) score += 12
        if (lower.contains("arm64")) score += 8
        if (lower.contains("android")) score += 4
        return score
    }

    private fun findCompanionSha256(
        apkName: String,
        assets: List<GitHubReleaseAsset>
    ): GitHubReleaseAsset? {
        val lowerApk = apkName.trim().lowercase()
        val stem = lowerApk.removeSuffix(".apk")

        val exactCandidates = listOf(
            "$lowerApk.sha256",
            "$stem.sha256",
            "$lowerApk.sha256sum",
            "$stem.sha256sum"
        )
        for (candidateName in exactCandidates) {
            assets.firstOrNull { it.name.trim().lowercase() == candidateName }?.let { return it }
        }

        // Fallback: a single shared checksum file (e.g., SHA256SUMS / checksums.sha256)
        val shaFiles = assets.filter {
            val lower = it.name.trim().lowercase()
            lower.endsWith(".sha256") ||
                lower.endsWith(".sha256sum") ||
                lower == "sha256sums" ||
                lower == "sha256sums.txt"
        }
        val onlySha = shaFiles.singleOrNull() ?: return null
        val onlyShaLower = onlySha.name.trim().lowercase()
        if (onlyShaLower.contains(".ipa") || onlyShaLower.contains("ios")) {
            return null
        }
        return onlySha
    }

    private fun isHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }
}

/**
 * Extracts a normalized lowercase 64-hex SHA-256 digest from `.sha256` / `SHA256SUMS` text.
 */
object Sha256Parser {

    private val lineRegex = Regex("""^\s*([0-9a-fA-F]{64})(?:\s+\*?(.+))?\s*$""")

    fun extractExpectedHash(checksumContent: String, targetFileName: String): String? {
        val lines = checksumContent
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        if (lines.isEmpty()) return null

        val normalizedTarget = targetFileName.trim().lowercase()
        var singleAnonymousHash: String? = null
        var validHashLineCount = 0

        for (line in lines) {
            val match = lineRegex.matchEntire(line) ?: continue
            val hash = match.groupValues[1].lowercase()
            val fileSpec = match.groupValues.getOrNull(2)?.trim().orEmpty()
            validHashLineCount++

            if (fileSpec.isEmpty()) {
                if (singleAnonymousHash == null) singleAnonymousHash = hash
                continue
            }

            val cleanName = fileSpec
                .removePrefix("*")
                .replace('\\', '/')
                .substringAfterLast('/')
                .trim()
                .lowercase()
            if (cleanName == normalizedTarget) {
                return hash
            }
        }

        return if (validHashLineCount == 1) singleAnonymousHash else null
    }
}
