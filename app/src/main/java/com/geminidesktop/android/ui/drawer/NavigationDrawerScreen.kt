package com.geminidesktop.android.ui.drawer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.ConversationSummary
import com.geminidesktop.android.domain.model.NotebookSummary
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.common.GeminiComposeIcon
import com.geminidesktop.android.ui.common.GeminiFunnelIcon
import com.geminidesktop.android.ui.common.GeminiNotebookIcon
import com.geminidesktop.android.ui.common.GeminiPinIcon
import com.geminidesktop.android.ui.theme.GeminiTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NavigationDrawerScreen(
    notebooks: List<NotebookSummary>,
    conversations: List<ConversationSummary>,
    activeNotebookId: String? = null,
    activeConversationId: String? = null,
    selectedFilter: DrawerChatFilter = DrawerChatFilter.ALL,
    onFilterChange: (DrawerChatFilter) -> Unit = {},
    onOpenSearch: () -> Unit,
    onClose: () -> Unit,
    onCreateNotebook: () -> Unit,
    onOpenNotebook: (NotebookSummary) -> Unit,
    onTogglePinNotebook: (NotebookSummary) -> Unit,
    onRenameNotebook: (NotebookSummary) -> Unit,
    onDeleteNotebook: (NotebookSummary) -> Unit,
    onSelectConversation: (ConversationSummary) -> Unit,
    onShareConversation: (ConversationSummary) -> Unit,
    onTogglePinConversation: (ConversationSummary) -> Unit,
    onRenameConversation: (ConversationSummary) -> Unit,
    onAddConversationToNotebook: (ConversationSummary) -> Unit,
    onDeleteConversation: (ConversationSummary) -> Unit,
    onOpenSettings: () -> Unit,
    onNewChat: () -> Unit,
    hasUpdateBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val haptic = LocalHapticFeedback.current

    var longPressedNotebook by remember { mutableStateOf<NotebookSummary?>(null) }
    var longPressedConversation by remember { mutableStateOf<ConversationSummary?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val pillHighlightColor = colors.bgSurfacePressed

    val sortedNotebooks = remember(notebooks) {
        notebooks.sortedWith(
            compareByDescending<NotebookSummary> { it.pinned }
                .thenByDescending { it.updatedAt }
        )
    }

    val filteredConversations = remember(conversations, selectedFilter) {
        conversations
            .filter { conv ->
                when (selectedFilter) {
                    DrawerChatFilter.ALL -> true
                    DrawerChatFilter.PINNED -> conv.pinned
                    DrawerChatFilter.WITH_FILES -> conv.hasAttachments
                    DrawerChatFilter.STANDALONE -> conv.notebookId == null
                }
            }
            .sortedWith(
                compareByDescending<ConversationSummary> { it.pinned }
                    .thenByDescending { it.updatedAt }
            )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgDrawer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top header: Gemini wordmark on left, Search + Close on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(start = 24.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Gemini",
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = GeminiTheme.bodyFontFamily,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "搜索",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(23.dp)
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "关闭抽屉",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 112.dp)
            ) {
                // 笔记本 section header
                item(key = "section_notebooks") {
                    Text(
                        text = "笔记本",
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = GeminiTheme.bodyFontFamily,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = Modifier.padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 14.dp,
                            bottom = 6.dp
                        )
                    )
                }

                // + 新建笔记本 row
                item(key = "create_notebook") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .combinedClickable(onClick = onCreateNotebook)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            ClaudePlusIcon(
                                tint = colors.textPrimary,
                                modifier = Modifier.size(19.dp),
                                strokeWidth = 1.55.dp
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = "新建笔记本",
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = GeminiTheme.bodyFontFamily,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Notebook list items
                items(items = sortedNotebooks, key = { "nb_${it.id}" }) { notebook ->
                    val isLongPressed = longPressedNotebook?.id == notebook.id
                    val isActive = activeNotebookId == notebook.id
                    val rowBg = when {
                        isLongPressed -> pillHighlightColor
                        isActive -> colors.bgSurfaceActive
                        else -> Color.Transparent
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(rowBg)
                            .combinedClickable(
                                onClick = { onOpenNotebook(notebook) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    longPressedNotebook = notebook
                                }
                            )
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GeminiNotebookIcon(
                                tint = colors.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = notebook.title,
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = GeminiTheme.bodyFontFamily,
                                fontSize = 15.5.sp,
                                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (notebook.pinned) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.size(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                GeminiPinIcon(
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 全部 section header + Filter funnel icon
                item(key = "section_all_chats") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 12.dp,
                                end = 4.dp,
                                top = 24.dp,
                                bottom = 6.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedFilter.label,
                            color = if (selectedFilter == DrawerChatFilter.ALL) {
                                colors.textSecondary
                            } else {
                                colors.accentPrimary
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = GeminiTheme.bodyFontFamily,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { showFilterSheet = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            GeminiFunnelIcon(
                                tint = if (selectedFilter == DrawerChatFilter.ALL) {
                                    colors.textSecondary
                                } else {
                                    colors.accentPrimary
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (filteredConversations.isEmpty()) {
                    item(key = "empty_chats") {
                        Text(
                            text = if (selectedFilter == DrawerChatFilter.ALL) {
                                "暂无历史对话"
                            } else {
                                "当前筛选条件下暂无对话"
                            },
                            color = colors.textTertiary,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = GeminiTheme.bodyFontFamily,
                                fontSize = 14.sp
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                        )
                    }
                } else {
                    items(items = filteredConversations, key = { "chat_${it.id}" }) { conversation ->
                        val isLongPressed = longPressedConversation?.id == conversation.id
                        val isActive = activeConversationId == conversation.id
                        val rowBg = when {
                            isLongPressed -> pillHighlightColor
                            isActive -> colors.bgSurfaceActive
                            else -> Color.Transparent
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(rowBg)
                                .combinedClickable(
                                    onClick = { onSelectConversation(conversation) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        longPressedConversation = conversation
                                    }
                                )
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = conversation.title.ifBlank { "新对话" },
                                color = colors.textPrimary,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = GeminiTheme.bodyFontFamily,
                                    fontSize = 15.5.sp,
                                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (conversation.pinned) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    GeminiPinIcon(
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom vertical fade scrim + floating action controls
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to colors.bgDrawer.copy(alpha = 0f),
                            0.35f to colors.bgDrawer.copy(alpha = 0.72f),
                            0.72f to colors.bgDrawer.copy(alpha = 0.96f),
                            1.0f to colors.bgDrawer
                        )
                    )
                )
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 36.dp, bottom = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Bottom-left circular elevated Settings button (48dp)
                Box(modifier = Modifier.size(48.dp)) {
                    Surface(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        color = colors.bgFloatingPill,
                        shadowElevation = 5.dp,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "设置",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    if (hasUpdateBadge) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 4.dp, end = 4.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(colors.statusDanger)
                        )
                    }
                }

                // Bottom-right accent elevated pill FAB: compose + 对话
                Surface(
                    onClick = onNewChat,
                    shape = RoundedCornerShape(24.dp),
                    color = colors.accentFab,
                    contentColor = colors.accentFg,
                    shadowElevation = 4.dp,
                    modifier = Modifier.height(48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GeminiComposeIcon(
                            tint = colors.accentFg,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "对话",
                            color = colors.accentFg,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = GeminiTheme.bodyFontFamily,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }
            }
        }
    }

    longPressedNotebook?.let { notebook ->
        NotebookActionSheet(
            notebook = notebook,
            onOpenNotebook = onOpenNotebook,
            onTogglePin = onTogglePinNotebook,
            onRename = onRenameNotebook,
            onDelete = onDeleteNotebook,
            onDismiss = { longPressedNotebook = null }
        )
    }

    longPressedConversation?.let { conversation ->
        ChatActionSheet(
            conversation = conversation,
            onShare = onShareConversation,
            onTogglePin = onTogglePinConversation,
            onRename = onRenameConversation,
            onAddToNotebook = onAddConversationToNotebook,
            onDelete = onDeleteConversation,
            onDismiss = { longPressedConversation = null }
        )
    }

    if (showFilterSheet) {
        FilterBottomSheet(
            selectedFilter = selectedFilter,
            onSelectFilter = onFilterChange,
            onDismiss = { showFilterSheet = false }
        )
    }
}
