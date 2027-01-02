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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.NotebookNote
import com.geminidesktop.android.domain.model.NotebookNoteOrigin
import com.geminidesktop.android.ui.common.AppBrandMark
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.markdown.MarkdownRenderer
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.delay

/**
 * Notebook `笔记` tab:
 * - Note list + `+ 新建笔记` button
 * - Inline/full auto-saving Markdown Note Editor (`title`, `content`, preview toggle via [MarkdownRenderer])
 * - Origin badge (`手动` / `AI 回复`)
 * - `↗ 转为来源` / `同步更新到来源` round-trip button (showing `已同步为来源` badge when `promotedSourceId != null`)
 * - Delete (with confirmation) & Share `.md` button.
 */
@Composable
fun NotesTab(
    notes: List<NotebookNote>,
    onCreateNote: () -> Unit,
    onUpdateNote: (noteId: String, title: String, content: String) -> Unit,
    onDeleteNote: (noteId: String) -> Unit,
    onPromoteNoteToSource: (noteId: String) -> Unit,
    onShareNoteMarkdown: (NotebookNote) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    var selectedNoteId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteNote by remember { mutableStateOf<NotebookNote?>(null) }

    val selectedNote = remember(notes, selectedNoteId) {
        notes.firstOrNull { it.id == selectedNoteId }
    }

    if (selectedNote != null) {
        NoteEditorView(
            note = selectedNote,
            onBack = { selectedNoteId = null },
            onAutoSave = { title, content ->
                onUpdateNote(selectedNote.id, title, content)
            },
            onPromoteToSource = { onPromoteNoteToSource(selectedNote.id) },
            onShareMarkdown = { onShareNoteMarkdown(selectedNote) },
            onDeleteRequest = { pendingDeleteNote = selectedNote },
            modifier = modifier
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(colors.bgCanvas)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "共 ${notes.size} 条笔记",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )

                FilledTonalButton(
                    onClick = onCreateNote,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.bgSurfaceActive,
                        contentColor = colors.accentPrimary
                    )
                ) {
                    ClaudePlusIcon(
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 1.5.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "新建笔记",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            HorizontalDivider(color = colors.borderSubtle)

            if (notes.isEmpty()) {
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
                            imageVector = Icons.Rounded.NoteAlt,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "还没有笔记",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "新建 Markdown 笔记，或将对话中的 AI 回复一键保存为笔记",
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
                    items(items = notes, key = { it.id }) { note ->
                        NoteListCard(
                            note = note,
                            onClick = { selectedNoteId = note.id },
                            onPromoteClick = { onPromoteNoteToSource(note.id) },
                            onShareClick = { onShareNoteMarkdown(note) },
                            onDeleteClick = { pendingDeleteNote = note }
                        )
                    }
                }
            }
        }
    }

    pendingDeleteNote?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteNote = null },
            containerColor = colors.bgSurface,
            title = { Text(text = "删除笔记", color = colors.textPrimary) },
            text = {
                Text(
                    text = "确定要删除笔记「${target.title.ifBlank { "未命名笔记" }}」吗？此操作无法撤销。",
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (selectedNoteId == target.id) {
                            selectedNoteId = null
                        }
                        onDeleteNote(target.id)
                        pendingDeleteNote = null
                    }
                ) {
                    Text(text = "删除", color = colors.statusDanger, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteNote = null }) {
                    Text(text = "取消", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun NoteListCard(
    note: NotebookNote,
    onClick: () -> Unit,
    onPromoteClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val colors = GeminiTheme.colors
    val isPromoted = note.promotedSourceId != null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = colors.bgSurface,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NoteOriginBadge(origin = note.origin)
                if (isPromoted) {
                    PromotedSourceBadge()
                }
            }

            Text(
                text = note.title.ifBlank { "未命名笔记" },
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (note.content.isNotBlank()) {
                Text(
                    text = note.content.trim(),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onPromoteClick),
                    shape = RoundedCornerShape(10.dp),
                    color = colors.bgSurfaceActive
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPromoted) Icons.Rounded.Sync else Icons.Rounded.NorthEast,
                            contentDescription = null,
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isPromoted) "同步更新到来源" else "↗ 转为来源",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.accentPrimary
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onShareClick,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "分享 Markdown",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除笔记",
                            tint = colors.textTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteEditorView(
    note: NotebookNote,
    onBack: () -> Unit,
    onAutoSave: (title: String, content: String) -> Unit,
    onPromoteToSource: () -> Unit,
    onShareMarkdown: () -> Unit,
    onDeleteRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    var draftTitle by remember(note.id) { mutableStateOf(note.title) }
    var draftContent by remember(note.id) { mutableStateOf(note.content) }
    var isPreviewMode by remember(note.id) { mutableStateOf(false) }

    // Debounced auto-save whenever title or content changes
    LaunchedEffect(note.id, draftTitle, draftContent) {
        if (draftTitle != note.title || draftContent != note.content) {
            delay(400)
            onAutoSave(draftTitle, draftContent)
        }
    }

    val isPromoted = note.promotedSourceId != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
    ) {
        // Editor top toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (draftTitle != note.title || draftContent != note.content) {
                        onAutoSave(draftTitle, draftContent)
                    }
                    onBack()
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回笔记列表",
                    tint = colors.textPrimary
                )
            }

            // Edit / Preview toggle pill
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { isPreviewMode = !isPreviewMode },
                shape = RoundedCornerShape(16.dp),
                color = colors.bgSurfaceTonal
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isPreviewMode) Icons.Rounded.Edit else Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isPreviewMode) "编辑" else "预览",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Round-trip Promote / Sync button
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        if (draftTitle != note.title || draftContent != note.content) {
                            onAutoSave(draftTitle, draftContent)
                        }
                        onPromoteToSource()
                    },
                shape = RoundedCornerShape(16.dp),
                color = colors.bgSurfaceActive
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isPromoted) Icons.Rounded.Sync else Icons.Rounded.NorthEast,
                        contentDescription = null,
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isPromoted) "同步更新到来源" else "↗ 转为来源",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.accentPrimary
                    )
                }
            }

            IconButton(onClick = onShareMarkdown) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = "分享 .md",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(onClick = onDeleteRequest) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除笔记",
                    tint = colors.textTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // Badges row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NoteOriginBadge(origin = note.origin)
            if (isPromoted) {
                PromotedSourceBadge()
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "自动保存",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary
            )
        }

        if (isPreviewMode) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = draftTitle.ifBlank { "未命名笔记" },
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )
                HorizontalDivider(color = colors.borderSubtle)
                MarkdownRenderer(
                    markdown = draftContent.ifBlank { "*暂无内容*" }
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (draftTitle.isEmpty()) {
                        Text(
                            text = "笔记标题",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textTertiary
                        )
                    }
                    BasicTextField(
                        value = draftTitle,
                        onValueChange = { draftTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        ),
                        cursorBrush = SolidColor(colors.accentPrimary),
                        singleLine = true
                    )
                }

                HorizontalDivider(color = colors.borderSubtle)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                ) {
                    if (draftContent.isEmpty()) {
                        Text(
                            text = "使用 Markdown 记录想法、摘录或总结...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textTertiary
                        )
                    }
                    BasicTextField(
                        value = draftContent,
                        onValueChange = { draftContent = it },
                        modifier = Modifier.fillMaxSize(),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            lineHeight = 24.sp,
                            color = colors.textPrimary
                        ),
                        cursorBrush = SolidColor(colors.accentPrimary)
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteOriginBadge(origin: NotebookNoteOrigin) {
    val colors = GeminiTheme.colors
    val isAi = origin == NotebookNoteOrigin.AI_REPLY
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (isAi) colors.bgSurfaceActive else colors.bgSurfaceTonal
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (isAi) {
                AppBrandMark(
                    size = 12.dp,
                    tint = colors.accentPrimary
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(11.dp)
                )
            }
            Text(
                text = if (isAi) "AI 回复" else "手动",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = if (isAi) colors.accentPrimary else colors.textSecondary
            )
        }
    }
}

@Composable
private fun PromotedSourceBadge() {
    val colors = GeminiTheme.colors
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = colors.statusSuccess.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircleOutline,
                contentDescription = null,
                tint = colors.statusSuccess,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = "已同步为来源",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                color = colors.statusSuccess
            )
        }
    }
}
