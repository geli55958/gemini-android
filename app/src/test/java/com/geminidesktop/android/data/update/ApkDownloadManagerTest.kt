package com.geminidesktop.android.data.update

import com.geminidesktop.android.domain.update.GitHubReleaseAsset
import com.geminidesktop.android.domain.update.ReleaseUpdateInfo
import com.geminidesktop.android.domain.update.SemVer
import com.geminidesktop.android.domain.util.NumberFormatting
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class ApkDownloadManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sha256Hex(bytes: ByteArray): String =
        NumberFormatting.toHexLower(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun mockClient(responses: Map<String, ByteArray>): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val payload = responses[url]
                if (payload != null) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(payload.toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
            }
            .build()

    @Test
    fun downloadsToPartThenAtomicallyRenamesAndVerifiesSha256() = runBlocking {
        val updatesDir = tempFolder.newFolder("updates")
        val apkBytes = ByteArray(100_000) { (it % 251).toByte() }
        val expectedHash = sha256Hex(apkBytes)
        val apkUrl = "https://example.com/gemini-android-v1.5.0-release.apk"
        val shaUrl = "https://example.com/gemini-android-v1.5.0-release.apk.sha256"

        val manager = ApkDownloadManager(
            baseClient = mockClient(
                mapOf(
                    apkUrl to apkBytes,
                    shaUrl to "$expectedHash  gemini-android-v1.5.0-release.apk\n".toByteArray()
                )
            ),
            updatesDir = updatesDir,
            appVersion = "1.4.1"
        )

        val release = ReleaseUpdateInfo(
            tagName = "v1.5.0",
            version = SemVer.parseOrNull("v1.5.0")!!,
            releaseName = "v1.5.0",
            releaseNotes = "notes",
            htmlUrl = "https://github.com/lige55958/gemini-android/releases/tag/v1.5.0",
            publishedAt = "",
            apkAsset = GitHubReleaseAsset(
                name = "gemini-android-v1.5.0-release.apk",
                browserDownloadUrl = apkUrl,
                size = apkBytes.size.toLong()
            ),
            sha256Asset = GitHubReleaseAsset(
                name = "gemini-android-v1.5.0-release.apk.sha256",
                browserDownloadUrl = shaUrl,
                size = 100L
            )
        )

        val progressEvents = mutableListOf<ApkDownloadProgress>()
        var verifiedCallbackHit = false
        val result = manager.download(
            release = release,
            onProgress = { progressEvents += it },
            onVerifyingSha256 = { verifiedCallbackHit = true }
        )

        assertTrue(result is ApkDownloadResult.Success)
        val success = result as ApkDownloadResult.Success
        assertTrue(success.sha256Verified)
        assertTrue(verifiedCallbackHit)
        assertEquals("update-v1.5.0.apk", success.apkFile.name)
        assertTrue(success.apkFile.isFile)
        assertFalse(File(updatesDir, "update-v1.5.0.apk.part").exists())
        assertEquals(100, progressEvents.last().percent)
    }

    @Test
    fun deletesCorruptedFileOnSha256Mismatch() = runBlocking {
        val updatesDir = tempFolder.newFolder("updates_bad")
        val apkBytes = "corrupted-apk-bytes".toByteArray()
        val wrongHash = "0".repeat(64)
        val apkUrl = "https://example.com/app-release.apk"
        val shaUrl = "https://example.com/app-release.apk.sha256"

        val manager = ApkDownloadManager(
            baseClient = mockClient(
                mapOf(
                    apkUrl to apkBytes,
                    shaUrl to "$wrongHash  app-release.apk".toByteArray()
                )
            ),
            updatesDir = updatesDir,
            appVersion = "1.4.1"
        )

        val release = ReleaseUpdateInfo(
            tagName = "v1.5.0",
            version = SemVer.parseOrNull("v1.5.0")!!,
            releaseName = "v1.5.0",
            releaseNotes = "",
            htmlUrl = "https://github.com/lige55958/gemini-android/releases",
            publishedAt = "",
            apkAsset = GitHubReleaseAsset("app-release.apk", apkUrl, apkBytes.size.toLong()),
            sha256Asset = GitHubReleaseAsset("app-release.apk.sha256", shaUrl, 80L)
        )

        val result = manager.download(release = release, onProgress = {})
        assertTrue(result is ApkDownloadResult.ChecksumMismatch)
        assertFalse(File(updatesDir, "update-v1.5.0.apk").exists())
        assertFalse(File(updatesDir, "update-v1.5.0.apk.part").exists())
    }
}
