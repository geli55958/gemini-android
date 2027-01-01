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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.ConversationSummary
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.ui.chat.ChatThread
import com.geminidesktop.android.ui.chat.FloatingComposer
import com.geminidesktop.android.ui.common.AppBrandMark
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.markdown.MarkdownRenderer
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Notebook `对话` tab:
 * - Top [ActiveSourcesBar] pill (`已启用 X / Y 个来源` + `严格溯源` badge when enabled, tap to jump
 *   to `来源` tab) + multi-chat selector pill (`对话 1 ∨` + `+ 新对话`).
 * - Scoped streaming chat using [ChatThread] + [MarkdownRenderer] with clickable `[来源N]` citations.
 * - [FloatingComposer] at bottom + `保存到笔记` action on every AI reply.
 */
@Composable
fun NotebookChatTab(
    notebook: Notebook,
    conversations: List<ConversationSummary>,
    activeConversationId: String?,
    messages: List<Message>,
    composerText: String,
    onComposerTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttachClick: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onNewConversation: () -> Unit,
    onJumpToSourcesTab: () -> Unit,
    onCitationClick: (Int) -> Unit,
    onSaveReplyToNote: (messageId: String, content: String) -> Unit,
    modifier: Modifier = Modifier,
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
    val isStreaming = streamPhase == StreamPhase.CONNECTING ||
        streamPhase == StreamPhase.UPLOADING ||
        streamPhase == StreamPhase.THINKING ||
        streamPhase == StreamPhase.STREAMING

    val enabledSourceCount = remember(notebook.sources) { notebook.sources.count { it.enabled } }
    val totalSourceCount = notebook.sources.size

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
    ) {
        ActiveSourcesBar(
            enabledCount = enabledSourceCount,
            totalCount = totalSourceCount,
            strictGrounding = notebook.strictGrounding,
            conversations = conversations,
            activeConversationId = activeConversationId,
            onSourcesClick = onJumpToSourcesTab,
            onSelectConversation = onSelectConversation,
            onNewConversation = onNewConversation
        )

        HorizontalDivider(color = colors.borderSubtle)

        val density = LocalDensity.current
        var floatingComposerHeightPx by remember { mutableIntStateOf(0) }
        val floatingComposerHeightDp = with(density) { floatingComposerHeightPx.toDp() }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (messages.isEmpty()) {
                NotebookChatEmptyState(
                    notebookTitle = notebook.title,
                    enabledSourceCount = enabledSourceCount,
                    onQuickPrompt = { prompt ->
                        onComposerTextChange(prompt)
                    },
                    modifier = Modifier.padding(bottom = floatingComposerHeightDp)
                )
            } else {
                ChatThread(
                    messages = messages,
                    streamPhase = streamPhase,
                    streamingMessageId = streamingMessageId,
                    activeErrorMessage = activeErrorMessage,
                    activeErrorStatusCode = activeErrorStatusCode,
                    onEditUserMessage = onEditUserMessage,
                    onSwitchVersion = onSwitchVersion,
                    onAttachmentClick = onAttachmentClick,
                    onCopyAssistant = onCopyAssistant,
                    onRegenerateAssistant = onRegenerateAssistant,
                    onShareAssistant = onShareAssistant,
                    onSaveToNotebook = onSaveReplyToNote,
                    onRetryError = onRetryError,
                    onOpenSettings = onOpenSettings,
                    contentPadding = PaddingValues(
                        top = 16.dp,
                        bottom = floatingComposerHeightDp + 24.dp
                    ),
                    markdownContent = { text ->
                        MarkdownRenderer(
                            markdown = text,
                            onCitationClick = onCitationClick
                        )
                    }
                )
            }

            // Soft top edge fade scrim
            if (messages.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to colors.bgCanvas,
                                    0.45f to colors.bgCanvas.copy(alpha = 0.72f),
                                    1.0f to Color.Transparent
                                )
                            )
                        )
                )
            }

            // Complete bottom fade scrim + solid backing behind and below floating composer
            if (messages.isNotEmpty()) {
                val solidBackingHeightDp = (floatingComposerHeightDp - 20.dp).coerceAtLeast(48.dp)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Transparent,
                                        0.42f to colors.bgCanvas.copy(alpha = 0.48f),
                                        0.80f to colors.bgCanvas.copy(alpha = 0.90f),
                                        1.0f to colors.bgCanvas
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(solidBackingHeightDp)
                            .background(colors.bgCanvas)
                    )
                }
            }

            FloatingComposer(
                value = composerText,
                onValueChange = onComposerTextChange,
                onSend = onSend,
                onStop = onStop,
                onAttachClick = onAttachClick,
                isStreaming = isStreaming,
                canSend = canSend,
                placeholder = if (enabledSourceCount > 0) {
                    "基于 $enabledSourceCount 个来源提问..."
                } else {
                    "向当前笔记本提问..."
                },
                attachmentStrip = attachmentStrip,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { size ->
                        floatingComposerHeightPx = size.height
                    }
            )
        }
    }
}

@Composable
private fun ActiveSourcesBar(
    enabledCount: Int,
    totalCount: Int,
    strictGrounding: Boolean,
    conversations: List<ConversationSummary>,
    activeConversationId: String?,
    onSourcesClick: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onNewConversation: () -> Unit
) {
    val colors = GeminiTheme.colors
    var showChatMenu by remember { mutableStateOf(false) }

    val activeIndex = remember(conversations, activeConversationId) {
        conversations.indexOfFirst { it.id == activeConversationId }
    }
    val activeChatLabel = remember(conversations, activeIndex) {
        val active = conversations.getOrNull(activeIndex)
        when {
            active == null -> "对话 1"
            active.title.isNotBlank() && active.title != "新对话" -> active.title
            else -> "对话 ${activeIndex + 1}"
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Active sources pill + optional strict-grounding badge
        Surface(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onSourcesClick),
            shape = RoundedCornerShape(20.dp),
            color = colors.bgSurfaceTonal,
            border = BorderStroke(1.dp, colors.borderSubtle)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryBooks,
                    contentDescription = null,
                    tint = colors.accentPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "已启用 $enabledCount / $totalCount 个来源",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (strictGrounding) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.bgSurfaceActive
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = colors.accentPrimary,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "严格溯源",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = colors.accentPrimary
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Right: Multi-chat selector pill + '+ 新对话'
        Box {
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { showChatMenu = true },
                shape = RoundedCornerShape(20.dp),
                color = colors.bgSurface,
                border = BorderStroke(1.dp, colors.borderDefault)
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = activeChatLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "切换对话",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = showChatMenu,
                onDismissRequest = { showChatMenu = false },
                containerColor = colors.bgSurfaceElevated
            ) {
                conversations.forEachIndexed { index, conv ->
                    val label = conv.title.takeIf { it.isNotBlank() } ?: "对话 ${index + 1}"
                    val isSelected = conv.id == activeConversationId
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                color = if (isSelected) colors.accentPrimary else colors.textPrimary,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = colors.accentPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        onClick = {
                            showChatMenu = false
                            onSelectConversation(conv.id)
                        }
                    )
                }

                if (conversations.isNotEmpty()) {
                    HorizontalDivider(color = colors.borderSubtle)
                }

                DropdownMenuItem(
                    text = {
                        Text(
                            text = "新对话",
                            color = colors.accentPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    leadingIcon = {
                        ClaudePlusIcon(
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 1.5.dp
                        )
                    },
                    onClick = {
                        showChatMenu = false
                        onNewConversation()
                    }
                )
            }
        }
    }
}

@Composable
private fun NotebookChatEmptyState(
    notebookTitle: String,
    enabledSourceCount: Int,
    onQuickPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val suggestions = remember(enabledSourceCount) {
        if (enabledSourceCount > 0) {
            listOf(
                "总结所有已启用来源的核心要点并标注出处",
                "对比各来源之间的关键观点与差异",
                "基于来源整理一份结构化学习提纲"
            )
        } else {
            listOf(
                "帮我规划这个笔记本的研究方向",
                "整理一份常见问题清单"
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppBrandMark(size = 44.dp)
            Text(
                text = notebookTitle.ifBlank { "笔记本对话" },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (enabledSourceCount > 0) {
                    "已就绪 $enabledSourceCount 个来源，点击回答中的 [来源N] 可直接溯源预览"
                } else {
                    "前往「来源」标签添加资料后，AI 将自动结合上下文回答"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(6.dp))

            suggestions.forEach { prompt ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onQuickPrompt(prompt) },
                    shape = RoundedCornerShape(14.dp),
                    color = colors.bgSurfaceTonal,
                    border = BorderStroke(1.dp, colors.borderSubtle)
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
