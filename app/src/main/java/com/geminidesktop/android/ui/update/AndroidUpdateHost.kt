package com.geminidesktop.android.ui.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.data.update.ApkInstaller
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.AppUpdateUiState
import com.geminidesktop.android.viewmodel.AppUpdateViewModel
import java.io.File

/**
 * Android-only OTA update card injected into `ProfileGeneralSection`'s `updateSection` slot.
 */
@Composable
fun AndroidUpdateSettingsCard(
    updateUiState: AppUpdateUiState,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onOpenReleasesInBrowser: (String) -> Unit
) {
    val colors = GeminiTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.bgSurface,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "应用更新",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.textPrimary
                        )
                        val available = updateUiState.availableUpdate
                        if (available != null) {
                            Surface(
                                onClick = onOpenUpdateDialog,
                                shape = RoundedCornerShape(10.dp),
                                color = colors.bgSurfaceTonal,
                                border = BorderStroke(1.dp, colors.borderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (updateUiState.hasBadge) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(colors.statusDanger)
                                        )
                                    }
                                    Text(
                                        text = "新版本 ${available.tagName}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = GeminiTheme.codeFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "当前版本 v${updateUiState.currentVersion}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = GeminiTheme.codeFontFamily
                        ),
                        color = colors.textSecondary
                    )
                }

                OutlinedButton(
                    onClick = onCheckForUpdates,
                    enabled = !updateUiState.isChecking,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    if (updateUiState.isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = colors.accentPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "检查中",
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "检查更新",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            val feedback = updateUiState.manualFeedback
            if (feedback != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (feedback.isError) {
                        colors.statusDanger.copy(alpha = 0.08f)
                    } else {
                        colors.bgSurfaceTonal
                    },
                    border = BorderStroke(
                        1.dp,
                        if (feedback.isError) colors.statusDanger.copy(alpha = 0.25f) else colors.borderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = feedback.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (feedback.isError) colors.textPrimary else colors.textSecondary
                        )
                        if (feedback.showBrowserFallback) {
                            OutlinedButton(
                                onClick = { onOpenReleasesInBrowser(feedback.releasesUrl) },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "浏览器打开 GitHub Releases",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Android-only OTA update dialog overlay injected into `GeminiApp`'s `extraOverlayContent` slot.
 */
@Composable
fun AndroidUpdateOverlayHost(
    updateViewModel: AppUpdateViewModel,
    updateUiState: AppUpdateUiState
) {
    val context = LocalContext.current
    val launchApkInstall: (File) -> Unit = { apkFile ->
        ApkInstaller.launchInstall(context, apkFile).onFailure { err ->
            updateViewModel.reportInstallLaunchFailure(
                "拉起系统安装器失败：${err.message ?: "请稍后重试"}"
            )
        }
    }

    val unknownSourcesPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        updateViewModel.onInstallPermissionReturned(
            canRequestPackageInstalls = ApkInstaller.canRequestPackageInstalls(context),
            onLaunchInstall = launchApkInstall
        )
    }

    val availableUpdate = updateUiState.availableUpdate
    if (updateUiState.showUpdateDialog && availableUpdate != null) {
        AppUpdateDialog(
            uiState = updateUiState,
            release = availableUpdate,
            onUpdateNow = {
                updateViewModel.startDownloadOrInstall(
                    canRequestPackageInstalls = { ApkInstaller.canRequestPackageInstalls(context) },
                    onLaunchInstall = launchApkInstall
                )
            },
            onRequestInstallPermission = {
                runCatching {
                    unknownSourcesPermissionLauncher.launch(
                        ApkInstaller.createUnknownAppSourcesSettingsIntent(context)
                    )
                }.onFailure {
                    updateViewModel.reportInstallLaunchFailure("无法打开系统安装权限设置，请在系统设置中手动授权。")
                }
            },
            onCancelDownload = { updateViewModel.cancelDownload() },
            onLater = { updateViewModel.dismissUpdateDialog() },
            onIgnoreVersion = { updateViewModel.ignoreAvailableVersion() },
            onOpenInBrowser = { url ->
                ApkInstaller.openUrlInBrowser(context, url)
            }
        )
    }
}
