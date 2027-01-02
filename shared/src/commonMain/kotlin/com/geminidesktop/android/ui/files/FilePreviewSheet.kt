package com.geminidesktop.android.ui.files

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.domain.util.NumberFormatting
import com.geminidesktop.android.ui.common.LocalPlatformHostActions
import com.geminidesktop.android.ui.common.decodeSampledImageBitmap
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.SYSTEM

@Composable
expect fun PlatformPdfPreview(
    pdfPath: Path,
    onPageCountResolved: (Int) -> Unit,
    fallbackContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
)

@Composable
expect fun PlatformAudioPreview(
    audioPath: Path,
    initialDurationMs: Int,
    modifier: Modifier = Modifier
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilePreviewSheet(
    attachment: Attachment,
    onDismiss: () -> Unit,
    blobPath: Path? = null,
    fullExtractedText: String? = null,
    onOpenExternal: (() -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val hostActions = LocalPlatformHostActions.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val hasBlobFile = remember(blobPath) {
        blobPath != null && runCatching { FileSystem.SYSTEM.exists(blobPath) }.getOrDefault(false)
    }
    val openExternalAction: (() -> Unit)? = remember(blobPath, hasBlobFile, onOpenExternal, attachment.mimeType, hostActions) {
        when {
            onOpenExternal != null -> onOpenExternal
            hasBlobFile && blobPath != null -> {
                {
                    hostActions.shareOrOpenFile(
                        path = blobPath,
                        mimeType = attachment.mimeType,
                        chooserTitle = "打开或分享文件"
                    )
                }
            }
            else -> null
        }
    }

    val displayText = fullExtractedText ?: attachment.extractedTextPreview
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.bgSurface,
        contentColor = colors.textPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.textTertiary.copy(alpha = 0.45f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FileTypeBadge(
                    kind = attachment.kind,
                    size = 40.dp,
                    iconSize = 22.dp,
                    cornerRadius = 12.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attachment.name,
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildMetadataSubtitle(attachment),
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!displayText.isNullOrBlank()) {
                    IconButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(displayText))
                            copied = true
                        }
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                            contentDescription = "复制文本",
                            tint = if (copied) colors.statusSuccess else colors.textSecondary
                        )
                    }
                }

                if (openExternalAction != null) {
                    IconButton(onClick = openExternalAction) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInNew,
                            contentDescription = "外部打开或分享",
                            tint = colors.textSecondary
                        )
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭预览",
                        tint = colors.textSecondary
                    )
                }
            }

            HorizontalDivider(color = colors.borderSubtle)

            // Body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (attachment.kind) {
                    AttachmentKind.IMAGE -> ImageLightboxViewer(blobPath = blobPath, hasBlobFile = hasBlobFile)
                    AttachmentKind.PDF -> PdfPreviewViewer(
                        attachment = attachment,
                        blobPath = blobPath,
                        hasBlobFile = hasBlobFile,
                        extractedText = displayText
                    )
                    AttachmentKind.AUDIO,
                    AttachmentKind.VIDEO -> MediaPreviewViewer(
                        attachment = attachment,
                        blobPath = blobPath,
                        hasBlobFile = hasBlobFile,
                        onOpenExternal = openExternalAction
                    )
                    else -> TextDocumentViewer(
                        attachment = attachment,
                        extractedText = displayText,
                        isCode = attachment.kind == AttachmentKind.CODE
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageLightboxViewer(
    blobPath: Path?,
    hasBlobFile: Boolean
) {
    val colors = GeminiTheme.colors
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = blobPath) {
        value = if (hasBlobFile && blobPath != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = FileSystem.SYSTEM.read(blobPath) { readByteArray() }
                    decodeSampledImageBitmap(bytes, maxDimPx = 2048)
                }.getOrNull()
            }
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCode),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = "图片预览",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset = if (newScale > 1f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        } else if (!hasBlobFile) {
            Text(
                text = "图片文件不可用",
                color = colors.textSecondary,
                fontSize = 14.sp
            )
        } else {
            CircularProgressIndicator(color = colors.accentPrimary)
        }
    }
}

@Composable
private fun PdfPreviewViewer(
    attachment: Attachment,
    blobPath: Path?,
    hasBlobFile: Boolean,
    extractedText: String?
) {
    val colors = GeminiTheme.colors
    var showTextTab by remember(hasBlobFile) { mutableStateOf(!hasBlobFile) }
    var resolvedPageCount by remember(attachment.blobSha256) {
        mutableIntStateOf(attachment.metadata?.pageCount ?: 0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showTextTab,
                    onClick = { showTextTab = false },
                    label = { Text("页面预览", fontSize = 13.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.bgSurfaceActive,
                        selectedLabelColor = colors.accentPrimary,
                        containerColor = colors.bgSurfaceTonal,
                        labelColor = colors.textSecondary
                    ),
                    border = null
                )
                FilterChip(
                    selected = showTextTab,
                    onClick = { showTextTab = true },
                    label = { Text("提取文本", fontSize = 13.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.bgSurfaceActive,
                        selectedLabelColor = colors.accentPrimary,
                        containerColor = colors.bgSurfaceTonal,
                        labelColor = colors.textSecondary
                    ),
                    border = null
                )
            }
            if (resolvedPageCount > 0) {
                Text(
                    text = "共 $resolvedPageCount 页",
                    color = colors.textTertiary,
                    fontSize = 12.sp
                )
            }
        }

        if (showTextTab || !hasBlobFile || blobPath == null) {
            TextDocumentViewer(
                attachment = attachment,
                extractedText = extractedText,
                isCode = false
            )
        } else {
            PlatformPdfPreview(
                pdfPath = blobPath,
                onPageCountResolved = { count ->
                    if (count > 0) resolvedPageCount = count
                },
                fallbackContent = {
                    TextDocumentViewer(
                        attachment = attachment,
                        extractedText = extractedText,
                        isCode = false
                    )
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun TextDocumentViewer(
    attachment: Attachment,
    extractedText: String?,
    isCode: Boolean
) {
    val colors = GeminiTheme.colors
    val isTruncated = attachment.extractionStatus == AttachmentExtractionStatus.TRUNCATED ||
        attachment.metadata?.truncated == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        if (isTruncated) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.statusWarning.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = colors.statusWarning,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "文件内容较长，已截断部分文本以适配上下文窗口。",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        val errorMessage = attachment.errorMessage
        if (!errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.statusDanger.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = errorMessage,
                    color = colors.statusDanger,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (extractedText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无可预览的提取文本内容",
                    color = colors.textSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isCode) colors.bgCode else colors.bgSurfaceTonal,
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = extractedText,
                        color = if (isCode) colors.code.plain else colors.textPrimary,
                        fontFamily = if (isCode) GeminiTheme.codeFontFamily else GeminiTheme.bodyFontFamily,
                        fontSize = if (isCode) 13.sp else 14.sp,
                        lineHeight = if (isCode) 20.sp else 22.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaPreviewViewer(
    attachment: Attachment,
    blobPath: Path?,
    hasBlobFile: Boolean,
    onOpenExternal: (() -> Unit)?
) {
    val colors = GeminiTheme.colors
    val isAudio = attachment.kind == AttachmentKind.AUDIO
    val initialDurationMs = ((attachment.metadata?.durationSec ?: 0.0) * 1000).toInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        FileTypeBadge(
            kind = attachment.kind,
            size = 72.dp,
            iconSize = 36.dp,
            cornerRadius = 20.dp
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = attachment.name,
            color = colors.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${formatFileSize(attachment.sizeBytes)} · ${attachment.mimeType}",
            color = colors.textSecondary,
            fontSize = 13.sp
        )

        if (isAudio && hasBlobFile && blobPath != null) {
            Spacer(modifier = Modifier.height(24.dp))
            PlatformAudioPreview(
                audioPath = blobPath,
                initialDurationMs = initialDurationMs,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (hasBlobFile && onOpenExternal != null) {
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onOpenExternal,
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.bgSurfaceTonal,
                    contentColor = colors.textPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("使用外部应用打开")
            }
        }
    }
}

private fun buildMetadataSubtitle(attachment: Attachment): String {
    val parts = mutableListOf(
        attachmentKindLabel(attachment.kind),
        formatFileSize(attachment.sizeBytes)
    )
    attachment.metadata?.let { meta ->
        if (meta.width != null && meta.height != null) {
            parts += "${meta.width}×${meta.height}"
        }
        if (meta.pageCount != null) {
            parts += "${meta.pageCount} 页"
        }
        val durationSec = meta.durationSec
        if (durationSec != null && durationSec > 0) {
            parts += formatDurationMs((durationSec * 1000).toInt())
        }
    }
    return parts.joinToString(" · ")
}

internal fun formatDurationMs(ms: Int): String = NumberFormatting.formatDurationMmSs(ms)
