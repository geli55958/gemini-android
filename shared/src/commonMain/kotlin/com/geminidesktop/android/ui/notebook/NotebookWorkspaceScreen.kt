package com.geminidesktop.android.ui.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.ConversationSummary
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.NotebookInstructionPreset
import com.geminidesktop.android.domain.model.NotebookNote
import com.geminidesktop.android.domain.model.NotebookSource
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.launch

/**
 * Adaptive 3-Tab Mobile / 3-Column Tablet Notebook Workspace (`来源` | `对话` | `笔记`):
 * - Top bar (`statusBarsPadding()`): Back (`←`), Notebook icon + title (tap to open Instructions sheet),
 *   strict-grounding indicator, Export (`.md` / `.zip` share) & Instructions (`⚙️`) buttons.
 * - Phone layout (`maxWidth < 840.dp`): Material 3 [PrimaryTabRow] (`来源 (N)` | `对话` | `笔记 (M)`)
 *   synced with [HorizontalPager].
 * - Tablet / Foldable layout (`maxWidth >= 840.dp`): 3-column horizontal split
 *   (`SourcesTab` | `NotebookChatTab` | `NotesTab`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookWorkspaceScreen(
    notebook: Notebook,
    conversations: List<ConversationSummary>,
    activeConversationId: String?,
    messages: List<Message>,
    composerText: String,
    onComposerTextChange: (String) -> Unit,
    onBack: () -> Unit,
    onAddFileSource: () -> Unit,
    onAddTextSource: (title: String, text: String) -> Unit,
    onToggleSource: (sourceId: String, enabled: Boolean) -> Unit,
    onDeleteSource: (sourceId: String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttachClick: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onNewConversation: () -> Unit,
    onSaveReplyToNote: (messageId: String, content: String) -> Unit,
    onCreateNote: () -> Unit,
    onUpdateNote: (noteId: String, title: String, content: String) -> Unit,
    onDeleteNote: (noteId: String) -> Unit,
    onPromoteNoteToSource: (noteId: String) -> Unit,
    onShareNoteMarkdown: (NotebookNote) -> Unit,
    onUpdateInstructions: (
        title: String,
        preset: NotebookInstructionPreset,
        instructions: String,
        strictGrounding: Boolean
    ) -> Unit,
    onExportMarkdown: () -> Unit,
    onExportZip: () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: Int = 1,
    streamPhase: StreamPhase = StreamPhase.IDLE,
    streamingMessageId: String? = null,
    activeErrorMessage: String? = null,
    activeErrorStatusCode: Int? = null,
    canSend: Boolean = composerText.isNotBlank(),
    onEditUserMessage: ((messageId: String, newContent: String) -> Unit)? = null,
    onSwitchVersion: ((messageId: String, versionIndex: Int) -> Unit)? = null,
    onAttachmentClick: ((Attachment) -> Unit)? = null,
    onCopyAssistant: ((String) -> Unit)? = null,
    onRegenerateAssistant: ((messageId: String) -> Unit)? = null,
    onShareAssistant: ((String) -> Unit)? = null,
    onRetryError: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    attachmentStrip: (@Composable () -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val coroutineScope = rememberCoroutineScope()

    var showInstructionsSheet by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var previewSource by remember { mutableStateOf<NotebookSource?>(null) }
    var previewCitationIndex by remember { mutableStateOf<Int?>(null) }
    var highlightedSourceId by remember { mutableStateOf<String?>(null) }

    val enabledSources = remember(notebook.sources) {
        notebook.sources.filter { it.enabled }
    }

    val handleCitationClick: (Int) -> Unit = { oneBasedIndex ->
        val cited = enabledSources.getOrNull(oneBasedIndex - 1)
        if (cited != null) {
            highlightedSourceId = cited.id
            previewCitationIndex = oneBasedIndex
            previewSource = cited
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = colors.textPrimary
                )
            }

            // Notebook icon + title (tap to open Instructions sheet)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showInstructionsSheet = true }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Book,
                    contentDescription = null,
                    tint = colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = notebook.title.ifBlank { "未命名笔记本" },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (notebook.strictGrounding) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.bgSurfaceActive
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = "严格溯源已开启",
                            tint = colors.accentPrimary,
                            modifier = Modifier
                                .padding(horizontal = 5.dp, vertical = 3.dp)
                                .size(13.dp)
                        )
                    }
                }
            }

            // Export (.md / .zip) menu button
            Box {
                IconButton(onClick = { showExportMenu = true }) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = "导出笔记本",
                        tint = colors.textPrimary
                    )
                }
                DropdownMenu(
                    expanded = showExportMenu,
                    onDismissRequest = { showExportMenu = false },
                    containerColor = colors.bgSurfaceElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("导出为 Markdown (.md)", color = colors.textPrimary) },
                        onClick = {
                            showExportMenu = false
                            onExportMarkdown()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("导出完整归档 (.zip)", color = colors.textPrimary) },
                        onClick = {
                            showExportMenu = false
                            onExportZip()
                        }
                    )
                }
            }

            // Instructions (⚙️) button
            IconButton(onClick = { showInstructionsSheet = true }) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "笔记本指令与设置",
                    tint = colors.textPrimary
                )
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // Adaptive Body: Phone (<840dp) 3-Tab Pager vs Tablet (>=840dp) 3-Column Split
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (maxWidth >= 840.dp) {
                Row(modifier = Modifier.fillMaxSize()) {
                    SourcesTab(
                        sources = notebook.sources,
                        highlightedSourceId = highlightedSourceId,
                        onAddFileClick = onAddFileSource,
                        onAddTextSource = onAddTextSource,
                        onToggleSource = onToggleSource,
                        onPreviewSource = { src ->
                            previewCitationIndex = null
                            previewSource = src
                        },
                        onDeleteSource = onDeleteSource,
                        modifier = Modifier
                            .width(300.dp)
                            .fillMaxHeight()
                    )

                    VerticalDivider(color = colors.borderSubtle)

                    NotebookChatTab(
                        notebook = notebook,
                        conversations = conversations,
                        activeConversationId = activeConversationId,
                        messages = messages,
                        composerText = composerText,
                        onComposerTextChange = onComposerTextChange,
                        onSend = onSend,
                        onStop = onStop,
                        onAttachClick = onAttachClick,
                        onSelectConversation = onSelectConversation,
                        onNewConversation = onNewConversation,
                        onJumpToSourcesTab = { /* Already visible in 3-column split */ },
                        onCitationClick = handleCitationClick,
                        onSaveReplyToNote = onSaveReplyToNote,
                        streamPhase = streamPhase,
                        streamingMessageId = streamingMessageId,
                        activeErrorMessage = activeErrorMessage,
                        activeErrorStatusCode = activeErrorStatusCode,
                        canSend = canSend,
                        onEditUserMessage = onEditUserMessage,
                        onSwitchVersion = onSwitchVersion,
                        onAttachmentClick = onAttachmentClick,
                        onCopyAssistant = onCopyAssistant,
                        onRegenerateAssistant = onRegenerateAssistant,
                        onShareAssistant = onShareAssistant,
                        onRetryError = onRetryError,
                        onOpenSettings = onOpenSettings,
                        attachmentStrip = attachmentStrip,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    VerticalDivider(color = colors.borderSubtle)

                    NotesTab(
                        notes = notebook.notes,
                        onCreateNote = onCreateNote,
                        onUpdateNote = onUpdateNote,
                        onDeleteNote = onDeleteNote,
                        onPromoteNoteToSource = onPromoteNoteToSource,
                        onShareNoteMarkdown = onShareNoteMarkdown,
                        modifier = Modifier
                            .width(320.dp)
                            .fillMaxHeight()
                    )
                }
            } else {
                val pagerState = rememberPagerState(
                    initialPage = initialTab.coerceIn(0, 2),
                    pageCount = { 3 }
                )
                val tabTitles = listOf(
                    "来源 (${notebook.sources.size})",
                    "对话",
                    "笔记 (${notebook.notes.size})"
                )

                Column(modifier = Modifier.fillMaxSize()) {
                    PrimaryTabRow(
                        selectedTabIndex = pagerState.currentPage,
                        containerColor = colors.bgCanvas,
                        contentColor = colors.accentPrimary,
                        divider = { HorizontalDivider(color = colors.borderSubtle) }
                    ) {
                        tabTitles.forEachIndexed { index, title ->
                            Tab(
                                selected = pagerState.currentPage == index,
                                onClick = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(index)
                                    }
                                },
                                text = {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (pagerState.currentPage == index) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        ),
                                        color = if (pagerState.currentPage == index) {
                                            colors.accentPrimary
                                        } else {
                                            colors.textSecondary
                                        }
                                    )
                                }
                            )
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) { page ->
                        when (page) {
                            0 -> SourcesTab(
                                sources = notebook.sources,
                                highlightedSourceId = highlightedSourceId,
                                onAddFileClick = onAddFileSource,
                                onAddTextSource = onAddTextSource,
                                onToggleSource = onToggleSource,
                                onPreviewSource = { src ->
                                    previewCitationIndex = null
                                    previewSource = src
                                },
                                onDeleteSource = onDeleteSource
                            )

                            1 -> NotebookChatTab(
                                notebook = notebook,
                                conversations = conversations,
                                activeConversationId = activeConversationId,
                                messages = messages,
                                composerText = composerText,
                                onComposerTextChange = onComposerTextChange,
                                onSend = onSend,
                                onStop = onStop,
                                onAttachClick = onAttachClick,
                                onSelectConversation = onSelectConversation,
                                onNewConversation = onNewConversation,
                                onJumpToSourcesTab = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(0)
                                    }
                                },
                                onCitationClick = handleCitationClick,
                                onSaveReplyToNote = onSaveReplyToNote,
                                streamPhase = streamPhase,
                                streamingMessageId = streamingMessageId,
                                activeErrorMessage = activeErrorMessage,
                                activeErrorStatusCode = activeErrorStatusCode,
                                canSend = canSend,
                                onEditUserMessage = onEditUserMessage,
                                onSwitchVersion = onSwitchVersion,
                                onAttachmentClick = onAttachmentClick,
                                onCopyAssistant = onCopyAssistant,
                                onRegenerateAssistant = onRegenerateAssistant,
                                onShareAssistant = onShareAssistant,
                                onRetryError = onRetryError,
                                onOpenSettings = onOpenSettings,
                                attachmentStrip = attachmentStrip
                            )

                            else -> NotesTab(
                                notes = notebook.notes,
                                onCreateNote = onCreateNote,
                                onUpdateNote = onUpdateNote,
                                onDeleteNote = onDeleteNote,
                                onPromoteNoteToSource = onPromoteNoteToSource,
                                onShareNoteMarkdown = onShareNoteMarkdown
                            )
                        }
                    }
                }
            }
        }
    }

    // Source Preview Sheet (from SourcesTab tap or `[来源N]` citation tap)
    previewSource?.let { source ->
        SourcePreviewSheet(
            source = source,
            citationIndex = previewCitationIndex,
            onDismiss = {
                previewSource = null
                previewCitationIndex = null
            }
        )
    }

    // Notebook Instructions & Strict Grounding Sheet
    if (showInstructionsSheet) {
        NotebookInstructionsSheet(
            notebook = notebook,
            onDismiss = { showInstructionsSheet = false },
            onSave = { title, preset, instructions, strictGrounding ->
                onUpdateInstructions(title, preset, instructions, strictGrounding)
                showInstructionsSheet = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotebookInstructionsSheet(
    notebook: Notebook,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        preset: NotebookInstructionPreset,
        instructions: String,
        strictGrounding: Boolean
    ) -> Unit
) {
    val colors = GeminiTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(notebook.id) { mutableStateOf(notebook.title) }
    var preset by remember(notebook.id) { mutableStateOf(notebook.instructionPreset) }
    var instructions by remember(notebook.id) { mutableStateOf(notebook.instructions) }
    var strictGrounding by remember(notebook.id) { mutableStateOf(notebook.strictGrounding) }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "笔记本指令与设置",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("笔记本名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "角色预设",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val presets = listOf(
                        NotebookInstructionPreset.DEFAULT to "默认",
                        NotebookInstructionPreset.TUTOR to "导师",
                        NotebookInstructionPreset.REVIEWER to "审稿人",
                        NotebookInstructionPreset.CUSTOM to "自定义"
                    )
                    presets.forEach { (item, label) ->
                        FilterChip(
                            selected = preset == item,
                            onClick = { preset = item },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = instructions,
                onValueChange = { instructions = it },
                label = { Text("自定义系统指令（可选）") },
                placeholder = { Text("例如：回答时优先使用中文，并分点总结...") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.bgSurfaceTonal,
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "严格溯源模式",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "仅依据已启用的来源作答并强制标注 [来源N]",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = strictGrounding,
                        onCheckedChange = { strictGrounding = it }
                    )
                }
            }

            Button(
                onClick = {
                    onSave(
                        title.trim().ifBlank { notebook.title },
                        preset,
                        instructions.trim(),
                        strictGrounding
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentPrimary)
            ) {
                Text("保存设置")
            }
        }
    }
}
