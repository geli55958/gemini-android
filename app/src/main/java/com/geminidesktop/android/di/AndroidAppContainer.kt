package com.geminidesktop.android.di

import android.content.Context
import com.geminidesktop.android.BuildConfig
import com.geminidesktop.android.data.storage.AndroidKeystoreSecretVault
import com.geminidesktop.android.data.storage.SecretVault
import com.geminidesktop.android.data.update.ApkDownloadManager
import com.geminidesktop.android.data.update.FileUpdateStateStore
import com.geminidesktop.android.data.update.OkHttpUpdateHttpClient
import com.geminidesktop.android.domain.update.GitHubReleaseChecker
import com.geminidesktop.android.domain.util.AppClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Android-specific [AppContainer] subclass extending the cross-platform KMP container with
 * Android-only OTA APK update management (`GitHubReleaseChecker` + `ApkDownloadManager`).
 */
class AndroidAppContainer(
    private val dataRootFile: File,
    secretVault: SecretVault = AndroidKeystoreSecretVault(File(dataRootFile, "secrets.enc.json")),
    appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    cacheRootDir: File = File(dataRootFile, "cache")
) : AppContainer(
    dataRootDir = dataRootFile.absolutePath.toPath(),
    secretVault = secretVault,
    appScope = appScope
) {
    constructor(context: Context) : this(
        dataRootFile = File(context.filesDir, "gemini_android_data"),
        cacheRootDir = context.cacheDir
    )

    private val updateOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    val updatesCacheDir: File = File(cacheRootDir, "updates")

    val updateStateStore: FileUpdateStateStore = FileUpdateStateStore(
        stateFile = File(dataRootFile, "update_check_state.json")
    )

    val updateHttpClient: OkHttpUpdateHttpClient = OkHttpUpdateHttpClient(updateOkHttpClient)

    val releaseChecker: GitHubReleaseChecker = GitHubReleaseChecker(
        httpClient = updateHttpClient,
        stateStore = updateStateStore,
        nowEpochMs = { AppClock.nowEpochMillis() }
    )

    val apkDownloadManager: ApkDownloadManager = ApkDownloadManager(
        baseClient = updateOkHttpClient,
        updatesDir = updatesCacheDir,
        appVersion = BuildConfig.VERSION_NAME
    )
}
