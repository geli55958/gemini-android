package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.data.api.ConnectionTestResult
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.SaveProviderInput

@Composable
fun ProvidersSettingsSection(
    providers: List<ProviderConfig>,
    isTestingConnection: Boolean,
    isFetchingModels: Boolean,
    testResult: ConnectionTestResult?,
    onSaveProvider: (SaveProviderInput) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onTestConnection: (ProviderProtocol, String, String?, String?) -> Unit,
    onFetchModels: suspend (ProviderProtocol, String, String?, String?) -> Result<List<ModelConfig>>,
    onClearTestResult: () -> Unit
) {
    val colors = GeminiTheme.colors
    var showFormSheet by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ProviderConfig?>(null) }
    var deletingProvider by remember { mutableStateOf<ProviderConfig?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Keystore security badge
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.bgSurfaceActive.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.accentPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Android Keystore AES-256-GCM 本地加密",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accentPrimary
                    )
                    Text(
                        text = "API Key 仅加密保存在设备安全硬件中，界面与备份绝不暴露明文。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        }

        // Header + Add button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已配置提供方 (${providers.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )
            Button(
                onClick = {
                    onClearTestResult()
                    editingProvider = null
                    showFormSheet = true
                }
            ) {
                ClaudePlusIcon(
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 1.5.dp
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("添加提供方")
            }
        }

        if (providers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.bgSurfaceTonal,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "尚未配置任何模型提供方",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "支持 Google Gemini 原生 API、OpenAI 兼容接口及本地免密钥 Ollama。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            providers.forEach { provider ->
                ProviderCard(
                    provider = provider,
                    onEdit = {
                        onClearTestResult()
                        editingProvider = provider
                        showFormSheet = true
                    },
                    onDelete = { deletingProvider = provider }
                )
            }
        }
    }

    if (showFormSheet) {
        ProviderFormSheet(
            initialProvider = editingProvider,
            isTestingConnection = isTestingConnection,
            isFetchingModels = isFetchingModels,
            testResult = testResult,
            onDismiss = {
                showFormSheet = false
                onClearTestResult()
            },
            onSave = { input ->
                onSaveProvider(input)
                showFormSheet = false
                onClearTestResult()
            },
            onTestConnection = onTestConnection,
            onFetchModels = onFetchModels
        )
    }

    deletingProvider?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingProvider = null },
            title = { Text("删除提供方「${target.name}」？") },
            text = { Text("将同时从 Keystore 移除关联的加密密钥，历史对话内容不受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProvider(target.id)
                        deletingProvider = null
                    }
                ) {
                    Text("删除", color = colors.statusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingProvider = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun ProviderCard(
    provider: ProviderConfig,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = GeminiTheme.colors
    val protocolLabel = when (provider.protocol) {
        ProviderProtocol.GEMINI_NATIVE -> "Gemini 原生"
        ProviderProtocol.OPENAI_COMPATIBLE -> "OpenAI 兼容"
    }
    val enabledCount = provider.models.count { it.enabled }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.bgSurface,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.bgSurfaceTonal)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = protocolLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = provider.baseUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "编辑",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = colors.statusDanger,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (provider.hasApiKey) {
                        "密钥：${provider.apiKeyPreview.ifBlank { "已加密保存" }}"
                    } else {
                        "密钥：未设置（免密钥模式）"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (provider.hasApiKey) colors.statusSuccess else colors.textSecondary
                )
                Text(
                    text = "已启用 $enabledCount / ${provider.models.size} 个模型",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}
