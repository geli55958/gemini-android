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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val haptic = LocalHapticFeedback.current

    var longPressedNotebook by remember { mutableStateOf<NotebookSummary?>(null) }
    var longPressedConversation by remember { mutableStateOf<ConversationSummary?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val pillHighlightColor = if (colors.isDark) colors.bgSurfacePressed else Color(0xFFE3E5E8)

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
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Gemini",
                    color = colors.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "搜索",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp)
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
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp)
            ) {
                // 笔记本 section header
                item(key = "section_notebooks") {
                    Text(
                        text = "笔记本",
                        color = colors.textTertiary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(
                            start = 8.dp,
                            end = 8.dp,
                            top = 12.dp,
                            bottom = 4.dp
                        )
                    )
                }

                // + 新建笔记本 row
                item(key = "create_notebook") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .combinedClickable(onClick = onCreateNotebook)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = "新建笔记本",
                            color = colors.textPrimary,
                            fontSize = 16.sp,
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
                            .height(52.dp)
                            .clip(RoundedCornerShape(28.dp))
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
                        Icon(
                            imageVector = Icons.Outlined.AutoStories,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = notebook.title,
                            color = colors.textPrimary,
                            fontSize = 16.sp,
                            fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (notebook.pinned) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Outlined.PushPin,
                                contentDescription = "已固定",
                                tint = colors.textTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // 全部 section header + Filter funnel icon
                item(key = "section_all_chats") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 8.dp,
                                end = 0.dp,
                                top = 20.dp,
                                bottom = 4.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedFilter.label,
                            color = if (selectedFilter == DrawerChatFilter.ALL) {
                                colors.textTertiary
                            } else {
                                colors.accentPrimary
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { showFilterSheet = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FilterList,
                                contentDescription = "筛选对话",
                                tint = if (selectedFilter == DrawerChatFilter.ALL) {
                                    colors.textTertiary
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
                            fontSize = 14.sp,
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
                                .height(52.dp)
                                .clip(RoundedCornerShape(28.dp))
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
                                fontSize = 16.sp,
                                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (conversation.pinned) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Outlined.PushPin,
                                    contentDescription = "已固定",
                                    tint = colors.textTertiary,
                                    modifier = Modifier.size(16.dp)
                                )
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
                        colors = listOf(
                            colors.bgDrawer.copy(alpha = 0f),
                            colors.bgDrawer.copy(alpha = 0.92f),
                            colors.bgDrawer
                        )
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Bottom-left circular elevated Settings button (48dp)
                Surface(
                    onClick = onOpenSettings,
                    shape = CircleShape,
                    color = colors.bgSurfaceElevated,
                    shadowElevation = 4.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "设置",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Bottom-right Gemini Blue (#2B7DE9) elevated pill FAB: ✎ 对话
                Surface(
                    onClick = onNewChat,
                    shape = RoundedCornerShape(24.dp),
                    color = colors.accentFab,
                    contentColor = Color.White,
                    shadowElevation = 4.dp,
                    modifier = Modifier.height(48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "对话",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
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
