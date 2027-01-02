package com.geminidesktop.android.data.update

import com.geminidesktop.android.domain.update.ReleaseUpdateInfo
import com.geminidesktop.android.domain.update.Sha256Parser
import com.geminidesktop.android.domain.update.UpdateConfig
import com.geminidesktop.android.domain.util.NumberFormatting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ApkDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val percent: Int
)

sealed interface ApkDownloadResult {
    data class Success(val apkFile: File, val sha256Verified: Boolean) : ApkDownloadResult
    data class ChecksumMismatch(val message: String) : ApkDownloadResult
    data class Failure(val message: String) : ApkDownloadResult
}

/**
 * Streaming APK downloader with `.part` temp file, atomic rename, cancellation cleanup,
 * and optional SHA-256 verification.
 */
class ApkDownloadManager(
    baseClient: OkHttpClient,
    private val updatesDir: File,
    private val appVersion: String
) {
    private val downloadClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun download(
        release: ReleaseUpdateInfo,
        onProgress: (ApkDownloadProgress) -> Unit,
        onVerifyingSha256: () -> Unit = {}
    ): ApkDownloadResult = withContext(Dispatchers.IO) {
        if (!updatesDir.exists()) {
            updatesDir.mkdirs()
        }

        val targetFile = UpdateCacheCleaner.targetApkFile(updatesDir, release.tagName)
        val partFile = File(updatesDir, "${targetFile.name}.part")

        val sha256Asset = release.sha256Asset
        val expectedSha256: String? = if (sha256Asset != null) {
            fetchExpectedSha256(
                shaUrl = sha256Asset.browserDownloadUrl,
                targetApkAssetName = release.apkAsset.name
            ) ?: return@withContext ApkDownloadResult.Failure(
                "无法获取或解析 SHA-256 校验文件，请稍后重试或通过浏览器下载。"
            )
        } else {
            null
        }

        // Reuse already downloaded verified APK if present
        if (targetFile.isFile && targetFile.length() > 0L) {
            val reusable = if (expectedSha256 != null) {
                onVerifyingSha256()
                computeFileSha256(targetFile).equals(expectedSha256, ignoreCase = true)
            } else {
                release.apkAsset.size <= 0L || targetFile.length() == release.apkAsset.size
            }
            if (reusable) {
                val size = targetFile.length()
                onProgress(ApkDownloadProgress(size, size, 100))
                return@withContext ApkDownloadResult.Success(
                    apkFile = targetFile,
                    sha256Verified = expectedSha256 != null
                )
            } else {
                runCatching { targetFile.delete() }
            }
        }

        runCatching { if (partFile.exists()) partFile.delete() }

        val request = Request.Builder()
            .url(release.apkAsset.browserDownloadUrl)
            .header("User-Agent", UpdateConfig.userAgent(appVersion))
            .get()
            .build()

        val call = downloadClient.newCall(request)
        val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext ApkDownloadResult.Failure(
                        "下载安装包失败（HTTP ${response.code}），请重试或通过浏览器下载。"
                    )
                }
                val body = response.body ?: return@withContext ApkDownloadResult.Failure(
                    "下载响应为空，请重试。"
                )

                val totalBytes = body.contentLength().takeIf { it > 0L }
                    ?: release.apkAsset.size.coerceAtLeast(0L)

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportBytes = 0L
                var lastReportTimeMs = 0L

                onProgress(ApkDownloadProgress(0L, totalBytes, 0))

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (downloaded - lastReportBytes >= 64 * 1024L || now - lastReportTimeMs >= 80L) {
                                lastReportBytes = downloaded
                                lastReportTimeMs = now
                                val pct = computePercent(downloaded, totalBytes)
                                onProgress(ApkDownloadProgress(downloaded, totalBytes, pct))
                            }
                        }
                        output.flush()
                        output.fd.sync()
                    }
                }

                onProgress(
                    ApkDownloadProgress(
                        downloadedBytes = downloaded,
                        totalBytes = if (totalBytes > 0L) totalBytes else downloaded,
                        percent = 100
                    )
                )

                if (downloaded <= 0L) {
                    runCatching { partFile.delete() }
                    return@withContext ApkDownloadResult.Failure("下载的安装包为空，请重试。")
                }

                if (totalBytes > 0L && downloaded != totalBytes) {
                    runCatching { partFile.delete() }
                    return@withContext ApkDownloadResult.Failure("下载不完整，请重试。")
                }

                if (expectedSha256 != null) {
                    onVerifyingSha256()
                    val actualSha256 = NumberFormatting.toHexLower(digest.digest())
                    if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                        runCatching { partFile.delete() }
                        runCatching { if (targetFile.exists()) targetFile.delete() }
                        return@withContext ApkDownloadResult.ChecksumMismatch(
                            "安装包 SHA-256 完整性校验失败，已自动删除损坏文件，请重试。"
                        )
                    }
                }

                moveAtomically(partFile, targetFile)
                ApkDownloadResult.Success(
                    apkFile = targetFile,
                    sha256Verified = expectedSha256 != null
                )
            }
        } catch (ce: CancellationException) {
            runCatching { if (partFile.exists()) partFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { if (partFile.exists()) partFile.delete() }
            ApkDownloadResult.Failure(
                "下载中断：${t.message?.takeIf { it.isNotBlank() } ?: "请检查网络连接后重试"}"
            )
        } finally {
            cancelHandle.dispose()
        }
    }

    private fun fetchExpectedSha256(shaUrl: String, targetApkAssetName: String): String? {
        val request = Request.Builder()
            .url(shaUrl)
            .header("User-Agent", UpdateConfig.userAgent(appVersion))
            .get()
            .build()
        return runCatching {
            downloadClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val content = resp.body?.string().orEmpty()
                Sha256Parser.extractExpectedHash(content, targetApkAssetName)
            }
        }.getOrNull()
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        return NumberFormatting.toHexLower(digest.digest())
    }

    private fun computePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: UnsupportedOperationException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
