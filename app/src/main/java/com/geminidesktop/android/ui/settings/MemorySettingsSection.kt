package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.GlobalMemorySettings
import com.geminidesktop.android.domain.model.MemoryCategory
import com.geminidesktop.android.domain.model.MemoryEntry
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlin.math.roundToInt

@Composable
fun MemorySettingsSection(
    memorySettings: GlobalMemorySettings,
    memories: List<MemoryEntry>,
    onToggleGlobalMemory: (Boolean) -> Unit,
    onToggleAutoExtract: (Boolean) -> Unit,
    onToggleCrossChatRecall: (Boolean) -> Unit,
    onMaxRecallSnippetsChange: (Int) -> Unit,
    onAddMemory: (content: String, category: MemoryCategory) -> Unit,
    onUpdateMemory: (id: String, content: String, category: MemoryCategory) -> Unit,
    onToggleMemoryEntry: (id: String, enabled: Boolean) -> Unit,
    onDeleteMemoryEntry: (id: String) -> Unit,
    onClearAllMemories: () -> Unit
) {
    val colors = GeminiTheme.colors
    var recallSlider by remember(memorySettings.maxRecallSnippets) {
        mutableFloatStateOf(memorySettings.normalizedMaxRecallSnippets.toFloat())
    }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<MemoryEntry?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(memorySettings.maxRecallSnippets) {
        recallSlider = memorySettings.normalizedMaxRecallSnippets.toFloat()
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Card 1: Structured Long-Term Memory + Cross-Chat Recall Switches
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
                    text = "跨对话全局记忆",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                Text(
                    text = "由「结构化长期记忆」与「历史对话按需召回」双引擎驱动：长期画像稳定注入系统提示词，相关历史片段在发送前本地检索并附带给模型。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )

                MemoryToggleRow(
                    title = "启用结构化长期记忆",
                    subtitle = "在所有对话中自动注入下方已启用的长期记忆条目",
                    checked = memorySettings.enabled,
                    onCheckedChange = onToggleGlobalMemory
                )

                HorizontalDivider(color = colors.borderSubtle)

                MemoryToggleRow(
                    title = "对话后自动提炼记忆",
                    subtitle = "每轮回复完成后在后台静默提取个人偏好、设备与长期项目，不阻塞聊天",
                    checked = memorySettings.autoExtract,
                    enabled = memorySettings.enabled,
                    onCheckedChange = onToggleAutoExtract
                )

                HorizontalDivider(color = colors.borderSubtle)

                MemoryToggleRow(
                    title = "跨对话历史按需召回",
                    subtitle = "发消息前本地检索其他历史对话，自动把高相关片段作为上下文补充给模型",
                    checked = memorySettings.crossChatRecallEnabled,
                    onCheckedChange = onToggleCrossChatRecall
                )

                if (memorySettings.crossChatRecallEnabled) {
                    HorizontalDivider(color = colors.borderSubtle)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "每次最多召回历史片段",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${recallSlider.roundToInt()} 条",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.accentPrimary
                            )
                        }
                        Slider(
                            value = recallSlider,
                            onValueChange = { raw ->
                                recallSlider = raw.roundToInt().coerceIn(
                                    GlobalMemorySettings.MIN_RECALL_SNIPPETS,
                                    GlobalMemorySettings.MAX_RECALL_SNIPPETS
                                ).toFloat()
                            },
                            onValueChangeFinished = {
                                onMaxRecallSnippetsChange(recallSlider.roundToInt())
                            },
                            valueRange = GlobalMemorySettings.MIN_RECALL_SNIPPETS.toFloat()..
                                GlobalMemorySettings.MAX_RECALL_SNIPPETS.toFloat(),
                            steps = GlobalMemorySettings.MAX_RECALL_SNIPPETS -
                                GlobalMemorySettings.MIN_RECALL_SNIPPETS - 1
                        )
                    }
                }
            }
        }

        // Card 2: Saved Long-Term Memories List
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "已保存的长期记忆 (${memories.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "可随时手动新增、编辑、停用或删除；所有数据仅保存在本地。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = { showAddDialog = true }) {
                        ClaudePlusIcon(
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 1.45.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("添加")
                    }
                }

                if (memories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.bgSurfaceTonal)
                            .padding(vertical = 20.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂无长期记忆。开始对话后会自动提炼，也可以点击右上角手动添加。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                } else {
                    memories.forEachIndexed { index, entry ->
                        if (index > 0) {
                            HorizontalDivider(color = colors.borderSubtle)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.bgSurfaceTonal)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = entry.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (entry.enabled) colors.accentPrimary else colors.textTertiary
                                    )
                                }
                                Text(
                                    text = entry.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (entry.enabled) colors.textPrimary else colors.textTertiary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Switch(
                                    checked = entry.enabled,
                                    onCheckedChange = { onToggleMemoryEntry(entry.id, it) }
                                )
                                Row {
                                    IconButton(
                                        onClick = { editingEntry = entry },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "编辑",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteMemoryEntry(entry.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "删除",
                                            tint = colors.statusDanger,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("清空全部长期记忆", color = colors.statusDanger)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        MemoryEditDialog(
            title = "添加长期记忆",
            initialContent = "",
            initialCategory = MemoryCategory.FACT,
            onDismiss = { showAddDialog = false },
            onConfirm = { content, category ->
                onAddMemory(content, category)
                showAddDialog = false
            }
        )
    }

    editingEntry?.let { entry ->
        MemoryEditDialog(
            title = "编辑长期记忆",
            initialContent = entry.content,
            initialCategory = entry.category,
            onDismiss = { editingEntry = null },
            onConfirm = { content, category ->
                onUpdateMemory(entry.id, content, category)
                editingEntry = null
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空全部长期记忆？") },
            text = { Text("此操作会删除所有已保存的 ${memories.size} 条长期记忆，且不可恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllMemories()
                    }
                ) {
                    Text("确认清空", color = colors.statusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun MemoryToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = GeminiTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) colors.textPrimary else colors.textTertiary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun MemoryEditDialog(
    title: String,
    initialContent: String,
    initialCategory: MemoryCategory,
    onDismiss: () -> Unit,
    onConfirm: (content: String, category: MemoryCategory) -> Unit
) {
    val colors = GeminiTheme.colors
    var text by remember(initialContent) { mutableStateOf(initialContent) }
    var category by remember(initialCategory) { mutableStateOf(initialCategory) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategory.entries.forEach { cat ->
                        val selected = cat == category
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) colors.bgSurfaceActive else colors.bgSurfaceTonal
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.accentPrimary else colors.borderSubtle,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { category = cat }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cat.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (selected) colors.accentPrimary else colors.textPrimary
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("例如：回答技术问题优先给 Kotlin 代码示例") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text.trim(), category) },
                enabled = text.trim().isNotEmpty()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
