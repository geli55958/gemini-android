package com.geminidesktop.android.ui.update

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.geminidesktop.android.domain.update.ReleaseUpdateInfo
import com.geminidesktop.android.domain.util.NumberFormatting
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.AppUpdateUiState
import com.geminidesktop.android.viewmodel.UpdateDownloadPhase

@Composable
fun AppUpdateDialog(
    uiState: AppUpdateUiState,
    release: ReleaseUpdateInfo,
    onUpdateNow: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onCancelDownload: () -> Unit,
    onLater: () -> Unit,
    onIgnoreVersion: () -> Unit,
    onOpenInBrowser: (String) -> Unit
) {
    val colors = GeminiTheme.colors
    val isBusy = uiState.downloadPhase == UpdateDownloadPhase.DOWNLOADING ||
        uiState.downloadPhase == UpdateDownloadPhase.VERIFYING_SHA256

    Dialog(
        onDismissRequest = {
            if (!isBusy) onLater()
        },
        properties = DialogProperties(
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.bgSurfaceElevated,
            border = BorderStroke(1.dp, colors.borderSubtle),
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.bgSurfaceTonal),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "发现新版本",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = GeminiTheme.bodyFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 19.sp
                            ),
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.bgSurfaceTonal
                            ) {
                                Text(
                                    text = "v${uiState.currentVersion} → ${release.tagName}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = GeminiTheme.codeFontFamily,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            if (release.apkAsset.size > 0L) {
                                Text(
                                    text = NumberFormatting.formatFileSize(release.apkAsset.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }

                // Formatted scrollable release notes
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.bgSurfaceTonal,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val notes = remember(release.releaseNotes) {
                        parseReleaseNotesBlocks(release.releaseNotes)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 76.dp, max = 230.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (notes.isEmpty()) {
                            Text(
                                text = "本次更新包含功能改进与稳定性优化。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        } else {
                            notes.forEach { block ->
                                ReleaseNoteBlockRow(block = block, colors = colors)
                            }
                        }
                    }
                }

                // Download / Verification / Permission / Error status panel
                when (uiState.downloadPhase) {
                    UpdateDownloadPhase.DOWNLOADING -> {
                        val progressFraction = if (uiState.totalBytes > 0L) {
                            (uiState.downloadedBytes.toFloat() / uiState.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val sizeText = if (uiState.totalBytes > 0L) {
                                    "${NumberFormatting.formatFileSize(uiState.downloadedBytes)} / ${NumberFormatting.formatFileSize(uiState.totalBytes)}"
                                } else {
                                    NumberFormatting.formatFileSize(uiState.downloadedBytes)
                                }
                                Text(
                                    text = "正在下载安装包 · $sizeText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                                Text(
                                    text = "${uiState.downloadPercent}%",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = GeminiTheme.codeFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = colors.textPrimary
                                )
                            }
                            if (progressFraction != null) {
                                LinearProgressIndicator(
                                    progress = { progressFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = colors.accentPrimary,
                                    trackColor = colors.bgSurfaceActive,
                                    strokeCap = StrokeCap.Round
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = colors.accentPrimary,
                                    trackColor = colors.bgSurfaceActive,
                                    strokeCap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    UpdateDownloadPhase.VERIFYING_SHA256 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "正在校验安装包完整性（SHA-256）...",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = colors.accentPrimary,
                                trackColor = colors.bgSurfaceActive,
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }

                    UpdateDownloadPhase.PERMISSION_REQUIRED -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.bgSurfaceTonal,
                            border = BorderStroke(1.dp, colors.statusWarning.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = null,
                                    tint = colors.statusWarning,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(18.dp)
                                )
                                Text(
                                    text = uiState.errorMessage
                                        ?: "安装包已下载完成。请先在系统设置中允许「安装未知应用」，授权后返回本应用将自动继续安装。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textPrimary
                                )
                            }
                        }
                    }

                    UpdateDownloadPhase.READY_TO_INSTALL -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = colors.statusSuccess,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "安装包已准备就绪，点击「立即安装」继续。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }

                    UpdateDownloadPhase.FAILED -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.statusDanger.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, colors.statusDanger.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = colors.statusDanger,
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .size(18.dp)
                                    )
                                    Text(
                                        text = uiState.errorMessage ?: "下载失败，请稍后重试。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textPrimary
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onOpenInBrowser(release.htmlUrl) },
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

                    UpdateDownloadPhase.IDLE -> Unit
                }

                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

                // Footer action buttons
                when (uiState.downloadPhase) {
                    UpdateDownloadPhase.IDLE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = onIgnoreVersion,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "忽略此版本",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textTertiary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TextButton(
                                    onClick = onLater,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "稍后",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textSecondary
                                    )
                                }
                                Button(
                                    onClick = onUpdateNow,
                                    shape = RoundedCornerShape(20.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentPrimary,
                                        contentColor = colors.accentFg
                                    ),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "立即更新",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                            }
                        }
                    }

                    UpdateDownloadPhase.DOWNLOADING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onCancelDownload) {
                                Text(
                                    text = "取消下载",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }

                    UpdateDownloadPhase.VERIFYING_SHA256 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = {}, enabled = false) {
                                Text(
                                    text = "校验中...",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textTertiary
                                )
                            }
                        }
                    }

                    UpdateDownloadPhase.PERMISSION_REQUIRED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onLater) {
                                Text(
                                    text = "稍后",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Button(
                                onClick = onRequestInstallPermission,
                                shape = RoundedCornerShape(20.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accentPrimary,
                                    contentColor = colors.accentFg
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "前往授权",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }

                    UpdateDownloadPhase.READY_TO_INSTALL -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onLater) {
                                Text(
                                    text = "稍后",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Button(
                                onClick = onUpdateNow,
                                shape = RoundedCornerShape(20.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accentPrimary,
                                    contentColor = colors.accentFg
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "立即安装",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }

                    UpdateDownloadPhase.FAILED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onLater) {
                                Text(
                                    text = "稍后",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Button(
                                onClick = onUpdateNow,
                                shape = RoundedCornerShape(20.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accentPrimary,
                                    contentColor = colors.accentFg
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "重试下载",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private sealed interface ReleaseNoteBlock {
    data class Heading(val text: String) : ReleaseNoteBlock
    data class Bullet(val text: String) : ReleaseNoteBlock
    data class Paragraph(val text: String) : ReleaseNoteBlock
}

private fun parseReleaseNotesBlocks(raw: String): List<ReleaseNoteBlock> {
    if (raw.isBlank()) return emptyList()
    val blocks = mutableListOf<ReleaseNoteBlock>()
    raw.lineSequence().forEach { line ->
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> Unit
            trimmed.startsWith("#") -> {
                val heading = trimmed.trimStart('#').trim()
                if (heading.isNotEmpty()) blocks += ReleaseNoteBlock.Heading(heading)
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                val item = trimmed.substring(2).trim()
                if (item.isNotEmpty()) blocks += ReleaseNoteBlock.Bullet(item)
            }
            else -> blocks += ReleaseNoteBlock.Paragraph(trimmed)
        }
    }
    return blocks
}

@Composable
private fun ReleaseNoteBlockRow(
    block: ReleaseNoteBlock,
    colors: GeminiColorTokens
) {
    when (block) {
        is ReleaseNoteBlock.Heading -> {
            Text(
                text = formatInlineMarkdown(block.text, colors),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = GeminiTheme.bodyFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = colors.textPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        is ReleaseNoteBlock.Bullet -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textTertiary
                )
                Text(
                    text = formatInlineMarkdown(block.text, colors),
                    style = MaterialTheme.typography.bodySmall.copy(
                        lineHeight = 20.sp
                    ),
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        is ReleaseNoteBlock.Paragraph -> {
            Text(
                text = formatInlineMarkdown(block.text, colors),
                style = MaterialTheme.typography.bodySmall.copy(
                    lineHeight = 20.sp
                ),
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun formatInlineMarkdown(
    text: String,
    colors: GeminiColorTokens
): AnnotatedString {
    val codeFont = GeminiTheme.codeFontFamily
    return remember(text, colors, codeFont) {
        buildAnnotatedString {
            var i = 0
            while (i < text.length) {
                if (text.startsWith("**", i)) {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.textPrimary)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                        continue
                    }
                }
                if (text[i] == '`') {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = codeFont,
                                background = colors.bgInlineCode,
                                color = colors.textPrimary
                            )
                        ) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                        continue
                    }
                }
                append(text[i])
                i++
            }
        }
    }
}
