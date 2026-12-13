package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    onDismiss: () -> Unit
) {
    val colors = GeminiTheme.colors
    val enabledProviders = providers.filter { provider ->
        provider.enabled && provider.models.any { it.enabled }
    }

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
            // Model-aligned ThinkingMode selector (LOW/MEDIUM/HIGH, plus XHIGH for Neon & Hydrogen)
            val supportedModes = ThinkingPolicy.supportedModesFor(activeModelId)
            val effectiveThinkingMode = ThinkingPolicy.coerceForModel(thinkingMode, activeModelId)
            Text(
                text = "思考深度",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textTertiary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                supportedModes.forEach { mode ->
                    val selected = mode == effectiveThinkingMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) colors.bgSurfaceActive else colors.bgSurfaceTonal)
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.accentPrimary.copy(alpha = 0.45f) else colors.borderSubtle,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable(
                                role = Role.RadioButton,
                                onClick = { onSelectThinkingMode(mode) }
                            )
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.shortLabel(),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) colors.accentPrimary else colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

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
}

@Composable
private fun ModelPickerRow(
    model: ModelConfig,
    isSelected: Boolean,
    onClick: () -> Unit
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
        Text(
            text = model.displayName,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (isSelected) colors.accentPrimary else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (isSelected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = colors.accentPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
