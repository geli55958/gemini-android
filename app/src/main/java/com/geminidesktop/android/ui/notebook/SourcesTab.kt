package com.geminidesktop.android.ui.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.NotebookSource
import com.geminidesktop.android.domain.model.NotebookSourceOrigin
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Notebook `来源` tab:
 * - Header actions: `+ 添加文件` & `+ 添加文本来源` (opens [AddTextSourceDialog])
 * - Active source count & estimated token summary
 * - Source cards with checkbox toggle, origin badge (`文件`/`文本`/`笔记`), char/token estimate,
 *   tap-to-preview, and delete with confirmation dialog.
 */
@Composable
fun SourcesTab(
    sources: List<NotebookSource>,
    onAddFileClick: () -> Unit,
    onAddTextSource: (title: String, text: String) -> Unit,
    onToggleSource: (sourceId: String, enabled: Boolean) -> Unit,
    onPreviewSource: (NotebookSource) -> Unit,
    onDeleteSource: (sourceId: String) -> Unit,
    modifier: Modifier = Modifier,
    highlightedSourceId: String? = null
) {
    val colors = GeminiTheme.colors
    var showAddTextDialog by remember { mutableStateOf(false) }
    var pendingDeleteSource by remember { mutableStateOf<NotebookSource?>(null) }

    val enabledCount = remember(sources) { sources.count { it.enabled } }
    val enabledTokens = remember(sources) { sources.filter { it.enabled }.sumOf { it.estimatedTokens } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
    ) {
        // Header actions & summary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onAddFileClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.bgSurfaceActive,
                        contentColor = colors.accentPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "添加文件",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = { showAddTextDialog = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, colors.borderDefault),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.textPrimary
                    )
                ) {
                    ClaudePlusIcon(
                        tint = colors.textPrimary,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 1.5.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "添加文本来源",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "已启用 $enabledCount / ${sources.size} 个来源",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
                if (enabledTokens > 0) {
                    Text(
                        text = "约 ${formatCompactNumber(enabledTokens)} tokens",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary
                    )
                }
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        if (sources.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "还没有添加来源",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "添加文档、代码或文本片段，让 AI 基于您的资料精准回答",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = sources, key = { it.id }) { source ->
                    SourceItemCard(
                        source = source,
                        isHighlighted = source.id == highlightedSourceId,
                        onToggle = { enabled -> onToggleSource(source.id, enabled) },
                        onClick = { onPreviewSource(source) },
                        onDeleteClick = { pendingDeleteSource = source }
                    )
                }
            }
        }
    }

    if (showAddTextDialog) {
        AddTextSourceDialog(
            onDismiss = { showAddTextDialog = false },
            onConfirm = { title, text ->
                onAddTextSource(title, text)
                showAddTextDialog = false
            }
        )
    }

    pendingDeleteSource?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSource = null },
            title = { Text(text = "删除来源", color = colors.textPrimary) },
            text = {
                Text(
                    text = "确定要删除来源「${target.title}」吗？此操作无法撤销。",
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSource(target.id)
                        pendingDeleteSource = null
                    }
                ) {
                    Text(text = "删除", color = colors.statusDanger, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSource = null }) {
                    Text(text = "取消", color = colors.textSecondary)
                }
            },
            containerColor = colors.bgSurface
        )
    }
}

@Composable
private fun SourceItemCard(
    source: NotebookSource,
    isHighlighted: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val colors = GeminiTheme.colors
    val borderColor = if (isHighlighted) colors.accentPrimary else colors.borderSubtle
    val borderWidth = if (isHighlighted) 1.5.dp else 1.dp

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (isHighlighted) colors.bgSurfaceActive.copy(alpha = 0.45f) else colors.bgSurface,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = source.enabled,
                onCheckedChange = onToggle,
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.accentPrimary,
                    uncheckedColor = colors.textTertiary
                )
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = source.title.ifBlank { "未命名来源" },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp
                    ),
                    color = if (source.enabled) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SourceOriginBadge(origin = source.origin)

                    Text(
                        text = "${formatCompactNumber(source.charCount)} 字 · ~${formatCompactNumber(source.estimatedTokens)} tok",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    when (source.parseStatus) {
                        AttachmentExtractionStatus.PENDING -> Text(
                            text = "解析中",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.statusWarning
                        )
                        AttachmentExtractionStatus.ERROR -> Text(
                            text = "解析失败",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.statusDanger
                        )
                        AttachmentExtractionStatus.TRUNCATED -> Text(
                            text = "已截断",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.statusWarning
                        )
                        else -> Unit
                    }
                }
            }

            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除来源",
                    tint = colors.textTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun SourceOriginBadge(origin: NotebookSourceOrigin) {
    val colors = GeminiTheme.colors
    val (label, icon) = when (origin) {
        NotebookSourceOrigin.FILE -> "文件" to Icons.Rounded.Description
        NotebookSourceOrigin.TEXT -> "文本" to Icons.Rounded.TextSnippet
        NotebookSourceOrigin.NOTE -> "笔记" to Icons.Rounded.NoteAlt
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = colors.bgSurfaceTonal
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = colors.textSecondary
            )
        }
    }
}

@Composable
fun AddTextSourceDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, text: String) -> Unit
) {
    val colors = GeminiTheme.colors
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        title = {
            Text(
                text = "添加文本来源",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("文本内容") },
                    placeholder = { Text("粘贴文章、笔记或参考资料...") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "${text.length} 字 · 约 ${(text.length / 2).coerceAtLeast(if (text.isBlank()) 0 else 1)} tokens",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedText = text.trim()
                    if (trimmedText.isNotEmpty()) {
                        val resolvedTitle = title.trim().ifBlank {
                            trimmedText.lineSequence().firstOrNull()?.take(24)?.trim().orEmpty()
                                .ifBlank { "文本来源" }
                        }
                        onConfirm(resolvedTitle, trimmedText)
                    }
                },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentPrimary)
            ) {
                Text("添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.textSecondary)
            }
        }
    )
}

/**
 * Preview sheet for inspecting a [NotebookSource] (triggered from SourcesTab or `[来源N]` citation).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcePreviewSheet(
    source: NotebookSource,
    citationIndex: Int? = null,
    onDismiss: () -> Unit
) {
    val colors = GeminiTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val previewBody = remember(source) {
        source.inlineText?.takeIf { it.isNotBlank() }
            ?: source.attachment?.extractedTextPreview?.takeIf { it.isNotBlank() }
            ?: "暂无可预览的提取文本内容。"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (citationIndex != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colors.bgSurfaceActive
                            ) {
                                Text(
                                    text = "来源 $citationIndex",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.accentPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        SourceOriginBadge(origin = source.origin)
                    }
                    Text(
                        text = source.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatCompactNumber(source.charCount)} 字 · ~${formatCompactNumber(source.estimatedTokens)} tokens",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary
                    )
                }

                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(previewBody)) }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "复制文本",
                        tint = colors.textSecondary
                    )
                }
            }

            HorizontalDivider(color = colors.borderSubtle)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.bgSurfaceTonal)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = previewBody,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = colors.textPrimary
                )
            }
        }
    }
}

internal fun formatCompactNumber(value: Int): String = when {
    value >= 10_000 -> String.format("%.1f万", value / 10_000.0)
    value >= 1_000 -> String.format("%.1fk", value / 1_000.0)
    else -> value.toString()
}
