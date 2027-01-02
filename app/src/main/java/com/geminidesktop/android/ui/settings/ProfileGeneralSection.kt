package com.geminidesktop.android.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.data.files.AvatarImageCodec
import com.geminidesktop.android.domain.model.GenerationDefaults
import com.geminidesktop.android.domain.model.UserProfile
import com.geminidesktop.android.ui.common.UserAvatar
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.AppUpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProfileGeneralSection(
    profile: UserProfile,
    generation: GenerationDefaults,
    onSaveDisplayName: (String) -> Unit,
    onUpdateAvatar: (String?) -> Unit,
    onShowMessage: (String) -> Unit,
    onUpdateGeneration: (GenerationDefaults) -> Unit,
    updateUiState: AppUpdateUiState = AppUpdateUiState(),
    onCheckForUpdates: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
    onOpenReleasesInBrowser: (String) -> Unit = {}
) {
    val colors = GeminiTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var displayName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var isProcessingAvatar by remember { mutableStateOf(false) }

    LaunchedEffect(profile.displayName) {
        displayName = profile.displayName
    }

    fun handlePickedAvatarUri(uri: Uri?) {
        if (uri == null || isProcessingAvatar) return
        isProcessingAvatar = true
        scope.launch {
            val encoded = withContext(Dispatchers.IO) {
                AvatarImageCodec.encodeAvatarFromUri(context.contentResolver, uri)
            }
            isProcessingAvatar = false
            if (encoded != null) {
                onUpdateAvatar(encoded)
            } else {
                onShowMessage("无法读取所选图片，请换一张图片重试")
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> handlePickedAvatarUri(uri) }

    val fallbackPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> handlePickedAvatarUri(uri) }

    fun launchAvatarPicker() {
        if (isProcessingAvatar) return
        runCatching {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }.onFailure {
            runCatching {
                fallbackPickerLauncher.launch("image/*")
            }.onFailure {
                onShowMessage("无法打开相册，请检查系统权限")
            }
        }
    }

    val hasChanges = displayName.trim() != profile.displayName
    val hasCustomAvatar = !profile.avatarDataUrl.isNullOrBlank()

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "个人资料",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(modifier = Modifier.size(72.dp)) {
                        UserAvatar(
                            displayName = displayName,
                            avatarDataUrl = profile.avatarDataUrl,
                            size = 72.dp,
                            fallbackFontSize = 28.sp,
                            onClick = { launchAvatarPicker() },
                            onClickLabel = "选择自定义头像"
                        )
                        if (isProcessingAvatar) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(colors.mediaOverlayBg),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.mediaOverlayFg
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = colors.bgSurfaceElevated,
                            border = BorderStroke(1.dp, colors.borderSubtle),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(24.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoCamera,
                                    contentDescription = null,
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "头像",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "展示在主对话界面右上角",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { launchAvatarPicker() },
                                enabled = !isProcessingAvatar,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(if (hasCustomAvatar) "更换头像" else "上传头像")
                            }
                            if (hasCustomAvatar) {
                                TextButton(
                                    onClick = { onUpdateAvatar(null) },
                                    enabled = !isProcessingAvatar,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("恢复默认", color = colors.textSecondary)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("称呼 / 显示名称") },
                    supportingText = {
                        val preview = displayName.trim().ifBlank { "Gemini 用户" }
                        Text("首页问候语预览：「${preview}，今天有什么安排？」")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = { onSaveDisplayName(displayName) },
                        enabled = hasChanges
                    ) {
                        Text("保存资料")
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "自动生成对话标题",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "首轮对话结束后，由当前模型自动总结简洁标题。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                Switch(
                    checked = generation.autoGenerateTitle,
                    onCheckedChange = { checked ->
                        onUpdateGeneration(generation.copy(autoGenerateTitle = checked))
                    }
                )
            }
        }

        // 关于与更新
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
}
