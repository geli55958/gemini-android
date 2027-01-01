package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.data.api.ConnectionTestResult
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.ui.chat.ModelRenameDialog
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.common.NonDraggableBottomSheet
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.SaveProviderInput
import kotlinx.coroutines.launch

@Composable
fun ProviderFormSheet(
    initialProvider: ProviderConfig?,
    isTestingConnection: Boolean,
    isFetchingModels: Boolean,
    testResult: ConnectionTestResult?,
    onDismiss: () -> Unit,
    onSave: (SaveProviderInput) -> Unit,
    onTestConnection: (ProviderProtocol, String, String?, String?) -> Unit,
    onFetchModels: suspend (ProviderProtocol, String, String?, String?) -> Result<List<ModelConfig>>
) {
    val colors = GeminiTheme.colors
    val scope = rememberCoroutineScope()

    var protocol by remember {
        mutableStateOf(initialProvider?.protocol ?: ProviderProtocol.GEMINI_NATIVE)
    }
    var name by remember {
        mutableStateOf(initialProvider?.name ?: "Google Gemini")
    }
    var baseUrl by remember {
        mutableStateOf(
            initialProvider?.baseUrl ?: defaultBaseUrlFor(ProviderProtocol.GEMINI_NATIVE)
        )
    }
    var draftApiKey by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(initialProvider?.models.orEmpty()) }
    var customModelId by remember { mutableStateOf("") }
    var customModelDisplayName by remember { mutableStateOf("") }
    var renameTargetModel by remember { mutableStateOf<ModelConfig?>(null) }

    NonDraggableBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        contentColor = colors.textPrimary,
        topScrimPadding = 48.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initialProvider == null) "添加模型提供方" else "编辑提供方",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = colors.textSecondary
                    )
                }
            }

            // Protocol selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProtocolChip(
                    label = "Gemini 原生",
                    selected = protocol == ProviderProtocol.GEMINI_NATIVE,
                    onClick = {
                        protocol = ProviderProtocol.GEMINI_NATIVE
                        if (initialProvider == null) {
                            baseUrl = defaultBaseUrlFor(ProviderProtocol.GEMINI_NATIVE)
                            if (name.isBlank() || name == "OpenAI 兼容") name = "Google Gemini"
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                ProtocolChip(
                    label = "OpenAI 兼容",
                    selected = protocol == ProviderProtocol.OPENAI_COMPATIBLE,
                    onClick = {
                        protocol = ProviderProtocol.OPENAI_COMPATIBLE
                        if (initialProvider == null) {
                            baseUrl = defaultBaseUrlFor(ProviderProtocol.OPENAI_COMPATIBLE)
                            if (name.isBlank() || name == "Google Gemini") name = "OpenAI 兼容"
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("显示名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Base URL") },
                supportingText = {
                    Text(
                        if (protocol == ProviderProtocol.GEMINI_NATIVE) {
                            "默认：https://generativelanguage.googleapis.com/v1beta"
                        } else {
                            "例如 https://api.openai.com/v1 或本地 Ollama http://10.0.2.2:11434/v1"
                        }
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = draftApiKey,
                onValueChange = { draftApiKey = it },
                label = { Text("API Key") },
                placeholder = {
                    Text(
                        when {
                            initialProvider?.hasApiKey == true -> "已保存 (${initialProvider.apiKeyPreview})，留空保持不变"
                            protocol == ProviderProtocol.OPENAI_COMPATIBLE -> "本地 Ollama 可留空"
                            else -> "输入 API Key"
                        }
                    )
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Test connection & Fetch models buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onTestConnection(
                            protocol,
                            baseUrl,
                            draftApiKey.takeIf { it.isNotBlank() },
                            initialProvider?.id
                        )
                    },
                    enabled = baseUrl.isNotBlank() && !isTestingConnection,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("测试连接")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val result = onFetchModels(
                                protocol,
                                baseUrl,
                                draftApiKey.takeIf { it.isNotBlank() },
                                initialProvider?.id
                            )
                            result.onSuccess { fetched ->
                                val existingById = models.associateBy { it.id }
                                val merged = fetched.map { m ->
                                    val existing = existingById[m.id]
                                    if (existing != null) {
                                        m.copy(
                                            enabled = existing.enabled,
                                            defaultThinkingMode = existing.defaultThinkingMode,
                                            customDisplayName = existing.customDisplayName
                                        )
                                    } else {
                                        m
                                    }
                                } + models.filter { it.isCustom && fetched.none { f -> f.id == it.id } }
                                models = merged
                            }
                        }
                    },
                    enabled = baseUrl.isNotBlank() && !isFetchingModels,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isFetchingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("拉取模型")
                }
            }

            testResult?.let { res ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (res.ok) colors.statusSuccess.copy(alpha = 0.12f) else colors.statusDanger.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = buildString {
                            append(if (res.ok) "连接成功" else "连接失败")
                            if (res.latencyMs > 0) append(" (${res.latencyMs}ms)")
                            if (!res.message.isNullOrBlank()) append("：${res.message}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (res.ok) colors.statusSuccess else colors.statusDanger,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Custom model ID & optional display name input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customModelId,
                    onValueChange = { customModelId = it },
                    label = { Text("手动添加模型 ID") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = customModelDisplayName,
                    onValueChange = { customModelDisplayName = it },
                    label = { Text("显示名称（可选）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.bgSurfaceTonal)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "添加模型",
                            onClick = {
                                val trimmed = customModelId.trim()
                                val customAlias = customModelDisplayName.trim().takeIf { it.isNotEmpty() }
                                if (trimmed.isNotEmpty() && models.none { it.id == trimmed }) {
                                    models = models + ModelConfig(
                                        id = trimmed,
                                        displayName = trimmed,
                                        providerId = initialProvider?.id.orEmpty(),
                                        enabled = true,
                                        isCustom = true,
                                        customDisplayName = customAlias
                                    )
                                    customModelId = ""
                                    customModelDisplayName = ""
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    ClaudePlusIcon(
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 1.5.dp
                    )
                }
            }

            // Models list
            if (models.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "模型列表 (${models.count { it.enabled }}/${models.size} 已启用)",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )
                    models.forEach { model ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.bgSurfaceTonal,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = model.enabled,
                                    onCheckedChange = { checked ->
                                        models = models.map {
                                            if (it.id == model.id) it.copy(enabled = checked) else it
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.effectiveDisplayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary
                                    )
                                    if (model.effectiveDisplayName != model.id) {
                                        Text(
                                            text = model.id,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textTertiary
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { renameTargetModel = model }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "修改模型名称",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (model.isCustom) {
                                    IconButton(
                                        onClick = { models = models.filterNot { it.id == model.id } }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "移除自定义模型",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        onSave(
                            SaveProviderInput(
                                id = initialProvider?.id,
                                name = name,
                                protocol = protocol,
                                baseUrl = baseUrl,
                                enabled = initialProvider?.enabled ?: true,
                                rawApiKey = draftApiKey.takeIf { it.isNotBlank() },
                                clearApiKey = false,
                                customHeaders = initialProvider?.customHeaders,
                                models = models
                            )
                        )
                    },
                    enabled = name.isNotBlank() && baseUrl.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存提供方")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    renameTargetModel?.let { target ->
        ModelRenameDialog(
            model = target,
            onDismiss = { renameTargetModel = null },
            onConfirm = { newCustomName ->
                models = models.map { m ->
                    if (m.id == target.id) m.copy(customDisplayName = newCustomName) else m
                }
                renameTargetModel = null
            }
        )
    }
}

@Composable
private fun ProtocolChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.bgSurfaceActive else colors.bgSurfaceTonal,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.accentPrimary else colors.borderSubtle
        )
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) colors.accentPrimary else colors.textSecondary
            )
        }
    }
}

private fun defaultBaseUrlFor(protocol: ProviderProtocol): String = when (protocol) {
    ProviderProtocol.GEMINI_NATIVE -> "https://generativelanguage.googleapis.com/v1beta"
    ProviderProtocol.OPENAI_COMPATIBLE -> "https://api.openai.com/v1"
}
