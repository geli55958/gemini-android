package com.geminidesktop.android.data.update

import com.geminidesktop.android.domain.update.SemVer
import java.io.File

/**
 * Startup cleanup helper for `cacheDir/updates/`.
 * Removes obsolete downloaded APKs whose SemVer is <= current app version,
 * along with interrupted `.part` / `.tmp` leftovers.
 */
object UpdateCacheCleaner {

    private const val PREFIX = "update-"
    private const val APK_SUFFIX = ".apk"

    fun sanitizeTagForFileName(tagName: String): String {
        val cleaned = tagName.trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
        return cleaned.ifEmpty { "latest" }
    }

    fun targetApkFile(updatesDir: File, tagName: String): File =
        File(updatesDir, "$PREFIX${sanitizeTagForFileName(tagName)}$APK_SUFFIX")

    fun cleanObsoleteCaches(updatesDir: File, currentVersion: String): Int {
        if (!updatesDir.exists() || !updatesDir.isDirectory) return 0
        val currentSemVer = SemVer.parseOrNull(currentVersion)
        var removed = 0

        val children = updatesDir.listFiles() ?: return 0
        for (file in children) {
            if (!file.isFile) continue
            val name = file.name
            val lower = name.lowercase()

            if (lower.endsWith(".part") || lower.endsWith(".tmp")) {
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    removed++
                }
                continue
            }

            if (lower.startsWith(PREFIX) && lower.endsWith(APK_SUFFIX) && currentSemVer != null) {
                val rawTag = name.substring(PREFIX.length, name.length - APK_SUFFIX.length)
                val fileSemVer = SemVer.parseOrNull(rawTag)
                if (fileSemVer != null && fileSemVer <= currentSemVer) {
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        removed++
                    }
                }
            }
        }
        return removed
    }
}
