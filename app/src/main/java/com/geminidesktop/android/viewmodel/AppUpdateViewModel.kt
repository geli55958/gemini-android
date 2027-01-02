package com.geminidesktop.android.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.geminidesktop.android.BuildConfig
import com.geminidesktop.android.data.update.ApkDownloadManager
import com.geminidesktop.android.data.update.ApkDownloadResult
import com.geminidesktop.android.data.update.UpdateCacheCleaner
import com.geminidesktop.android.domain.update.GitHubReleaseChecker
import com.geminidesktop.android.domain.update.ReleaseUpdateInfo
import com.geminidesktop.android.domain.update.UpdateCheckResult
import com.geminidesktop.android.domain.update.UpdateConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

enum class UpdateDownloadPhase {
    IDLE,
    DOWNLOADING,
    VERIFYING_SHA256,
    READY_TO_INSTALL,
    PERMISSION_REQUIRED,
    FAILED
}

data class ManualCheckFeedback(
    val message: String,
    val isError: Boolean = false,
    val showBrowserFallback: Boolean = false,
    val releasesUrl: String = UpdateConfig.RELEASES_WEB_URL
)

data class AppUpdateUiState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val isChecking: Boolean = false,
    val availableUpdate: ReleaseUpdateInfo? = null,
    val hasBadge: Boolean = false,
    val showUpdateDialog: Boolean = false,
    val downloadPhase: UpdateDownloadPhase = UpdateDownloadPhase.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadPercent: Int = 0,
    val downloadedApkPath: String? = null,
    val errorMessage: String? = null,
    val manualFeedback: ManualCheckFeedback? = null
)

class AppUpdateViewModel(
    private val releaseChecker: GitHubReleaseChecker,
    private val apkDownloadManager: ApkDownloadManager,
    private val updatesCacheDir: File,
    private val currentVersion: String = BuildConfig.VERSION_NAME
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppUpdateUiState(currentVersion = currentVersion))
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private val startupTriggered = AtomicBoolean(false)
    private var downloadJob: Job? = null

    fun runStartupCheckOnce() {
        if (!startupTriggered.compareAndSet(false, true)) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    UpdateCacheCleaner.cleanObsoleteCaches(updatesCacheDir, currentVersion)
                }
            }

            when (val result = releaseChecker.checkForUpdates(currentVersion = currentVersion, manual = false)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update {
                        it.copy(
                            availableUpdate = result.release,
                            hasBadge = true,
                            showUpdateDialog = true
                        )
                    }
                }

                is UpdateCheckResult.SkippedCooldown -> {
                    val cached = result.cachedAvailableUpdate
                    _uiState.update {
                        it.copy(
                            availableUpdate = cached,
                            hasBadge = cached != null && !result.isIgnored,
                            showUpdateDialog = false
                        )
                    }
                }

                is UpdateCheckResult.Ignored -> {
                    _uiState.update {
                        it.copy(
                            availableUpdate = result.release,
                            hasBadge = false,
                            showUpdateDialog = false
                        )
                    }
                }

                is UpdateCheckResult.UpToDate,
                is UpdateCheckResult.NoAndroidAsset,
                is UpdateCheckResult.NetworkOrRateLimited -> {
                    // Silent on startup auto-check
                }
            }
        }
    }

    fun checkForUpdatesManually() {
        if (_uiState.value.isChecking) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isChecking = true, manualFeedback = null)
            }

            when (val result = releaseChecker.checkForUpdates(currentVersion = currentVersion, manual = true)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update { state ->
                        val tagChanged = state.availableUpdate?.tagName != result.release.tagName
                        state.copy(
                            isChecking = false,
                            availableUpdate = result.release,
                            hasBadge = true,
                            showUpdateDialog = true,
                            downloadPhase = if (tagChanged) UpdateDownloadPhase.IDLE else state.downloadPhase,
                            downloadedBytes = if (tagChanged) 0L else state.downloadedBytes,
                            totalBytes = if (tagChanged) result.release.apkAsset.size else state.totalBytes,
                            downloadPercent = if (tagChanged) 0 else state.downloadPercent,
                            downloadedApkPath = if (tagChanged) null else state.downloadedApkPath,
                            errorMessage = if (tagChanged) null else state.errorMessage,
                            manualFeedback = ManualCheckFeedback(
                                message = "发现新版本 ${result.release.tagName}"
                            )
                        )
                    }
                }

                is UpdateCheckResult.UpToDate -> {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = null,
                            hasBadge = false,
                            manualFeedback = ManualCheckFeedback(
                                message = "当前已是最新版本（v$currentVersion）"
                            )
                        )
                    }
                }

                is UpdateCheckResult.NoAndroidAsset -> {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            manualFeedback = ManualCheckFeedback(
                                message = "检测到新版本 ${result.latestTag}，但暂未提供 Android APK 安装包。",
                                showBrowserFallback = true,
                                releasesUrl = result.htmlUrl
                            )
                        )
                    }
                }

                is UpdateCheckResult.NetworkOrRateLimited -> {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            manualFeedback = ManualCheckFeedback(
                                message = result.message,
                                isError = true,
                                showBrowserFallback = true,
                                releasesUrl = result.releasesWebUrl
                            )
                        )
                    }
                }

                is UpdateCheckResult.Ignored,
                is UpdateCheckResult.SkippedCooldown -> {
                    _uiState.update { it.copy(isChecking = false) }
                }
            }
        }
    }

    fun openUpdateDialog() {
        if (_uiState.value.availableUpdate != null) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        }
    }

    fun dismissUpdateDialog() {
        val phase = _uiState.value.downloadPhase
        if (phase == UpdateDownloadPhase.DOWNLOADING || phase == UpdateDownloadPhase.VERIFYING_SHA256) {
            cancelDownload()
        }
        _uiState.update {
            it.copy(
                showUpdateDialog = false,
                errorMessage = null
            )
        }
    }

    fun ignoreAvailableVersion() {
        val release = _uiState.value.availableUpdate ?: return
        cancelDownload()
        viewModelScope.launch {
            runCatching { releaseChecker.ignoreVersion(release.tagName) }
            _uiState.update {
                it.copy(
                    hasBadge = false,
                    showUpdateDialog = false,
                    downloadPhase = UpdateDownloadPhase.IDLE,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    downloadPercent = 0,
                    errorMessage = null
                )
            }
        }
    }

    fun startDownloadOrInstall(
        canRequestPackageInstalls: () -> Boolean,
        onLaunchInstall: (File) -> Unit
    ) {
        val state = _uiState.value
        val release = state.availableUpdate ?: return

        val existingApk = state.downloadedApkPath?.let { File(it) }?.takeIf { it.isFile && it.length() > 0L }
        if (existingApk != null && (state.downloadPhase == UpdateDownloadPhase.READY_TO_INSTALL || state.downloadPhase == UpdateDownloadPhase.PERMISSION_REQUIRED)) {
            if (canRequestPackageInstalls()) {
                _uiState.update {
                    it.copy(downloadPhase = UpdateDownloadPhase.READY_TO_INSTALL, errorMessage = null)
                }
                onLaunchInstall(existingApk)
            } else {
                _uiState.update {
                    it.copy(
                        downloadPhase = UpdateDownloadPhase.PERMISSION_REQUIRED,
                        errorMessage = null
                    )
                }
            }
            return
        }

        if (state.downloadPhase == UpdateDownloadPhase.DOWNLOADING ||
            state.downloadPhase == UpdateDownloadPhase.VERIFYING_SHA256
        ) {
            return
        }

        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    downloadPhase = UpdateDownloadPhase.DOWNLOADING,
                    downloadedBytes = 0L,
                    totalBytes = release.apkAsset.size.coerceAtLeast(0L),
                    downloadPercent = 0,
                    errorMessage = null
                )
            }

            try {
                val result = apkDownloadManager.download(
                    release = release,
                    onProgress = { progress ->
                        _uiState.update {
                            it.copy(
                                downloadPhase = UpdateDownloadPhase.DOWNLOADING,
                                downloadedBytes = progress.downloadedBytes,
                                totalBytes = progress.totalBytes,
                                downloadPercent = progress.percent
                            )
                        }
                    },
                    onVerifyingSha256 = {
                        _uiState.update {
                            it.copy(downloadPhase = UpdateDownloadPhase.VERIFYING_SHA256)
                        }
                    }
                )

                when (result) {
                    is ApkDownloadResult.Success -> {
                        if (canRequestPackageInstalls()) {
                            _uiState.update {
                                it.copy(
                                    downloadPhase = UpdateDownloadPhase.READY_TO_INSTALL,
                                    downloadedApkPath = result.apkFile.absolutePath,
                                    downloadPercent = 100,
                                    errorMessage = null
                                )
                            }
                            onLaunchInstall(result.apkFile)
                        } else {
                            _uiState.update {
                                it.copy(
                                    downloadPhase = UpdateDownloadPhase.PERMISSION_REQUIRED,
                                    downloadedApkPath = result.apkFile.absolutePath,
                                    downloadPercent = 100,
                                    errorMessage = null
                                )
                            }
                        }
                    }

                    is ApkDownloadResult.ChecksumMismatch -> {
                        _uiState.update {
                            it.copy(
                                downloadPhase = UpdateDownloadPhase.FAILED,
                                downloadedApkPath = null,
                                errorMessage = result.message
                            )
                        }
                    }

                    is ApkDownloadResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                downloadPhase = UpdateDownloadPhase.FAILED,
                                errorMessage = result.message
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        downloadPhase = UpdateDownloadPhase.IDLE,
                        downloadedBytes = 0L,
                        downloadPercent = 0,
                        errorMessage = null
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update {
            it.copy(
                downloadPhase = UpdateDownloadPhase.IDLE,
                downloadedBytes = 0L,
                downloadPercent = 0,
                errorMessage = null
            )
        }
    }

    fun onInstallPermissionReturned(
        canRequestPackageInstalls: Boolean,
        onLaunchInstall: (File) -> Unit
    ) {
        val apkFile = _uiState.value.downloadedApkPath?.let { File(it) }?.takeIf { it.isFile }
        if (apkFile == null) {
            _uiState.update {
                it.copy(
                    downloadPhase = UpdateDownloadPhase.FAILED,
                    errorMessage = "安装包缓存已失效，请重新下载。"
                )
            }
            return
        }

        if (canRequestPackageInstalls) {
            _uiState.update {
                it.copy(
                    downloadPhase = UpdateDownloadPhase.READY_TO_INSTALL,
                    errorMessage = null
                )
            }
            onLaunchInstall(apkFile)
        } else {
            _uiState.update {
                it.copy(
                    downloadPhase = UpdateDownloadPhase.PERMISSION_REQUIRED,
                    errorMessage = "尚未开启「安装未知应用」权限，请先在系统设置中开启后再试。"
                )
            }
        }
    }

    fun reportInstallLaunchFailure(message: String) {
        _uiState.update {
            it.copy(
                downloadPhase = UpdateDownloadPhase.FAILED,
                errorMessage = message
            )
        }
    }

    class Factory(
        private val releaseChecker: GitHubReleaseChecker,
        private val apkDownloadManager: ApkDownloadManager,
        private val updatesCacheDir: File,
        private val currentVersion: String = BuildConfig.VERSION_NAME
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AppUpdateViewModel::class.java)) {
                return AppUpdateViewModel(
                    releaseChecker = releaseChecker,
                    apkDownloadManager = apkDownloadManager,
                    updatesCacheDir = updatesCacheDir,
                    currentVersion = currentVersion
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
