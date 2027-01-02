package com.geminidesktop.android.ui.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.NotebookSummary
import com.geminidesktop.android.ui.common.ClaudePlusIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToNotebookSheet(
    notebooks: List<NotebookSummary>,
    initialTitle: String,
    content: String,
    initialNotebookId: String? = null,
    onDismiss: () -> Unit,
    onSave: (notebookId: String, noteTitle: String, content: String) -> Unit,
    onQuickCreateAndSave: (notebookTitle: String, noteTitle: String, content: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var noteTitle by rememberSaveable {
        mutableStateOf(
            initialTitle.trim().ifEmpty { deriveDefaultNoteTitle(content) }
        )
    }
    var selectedNotebookId by rememberSaveable {
        mutableStateOf(initialNotebookId ?: notebooks.firstOrNull()?.id.orEmpty())
    }
    var creatingNewNotebook by rememberSaveable {
        mutableStateOf(notebooks.isEmpty())
    }
    var newNotebookTitle by rememberSaveable { mutableStateOf("") }

    val canConfirm = noteTitle.trim().isNotEmpty() && if (creatingNewNotebook) {
        newNotebookTitle.trim().isNotEmpty()
    } else {
        selectedNotebookId.isNotBlank()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "保存到笔记",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = noteTitle,
                onValueChange = { noteTitle = it },
                label = { Text("笔记标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "目标笔记本",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (notebooks.isNotEmpty()) {
                    TextButton(
                        onClick = { creatingNewNotebook = !creatingNewNotebook }
                    ) {
                        ClaudePlusIcon(
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 1.45.dp
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(if (creatingNewNotebook) "选择已有笔记本" else "快速新建")
                    }
                }
            }

            if (creatingNewNotebook) {
                OutlinedTextField(
                    value = newNotebookTitle,
                    onValueChange = { newNotebookTitle = it },
                    label = { Text("新笔记本名称") },
                    placeholder = { Text("输入新笔记本标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    notebooks.forEach { nb ->
                        val isSelected = selectedNotebookId == nb.id
                        Surface(
                            onClick = { selectedNotebookId = nb.id },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoStories,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = nb.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${nb.sourceCount} 来源 · ${nb.noteCount} 笔记",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "已选中",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "内容预览",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = content.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                Button(
                    enabled = canConfirm,
                    onClick = {
                        if (creatingNewNotebook) {
                            onQuickCreateAndSave(
                                newNotebookTitle.trim(),
                                noteTitle.trim(),
                                content
                            )
                        } else {
                            onSave(selectedNotebookId, noteTitle.trim(), content)
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存")
                }
            }
        }
    }
}

private fun deriveDefaultNoteTitle(content: String): String {
    val firstLine = content.lineSequence()
        .map { it.trim().removePrefix("#").trim() }
        .firstOrNull { it.isNotEmpty() }
        .orEmpty()
    if (firstLine.isEmpty()) return "AI 回复笔记"
    return if (firstLine.length > 32) firstLine.take(32) + "…" else firstLine
}
