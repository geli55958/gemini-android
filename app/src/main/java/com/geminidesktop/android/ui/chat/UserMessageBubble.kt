package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.ui.theme.GeminiTheme

private val UserBubbleLightBg = Color(0xFFF1F3F4)
private val UserBubbleDarkBg = Color(0xFF282A2C)
private val UserBubbleShape = RoundedCornerShape(
    topStart = 22.dp,
    topEnd = 22.dp,
    bottomEnd = 6.dp,
    bottomStart = 22.dp
)

/**
 * Right-aligned soft tonal user message bubble with optional attachment chips,
 * inline non-destructive edit mode, and `< 1 / N >` version switcher.
 */
@Composable
fun UserMessageBubble(
    message: Message,
    onEditSubmit: ((messageId: String, newContent: String) -> Unit)? = null,
    onSwitchVersion: ((messageId: String, versionIndex: Int) -> Unit)? = null,
    onAttachmentClick: ((Attachment) -> Unit)? = null,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val version = message.activeVersion()
    val bubbleBg = if (colors.isDark) UserBubbleDarkBg else UserBubbleLightBg

    var isEditing by remember(message.id, version.id) { mutableStateOf(false) }
    var draftText by remember(message.id, version.id) { mutableStateOf(version.content) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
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
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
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
                            contentColor = if (colors.isDark) colors.bgCanvas else Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("发送", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        } else {
            // Standard soft tonal user bubble
            Box(
                modifier = Modifier
                    .widthIn(max = 316.dp)
                    .clip(UserBubbleShape)
                    .background(bubbleBg)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = version.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textPrimary
                    )
                }
            }

            // Compact footer: version switcher + inline edit trigger
            val showVersionSwitcher = message.versions.size > 1 && onSwitchVersion != null
            val showEdit = onEditSubmit != null && !isStreaming
            if (showVersionSwitcher || showEdit) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showVersionSwitcher) {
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
                    if (showEdit) {
                        IconButton(
                            onClick = {
                                draftText = version.content
                                isEditing = true
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "编辑消息",
                                tint = colors.textTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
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
