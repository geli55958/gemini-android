package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.data.search.cn.CnPreSearchPipeline
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.ui.common.GeminiStar
import com.geminidesktop.android.ui.common.GeminiStarState
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.delay

/**
 * Left-aligned clean assistant prose layout with animated 24dp GeminiStar,
 * collapsible ThinkingPanel, pluggable `markdownContent` slot, `< 1 / N >`
 * version switcher, and compact action bar.
 */
@Composable
fun AssistantMessageCard(
    message: Message,
    streamPhase: StreamPhase = StreamPhase.IDLE,
    isActiveStreamingMessage: Boolean = false,
    cnSearchNotice: String? = null,
    onCopy: ((String) -> Unit)? = null,
    onRegenerate: ((messageId: String) -> Unit)? = null,
    onShare: ((String) -> Unit)? = null,
    onSaveToNotebook: ((messageId: String, content: String) -> Unit)? = null,
    onSwitchVersion: ((messageId: String, versionIndex: Int) -> Unit)? = null,
    onRetryError: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    markdownContent: @Composable (String) -> Unit = { text ->
        DefaultAssistantMarkdownFallback(text)
    }
) {
    val colors = GeminiTheme.colors
    val clipboardManager = LocalClipboardManager.current
    val version = message.activeVersion()

    val isStreaming = isActiveStreamingMessage || version.status == MessageStatus.STREAMING
    val isThinking = isStreaming && (
        streamPhase == StreamPhase.THINKING ||
            (version.content.isBlank() && !version.thinkingContent.isNullOrBlank())
        )

    val starState = when {
        isThinking || (isStreaming && (streamPhase == StreamPhase.CONNECTING || streamPhase == StreamPhase.SEARCHING)) -> GeminiStarState.THINKING
        isStreaming -> GeminiStarState.STREAMING
        else -> GeminiStarState.IDLE
    }

    var copiedRecently by remember { mutableStateOf(false) }
    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1800L)
            copiedRecently = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        // Leading 24dp GeminiStar header row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GeminiStar(
                size = 24.dp,
                state = starState
            )
            if (isStreaming && version.content.isBlank() && version.thinkingContent.isNullOrBlank()) {
                val statusText = when {
                    !cnSearchNotice.isNullOrBlank() -> cnSearchNotice
                    streamPhase == StreamPhase.SEARCHING -> CnPreSearchPipeline.NOTICE_SEARCHING
                    streamPhase == StreamPhase.UPLOADING -> "正在上传附件..."
                    streamPhase == StreamPhase.THINKING -> "正在思考..."
                    else -> "正在生成回复..."
                }
                Text(
                    text = statusText,
                    color = colors.textSecondary,
                    fontSize = 14.sp
                )
            }
        }

        // Collapsible domestic blindspot sources card (above ThinkingPanel)
        val cnHits = version.cnSearchMeta?.hits.orEmpty()
        if (cnHits.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            CnSourcesCard(sources = cnHits)
        }

        // Collapsible ThinkingPanel
        val thinkingText = version.thinkingContent.orEmpty()
        if (thinkingText.isNotBlank() || isThinking) {
            Spacer(modifier = Modifier.height(10.dp))
            ThinkingPanel(
                thinkingContent = thinkingText,
                isThinking = isThinking,
                thinkingDurationMs = version.thinkingDurationMs
            )
        }

        // Main Markdown content slot
        if (version.content.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            markdownContent(version.content)
        }

        // Inline error card if this version ended in error
        if (version.status == MessageStatus.ERROR) {
            Spacer(modifier = Modifier.height(10.dp))
            ErrorBannerCard(
                errorMessage = version.errorMessage,
                onRetry = onRetryError ?: onRegenerate?.let { regen -> { regen(message.id) } },
                onOpenSettings = onOpenSettings
            )
        }

        // Compact action bar & version switcher (shown when not actively streaming)
        if (!isStreaming) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (version.content.isNotBlank()) {
                        IconButton(
                            onClick = {
                                if (onCopy != null) {
                                    onCopy(version.content)
                                } else {
                                    clipboardManager.setText(AnnotatedString(version.content))
                                }
                                copiedRecently = true
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (copiedRecently) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                contentDescription = "复制回复",
                                tint = if (copiedRecently) colors.statusSuccess else colors.textTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (onRegenerate != null) {
                        IconButton(
                            onClick = { onRegenerate(message.id) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "重新生成",
                                tint = colors.textTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (onShare != null && version.content.isNotBlank()) {
                        IconButton(
                            onClick = { onShare(version.content) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = "分享回复",
                                tint = colors.textTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (onSaveToNotebook != null && version.content.isNotBlank()) {
                        IconButton(
                            onClick = { onSaveToNotebook(message.id, version.content) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BookmarkAdd,
                                contentDescription = "存为笔记",
                                tint = colors.textTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (message.versions.size > 1 && onSwitchVersion != null) {
                        VersionSwitcher(
                            currentIndex = message.activeVersionIndex,
                            totalCount = message.versions.size,
                            onPrevious = {
                                val prev = (message.activeVersionIndex - 1).coerceAtLeast(0)
                                onSwitchVersion(message.id, prev)
                            },
                            onNext = {
                                val next = (message.activeVersionIndex + 1)
                                    .coerceAtMost(message.versions.lastIndex)
                                onSwitchVersion(message.id, next)
                            }
                        )
                    }
                }

                // Response latency badge (e.g. `1.4s`)
                val latencyMs = version.responseDurationMs
                if (latencyMs != null && latencyMs > 0L) {
                    Text(
                        text = formatSeconds(latencyMs),
                        color = colors.textTertiary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.bgSurfaceTonal.copy(alpha = 0.7f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DefaultAssistantMarkdownFallback(text: String) {
    val colors = GeminiTheme.colors
    SelectionContainer {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textPrimary
        )
    }
}
