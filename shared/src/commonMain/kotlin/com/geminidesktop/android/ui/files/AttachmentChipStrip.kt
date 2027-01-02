package com.geminidesktop.android.ui.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.ui.common.decodeSampledImageBitmap
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AttachmentChipStrip(
    attachments: List<Attachment>,
    onPreview: (Attachment) -> Unit,
    modifier: Modifier = Modifier,
    editable: Boolean = false,
    onRemove: ((Attachment) -> Unit)? = null,
    resolveBlobBytes: ((Attachment) -> ByteArray?)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 4.dp)
) {
    if (attachments.isEmpty()) return

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(items = attachments, key = { it.id }) { attachment ->
            AttachmentChipItem(
                attachment = attachment,
                editable = editable,
                onClick = { onPreview(attachment) },
                onRemove = onRemove?.let { cb -> { cb(attachment) } },
                resolveBlobBytes = resolveBlobBytes
            )
        }
    }
}

@Composable
private fun AttachmentChipItem(
    attachment: Attachment,
    editable: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    resolveBlobBytes: ((Attachment) -> ByteArray?)?
) {
    val colors = GeminiTheme.colors
    val isError = attachment.extractionStatus == AttachmentExtractionStatus.ERROR
    val isPending = attachment.extractionStatus == AttachmentExtractionStatus.PENDING

    val statusText = when (attachment.extractionStatus) {
        AttachmentExtractionStatus.PENDING -> "解析中..."
        AttachmentExtractionStatus.TRUNCATED -> "${formatFileSize(attachment.sizeBytes)} · 已截断"
        AttachmentExtractionStatus.ERROR -> "解析失败"
        AttachmentExtractionStatus.READY,
        AttachmentExtractionStatus.BINARY_ONLY -> formatFileSize(attachment.sizeBytes)
    }

    val statusColor = when (attachment.extractionStatus) {
        AttachmentExtractionStatus.ERROR -> colors.statusDanger
        AttachmentExtractionStatus.TRUNCATED -> colors.statusWarning
        else -> colors.textTertiary
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = colors.bgSurfaceTonal,
        border = BorderStroke(
            width = 1.dp,
            color = if (isError) colors.statusDanger.copy(alpha = 0.5f) else colors.borderSubtle
        ),
        modifier = Modifier
            .height(54.dp)
            .widthIn(min = 128.dp, max = 224.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = if (editable && onRemove != null) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (attachment.kind == AttachmentKind.IMAGE && resolveBlobBytes != null) {
                ImageThumbnailBox(
                    attachment = attachment,
                    resolveBlobBytes = resolveBlobBytes,
                    fallbackKind = attachment.kind
                )
            } else {
                FileTypeBadge(
                    kind = attachment.kind,
                    size = 36.dp,
                    iconSize = 20.dp,
                    cornerRadius = 10.dp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = attachment.name,
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isPending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(10.dp),
                            strokeWidth = 1.5.dp,
                            color = colors.accentPrimary
                        )
                    }
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 14.sp
                    )
                }
            }

            if (editable && onRemove != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(colors.bgSurfacePressed)
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "移除附件",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageThumbnailBox(
    attachment: Attachment,
    resolveBlobBytes: (Attachment) -> ByteArray?,
    fallbackKind: AttachmentKind
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = attachment.blobSha256) {
        value = withContext(Dispatchers.Default) {
            val bytes = resolveBlobBytes(attachment) ?: return@withContext null
            decodeSampledImageBitmap(bytes, maxDimPx = 128)
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        FileTypeBadge(
            kind = fallbackKind,
            size = 36.dp,
            iconSize = 20.dp,
            cornerRadius = 10.dp
        )
    }
}
