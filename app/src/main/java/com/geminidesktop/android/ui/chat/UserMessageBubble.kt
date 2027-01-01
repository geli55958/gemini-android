package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.ui.theme.GeminiTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val UserBubbleShape = RoundedCornerShape(24.dp)

/**
 * Right-aligned soft tonal user message bubble with optional attachment chips,
 * inline non-destructive edit mode, and `< 1 / N >` version switcher.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserMessageBubble(
    message: Message,
    onEditSubmit: ((messageId: String, newContent: String) -> Unit)? = null,
    onCopyMessage: ((String) -> Unit)? = null,
    onSwitchVersion: ((messageId: String, versionIndex: Int) -> Unit)? = null,
    onAttachmentClick: ((Attachment) -> Unit)? = null,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val bodyFontFamily = GeminiTheme.bodyFontFamily
    val baseBodyStyle = MaterialTheme.typography.bodyLarge
    val userBubbleTextStyle = remember(baseBodyStyle, bodyFontFamily) {
        baseBodyStyle.copy(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Normal,
            lineHeight = if (baseBodyStyle.fontSize.isSp) {
                (baseBodyStyle.fontSize.value * 1.55f).sp
            } else {
                baseBodyStyle.lineHeight
            }
        )
    }
    val version = message.activeVersion()
    val bubbleBg = colors.bgUserBubble
    val haptic = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    var isEditing by remember(message.id, version.id) { mutableStateOf(false) }
    var draftText by remember(message.id, version.id) { mutableStateOf(version.content) }
    var showMenu by remember(message.id, version.id) { mutableStateOf(false) }
    var showSelectTextDialog by remember(message.id, version.id) { mutableStateOf(false) }
    val formattedTimestamp = remember(version.createdAt) {
        SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(version.createdAt))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.End
    ) {
        // Optional attachment chips above bubble
        if (version.attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                version.attachments.forEach { attachment ->
                    UserAttachmentChip(
                        attachment = attachment,
                        onClick = { onAttachmentClick?.invoke(attachment) }
                    )
                }
            }
        }

        if (isEditing) {
            // Inline edit mode
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.bgSurface)
                    .border(1.dp, colors.accentPrimary.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                    .padding(12.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = userBubbleTextStyle.copy(color = colors.textPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        cursorColor = colors.accentPrimary
                    ),
                    maxLines = 8
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            draftText = version.content
                            isEditing = false
                        }
                    ) {
                        Text("取消", color = colors.textSecondary, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = {
                            val trimmed = draftText.trim()
                            if (trimmed.isNotEmpty()) {
                                isEditing = false
                                onEditSubmit?.invoke(message.id, trimmed)
                            }
                        },
                        enabled = draftText.isNotBlank() && !isStreaming,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentPrimary,
                            contentColor = colors.accentFg
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("发送", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        } else {
            // Plump Claude-style user bubble with long-press action menu
            Box {
                Box(
                    modifier = Modifier
                        .widthIn(max = 276.dp)
                        .clip(UserBubbleShape)
                        .background(bubbleBg)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showMenu = true
                            }
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = version.content,
                        style = userBubbleTextStyle,
                        color = colors.textPrimary
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = colors.bgFloatingPill,
                    shadowElevation = 8.dp
                ) {
                    Text(
                        text = formattedTimestamp,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = colors.textTertiary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                    HorizontalDivider(color = colors.borderSubtle)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "复制消息",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            showMenu = false
                            if (onCopyMessage != null) {
                                onCopyMessage(version.content)
                            } else {
                                clipboardManager.setText(AnnotatedString(version.content))
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "选择文本",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.TextFields,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            showMenu = false
                            showSelectTextDialog = true
                        }
                    )
                    if (onEditSubmit != null && !isStreaming) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "编辑",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showMenu = false
                                draftText = version.content
                                isEditing = true
                            }
                        )
                    }
                }
            }

            if (showSelectTextDialog) {
                AlertDialog(
                    onDismissRequest = { showSelectTextDialog = false },
                    containerColor = colors.bgSurface,
                    title = {
                        Text(
                            text = "选择文本",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                    },
                    text = {
                        SelectionContainer {
                            Text(
                                text = version.content,
                                style = userBubbleTextStyle,
                                color = colors.textPrimary
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showSelectTextDialog = false }) {
                            Text("关闭", color = colors.accentPrimary)
                        }
                    }
                )
            }

            // Compact footer: version switcher only (pencil button removed)
            val showVersionSwitcher = message.versions.size > 1 && onSwitchVersion != null
            if (showVersionSwitcher) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VersionSwitcher(
                        currentIndex = message.activeVersionIndex,
                        totalCount = message.versions.size,
                        onPrevious = {
                            val prev = (message.activeVersionIndex - 1).coerceAtLeast(0)
                            onSwitchVersion?.invoke(message.id, prev)
                        },
                        onNext = {
                            val next = (message.activeVersionIndex + 1)
                                .coerceAtMost(message.versions.lastIndex)
                            onSwitchVersion?.invoke(message.id, next)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun UserAttachmentChip(
    attachment: Attachment,
    onClick: () -> Unit
) {
    val colors = GeminiTheme.colors
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = Modifier
            .clip(shape)
            .background(colors.bgSurfaceTonal)
            .border(1.dp, colors.borderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = attachmentKindIcon(attachment.kind),
            contentDescription = null,
            tint = colors.accentPrimary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = attachment.name,
            color = colors.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 160.dp)
        )
    }
}

private fun attachmentKindIcon(kind: AttachmentKind): ImageVector = when (kind) {
    AttachmentKind.IMAGE -> Icons.Outlined.Image
    AttachmentKind.PDF -> Icons.Outlined.PictureAsPdf
    AttachmentKind.DOCX -> Icons.Outlined.Description
    AttachmentKind.SPREADSHEET -> Icons.Outlined.TableChart
    AttachmentKind.PRESENTATION -> Icons.Outlined.Slideshow
    AttachmentKind.AUDIO -> Icons.Outlined.AudioFile
    AttachmentKind.VIDEO -> Icons.Outlined.VideoFile
    AttachmentKind.CODE -> Icons.Outlined.Code
    AttachmentKind.TEXT -> Icons.Outlined.Description
    AttachmentKind.ARCHIVE -> Icons.Outlined.FolderZip
    AttachmentKind.UNKNOWN -> Icons.Outlined.InsertDriveFile
}

/**
 * Compact `< 1 / N >` version switcher shared by user and assistant messages.
 */
@Composable
internal fun VersionSwitcher(
    currentIndex: Int,
    totalCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val canPrev = currentIndex > 0
    val canNext = currentIndex < totalCount - 1

    Row(
        modifier = modifier
            .clip(CircleShape)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onPrevious,
            enabled = canPrev,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = "上一版本",
                tint = if (canPrev) colors.textSecondary else colors.textTertiary.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = "${currentIndex + 1} / $totalCount",
            color = colors.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        IconButton(
            onClick = onNext,
            enabled = canNext,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "下一版本",
                tint = if (canNext) colors.textSecondary else colors.textTertiary.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
