package com.geminidesktop.android.domain.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ReleaseAssetSelectorTest {

    private fun asset(name: String, size: Long = 1024L): GitHubReleaseAsset =
        GitHubReleaseAsset(
            name = name,
            browserDownloadUrl = "https://github.com/lige55958/gemini-android/releases/download/v1.5.0/$name",
            size = size
        )

    @Test
    fun prefersReleaseApkAndPairsExactSha256Asset() {
        val assets = listOf(
            asset("Gemini-iOS-v1.5.0.ipa", size = 30_000_000L),
            asset("gemini-android-v1.5.0-debug.apk", size = 25_000_000L),
            asset("gemini-android-v1.5.0-release.apk", size = 20_000_000L),
            asset("gemini-android-v1.5.0-release.apk.sha256", size = 100L),
            asset("gemini-android-v1.5.0-debug.apk.sha256", size = 100L)
        )

        val selected = ReleaseAssetSelector.selectAndroidApk(assets)
        assertNotNull(selected)
        assertEquals("gemini-android-v1.5.0-release.apk", selected.apk.name)
        assertEquals("gemini-android-v1.5.0-release.apk.sha256", selected.sha256?.name)
    }

    @Test
    fun strictlyExcludesIpaAndSha256WhenNoApkPresent() {
        val assets = listOf(
            asset("Gemini-iOS-v1.5.0.ipa"),
            asset("Gemini-iOS-v1.5.0.ipa.sha256"),
            asset("gemini-android-v1.5.0-release.apk.sha256"),
            asset("source-bundle.zip")
        )

        val selected = ReleaseAssetSelector.selectAndroidApk(assets)
        assertNull(selected)
    }

    @Test
    fun pairsStemSha256AndMultiLineSha256Sums() {
        val assets = listOf(
            asset("gemini-android-1.5.0.apk", size = 18_000_000L),
            asset("gemini-android-1.5.0.sha256", size = 96L)
        )
        val selected = ReleaseAssetSelector.selectAndroidApk(assets)
        assertNotNull(selected)
        assertEquals("gemini-android-1.5.0.apk", selected.apk.name)
        assertEquals("gemini-android-1.5.0.sha256", selected.sha256?.name)
    }

    @Test
    fun fallsBackToNonDebugApkOverDebugAndUnsigned() {
        val assets = listOf(
            asset("app-debug.apk"),
            asset("app-release-unsigned.apk"),
            asset("gemini-android-v1.5.0.apk")
        )
        val selected = ReleaseAssetSelector.selectAndroidApk(assets)
        assertNotNull(selected)
        assertEquals("gemini-android-v1.5.0.apk", selected.apk.name)
        assertNull(selected.sha256)
    }

    @Test
    fun parsesSha256FromPlainAndSumFormats() {
        val hashA = "a".repeat(64)
        val hashB = "b".repeat(64)

        assertEquals(hashA, Sha256Parser.extractExpectedHash("  ${hashA.uppercase()} \n", "app-release.apk"))
        assertEquals(hashA, Sha256Parser.extractExpectedHash("$hashA  app-release.apk", "app-release.apk"))
        assertEquals(
            hashB,
            Sha256Parser.extractExpectedHash(
                """
                $hashA  Gemini-iOS.ipa
                $hashB *dist/gemini-android-v1.5.0-release.apk
                """.trimIndent(),
                "gemini-android-v1.5.0-release.apk"
            )
        )
        assertNull(Sha256Parser.extractExpectedHash("not-a-valid-hash", "app-release.apk"))
    }
}
