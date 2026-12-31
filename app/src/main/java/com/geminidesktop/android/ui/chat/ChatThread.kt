package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.StreamPhase
import kotlinx.coroutines.launch

/**
 * Active chat thread `LazyColumn` rendering the active message branch with
 * smart auto-scroll during streaming, UserMessageBubble, AssistantMessageCard,
 * optional ErrorBannerCard, and ScrollToBottomFab.
 */
@Composable
fun ChatThread(
    messages: List<Message>,
    streamPhase: StreamPhase = StreamPhase.IDLE,
    streamingMessageId: String? = null,
    cnSearchNotice: String? = null,
    activeErrorMessage: String? = null,
    activeErrorStatusCode: Int? = null,
    onEditUserMessage: ((messageId: String, newContent: String) -> Unit)? = null,
    onCopyUserMessage: ((String) -> Unit)? = null,
    onSwitchVersion: ((messageId: String, versionIndex: Int) -> Unit)? = null,
    onAttachmentClick: ((Attachment) -> Unit)? = null,
    onCopyAssistant: ((String) -> Unit)? = null,
    onRegenerateAssistant: ((messageId: String) -> Unit)? = null,
    onShareAssistant: ((String) -> Unit)? = null,
    onSaveToNotebook: ((messageId: String, content: String) -> Unit)? = null,
    onRetryError: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(top = 12.dp, bottom = 24.dp),
    showBuiltInScrollToBottomFab: Boolean = true,
    modifier: Modifier = Modifier,
    markdownContent: @Composable (String) -> Unit = { text ->
        androidx.compose.foundation.text.selection.SelectionContainer {
            androidx.compose.material3.Text(
                text = text,
                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                color = com.geminidesktop.android.ui.theme.GeminiTheme.colors.textPrimary
            )
        }
    }
) {
    val coroutineScope = rememberCoroutineScope()
    val isStreaming = streamPhase == StreamPhase.CONNECTING ||
        streamPhase == StreamPhase.SEARCHING ||
        streamPhase == StreamPhase.UPLOADING ||
        streamPhase == StreamPhase.THINKING ||
        streamPhase == StreamPhase.STREAMING

    val isAtBottom by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) {
                true
            } else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
                lastVisible != null &&
                    lastVisible.index >= totalItems - 1 &&
                    !listState.canScrollForward
            }
        }
    }

    var userScrolledAway by remember { mutableStateOf(false) }

    // Detect when user manually scrolls away from or returns to the bottom
    LaunchedEffect(listState.isScrollInProgress, isAtBottom) {
        if (listState.isScrollInProgress && !isAtBottom) {
            userScrolledAway = true
        } else if (isAtBottom) {
            userScrolledAway = false
        }
    }

    // Smart auto-scroll when new messages arrive or tokens stream in
    val lastMessageVersion = messages.lastOrNull()?.activeVersion()
    val autoScrollKey = Triple(
        messages.size,
        lastMessageVersion?.content?.length ?: 0,
        lastMessageVersion?.thinkingContent?.length ?: 0
    )

    LaunchedEffect(
        autoScrollKey,
        lastMessageVersion?.cnSearchMeta?.hits?.size ?: 0,
        cnSearchNotice,
        activeErrorMessage
    ) {
        val totalItems = listState.layoutInfo.totalItemsCount
        if (totalItems > 0 && !userScrolledAway) {
            listState.scrollToItem(totalItems - 1)
        }
    }

    val showScrollToBottom by remember(listState, messages.size) {
        derivedStateOf {
            messages.isNotEmpty() && listState.canScrollForward
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(
                items = messages,
                key = { _, msg -> msg.id }
            ) { _, message ->
                when (message.role) {
                    MessageRole.USER -> {
                        UserMessageBubble(
                            message = message,
                            onEditSubmit = onEditUserMessage,
                            onCopyMessage = onCopyUserMessage,
                            onSwitchVersion = onSwitchVersion,
                            onAttachmentClick = onAttachmentClick,
                            isStreaming = isStreaming
                        )
                    }

                    MessageRole.ASSISTANT -> {
                        AssistantMessageCard(
                            message = message,
                            streamPhase = streamPhase,
                            isActiveStreamingMessage = isStreaming && message.id == streamingMessageId,
                            cnSearchNotice = if (isStreaming && message.id == streamingMessageId) cnSearchNotice else null,
                            onCopy = onCopyAssistant,
                            onRegenerate = onRegenerateAssistant,
                            onShare = onShareAssistant,
                            onSaveToNotebook = onSaveToNotebook,
                            onSwitchVersion = onSwitchVersion,
                            onRetryError = onRetryError,
                            onOpenSettings = onOpenSettings,
                            markdownContent = markdownContent
                        )
                    }

                    MessageRole.SYSTEM -> {
                        // System prompts are not rendered in the visible thread
                    }
                }
            }

            if (!activeErrorMessage.isNullOrBlank()) {
                item(key = "active_error_banner") {
                    ErrorBannerCard(
                        errorMessage = activeErrorMessage,
                        statusCode = activeErrorStatusCode,
                        onRetry = onRetryError,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }

        if (showBuiltInScrollToBottomFab) {
            ScrollToBottomFab(
                visible = showScrollToBottom,
                onClick = {
                    userScrolledAway = false
                    coroutineScope.launch {
                        val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                        listState.animateScrollToItem(lastIndex)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            )
        }
    }
}
