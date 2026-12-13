package com.geminidesktop.android.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.data.storage.BackupImportMode
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.StorageStats
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DataStorageSection(
    stats: StorageStats?,
    onExportBackupJson: suspend () -> String,
    onImportBackupJson: (String, BackupImportMode) -> Unit,
    onCleanBlobs: () -> Unit,
    onClearAllData: () -> Unit
) {
    val colors = GeminiTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingImportMode by remember { mutableStateOf(BackupImportMode.MERGE) }
    var showImportModeDialog by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var localFeedback by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = onExportBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(StandardCharsets.UTF_8))
                        } ?: error("无法打开目标文件")
                    }
                    localFeedback = "备份已导出成功（不含 API Key 明文）"
                }.onFailure { err ->
                    localFeedback = "导出失败：${err.message ?: "未知错误"}"
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            input.bufferedReader(StandardCharsets.UTF_8).readText()
                        } ?: error("无法读取所选文件")
                    }
                    onImportBackupJson(json, pendingImportMode)
                }.onFailure { err ->
                    localFeedback = "读取备份文件失败：${err.message ?: "未知错误"}"
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Storage stats card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "本地存储统计",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatCell(label = "对话", value = "${stats?.conversationCount ?: 0}")
                    StatCell(label = "笔记本", value = "${stats?.notebookCount ?: 0}")
                    StatCell(label = "提供方", value = "${stats?.providerCount ?: 0}")
                    StatCell(label = "附件缓存", value = formatBytes(stats?.blobTotalBytes ?: 0L))
                }
            }
        }

        // Backup & Restore card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "数据备份与迁移",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                Text(
                    text = "采用与桌面端 100% 兼容的 JSON 归档格式（schemaVersion = 1），导出时绝不包含 API Key 明文。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )

                Button(
                    onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportLauncher.launch("gemini-backup-$stamp.json")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("导出全部数据 (兼容桌面端 JSON)")
                }

                OutlinedButton(
                    onClick = { showImportModeDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("导入数据备份 (合并 / 覆盖)")
                }

                localFeedback?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accentPrimary
                    )
                }
            }
        }

        // Danger Zone
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.statusDanger.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "存储维护与危险操作",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.statusDanger
                )

                OutlinedButton(
                    onClick = onCleanBlobs,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("清理未引用附件缓存 (${stats?.blobCount ?: 0} 个文件)")
                }

                Button(
                    onClick = { showClearAllDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.statusDanger,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("清空全部对话与笔记本")
                }
            }
        }
    }

    if (showImportModeDialog) {
        AlertDialog(
            onDismissRequest = { showImportModeDialog = false },
            title = { Text("选择导入方式") },
            text = {
                Text("「合并导入」会保留现有数据并按更新时间合并；「覆盖导入」会先清空现有对话、笔记本和配置再导入（已保存的 Keystore 密钥不受影响）。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImportMode = BackupImportMode.MERGE
                        showImportModeDialog = false
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                ) {
                    Text("合并导入")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            pendingImportMode = BackupImportMode.REPLACE
                            showImportModeDialog = false
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }
                    ) {
                        Text("覆盖导入", color = colors.statusDanger)
                    }
                    TextButton(onClick = { showImportModeDialog = false }) {
                        Text("取消")
                    }
                }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text("确认清空全部数据？") },
            text = {
                Text("此操作将永久删除本地所有对话、笔记本及附件缓存，无法撤销。建议先导出 JSON 备份。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllDialog = false
                        onClearAllData()
                    }
                ) {
                    Text("确认清空", color = colors.statusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun StatCell(label: String, value: String) {
    val colors = GeminiTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
