package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.ui.common.NonDraggableBottomSheet
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Non-draggable bottom sheet for selecting the active provider/model and model-aligned [ThinkingMode],
 * with a quick link to `管理 API 与模型`.
 */
@Composable
fun ModelPickerSheet(
    providers: List<ProviderConfig>,
    activeProviderId: String?,
    activeModelId: String?,
    thinkingMode: ThinkingMode,
    onSelectModel: (providerId: String, modelId: String) -> Unit,
    onSelectThinkingMode: (ThinkingMode) -> Unit,
    onManageProviders: () -> Unit,
    onDismiss: () -> Unit,
    onRenameModel: ((providerId: String, modelId: String, customDisplayName: String?) -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val enabledProviders = providers.filter { provider ->
        provider.enabled && provider.models.any { it.enabled }
    }
    var renameTarget by remember { mutableStateOf<Pair<String, ModelConfig>?>(null) }

    NonDraggableBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(top = 18.dp, bottom = 16.dp)
        ) {
            // Model-aligned ThinkingMode selector (all 7 mainstream depths; unsupported shown in light gray)
            val supportedSet = ThinkingPolicy.supportedModesFor(activeModelId).toSet()
            val effectiveThinkingMode = ThinkingPolicy.coerceForModel(thinkingMode, activeModelId)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "思考深度",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textTertiary
                )
                if (supportedSet.size < ThinkingMode.entries.size) {
                    Text(
                        text = "不支持档位已置灰",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            ThinkingModeSelectorGrid(
                selectedMode = effectiveThinkingMode,
                supportedModes = supportedSet,
                onSelect = onSelectThinkingMode,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = colors.borderSubtle)

            // Enabled providers & models list
            if (enabledProviders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无可用模型，请先在设置中配置 API 提供商",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        color = colors.textSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .padding(vertical = 8.dp)
                ) {
                    enabledProviders.forEach { provider ->
                        val enabledModels = provider.models.filter { it.enabled }
                        item(key = "header_${provider.id}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = provider.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!provider.hasApiKey) {
                                    Text(
                                        text = "未配置密钥",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.statusWarning
                                    )
                                }
                            }
                        }

                        items(
                            items = enabledModels,
                            key = { "${provider.id}_${it.id}" }
                        ) { model ->
                            val isSelected = provider.id == activeProviderId && model.id == activeModelId
                            ModelPickerRow(
                                model = model,
                                isSelected = isSelected,
                                onClick = {
                                    onSelectModel(provider.id, model.id)
                                    onDismiss()
                                },
                                onRenameClick = if (onRenameModel != null) {
                                    { renameTarget = provider.id to model }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = colors.borderSubtle)

            // Quick link to Manage API & Models
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            onDismiss()
                            onManageProviders()
                        }
                    )
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "管理 API 与模型",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = colors.accentPrimary
                )
            }
        }
    }

    renameTarget?.let { (providerId, model) ->
        ModelRenameDialog(
            model = model,
            onDismiss = { renameTarget = null },
            onConfirm = { newCustomName ->
                onRenameModel?.invoke(providerId, model.id, newCustomName)
                renameTarget = null
            }
        )
    }
}

@Composable
private fun ModelPickerRow(
    model: ModelConfig,
    isSelected: Boolean,
    onClick: () -> Unit,
    onRenameClick: (() -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) colors.bgSurfaceActive else colors.bgSurface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.effectiveDisplayName,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (isSelected) colors.accentPrimary else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (model.effectiveDisplayName != model.id) {
                Text(
                    text = model.id,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isSelected) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = colors.accentPrimary,
                modifier = Modifier.size(20.dp)
            )
        }

        if (onRenameClick != null) {
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onRenameClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "修改模型名称",
                    tint = colors.textTertiary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun ModelRenameDialog(
    model: ModelConfig,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit
) {
    val colors = GeminiTheme.colors
    var draftName by remember(model.id, model.customDisplayName, model.displayName) {
        mutableStateOf(model.customDisplayName?.takeIf { it.isNotBlank() } ?: model.displayName)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        title = {
            Text(
                text = "修改模型名称",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "原始型号：${model.id}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary
                )
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text("自定义显示名称") },
                    placeholder = { Text(model.displayName.ifBlank { model.id }) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!model.customDisplayName.isNullOrBlank()) {
                    TextButton(onClick = { onConfirm(null) }) {
                        Text("恢复默认", color = colors.textSecondary)
                    }
                }
                TextButton(
                    onClick = {
                        val trimmed = draftName.trim()
                        val result = if (trimmed.isEmpty() || trimmed == model.displayName) null else trimmed
                        onConfirm(result)
                    }
                ) {
                    Text("保存", color = colors.accentPrimary)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.textSecondary)
            }
        }
    )
}
