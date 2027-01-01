package com.geminidesktop.android.ui.files

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.ui.theme.AppFontFamily
import com.geminidesktop.android.ui.theme.CodeFontFamily
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilePreviewSheet(
    attachment: Attachment,
    onDismiss: () -> Unit,
    blobFile: File? = null,
    fullExtractedText: String? = null,
    fileProviderAuthority: String? = null
) {
    val colors = GeminiTheme.colors
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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

                if (blobFile != null && blobFile.exists()) {
                    IconButton(
                        onClick = {
                            openFileExternally(
                                context = context,
                                file = blobFile,
                                mimeType = attachment.mimeType,
                                authority = fileProviderAuthority ?: "${context.packageName}.fileprovider"
                            )
                        }
                    ) {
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
                    AttachmentKind.IMAGE -> ImageLightboxViewer(blobFile = blobFile)
                    AttachmentKind.PDF -> PdfPreviewViewer(
                        attachment = attachment,
                        blobFile = blobFile,
                        extractedText = displayText
                    )
                    AttachmentKind.AUDIO,
                    AttachmentKind.VIDEO -> MediaPreviewViewer(
                        attachment = attachment,
                        blobFile = blobFile,
                        onOpenExternal = {
                            if (blobFile != null && blobFile.exists()) {
                                openFileExternally(
                                    context = context,
                                    file = blobFile,
                                    mimeType = attachment.mimeType,
                                    authority = fileProviderAuthority ?: "${context.packageName}.fileprovider"
                                )
                            }
                        }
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
private fun ImageLightboxViewer(blobFile: File?) {
    val colors = GeminiTheme.colors
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = blobFile?.absolutePath) {
        value = if (blobFile != null && blobFile.exists()) {
            withContext(Dispatchers.IO) {
                decodeSampledBitmap(blobFile, maxDimPx = 2048)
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
                bitmap = bitmap!!.asImageBitmap(),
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
        } else if (blobFile == null || !blobFile.exists()) {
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
    blobFile: File?,
    extractedText: String?
) {
    val colors = GeminiTheme.colors
    var showTextTab by remember { mutableStateOf(blobFile == null || !blobFile.exists()) }

    val rendererHolder = remember(blobFile?.absolutePath) {
        if (blobFile != null && blobFile.exists()) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(blobFile, ParcelFileDescriptor.MODE_READ_ONLY)
                pfd to PdfRenderer(pfd)
            }.getOrNull()
        } else {
            null
        }
    }

    DisposableEffect(rendererHolder) {
        onDispose {
            runCatching { rendererHolder?.second?.close() }
            runCatching { rendererHolder?.first?.close() }
        }
    }

    val pageCount = rendererHolder?.second?.pageCount ?: attachment.metadata?.pageCount ?: 0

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
            if (pageCount > 0) {
                Text(
                    text = "共 $pageCount 页",
                    color = colors.textTertiary,
                    fontSize = 12.sp
                )
            }
        }

        if (showTextTab || rendererHolder == null) {
            TextDocumentViewer(
                attachment = attachment,
                extractedText = extractedText,
                isCode = false
            )
        } else {
            val renderer = rendererHolder.second
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bgSurfaceTonal),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(count = pageCount) { pageIndex ->
                    PdfPageCard(
                        renderer = renderer,
                        pageIndex = pageIndex,
                        totalPages = pageCount
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    renderer: PdfRenderer,
    pageIndex: Int,
    totalPages: Int
) {
    val colors = GeminiTheme.colors
    val paperArgb = colors.documentPaperBg.toArgb()
    val pageBitmap by produceState<Bitmap?>(initialValue = null, key1 = renderer, key2 = pageIndex) {
        value = withContext(Dispatchers.IO) {
            synchronized(renderer) {
                runCatching {
                    renderer.openPage(pageIndex).use { page ->
                        val targetWidth = 1080
                        val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                        val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(paperArgb)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }.getOrNull()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.documentPaperBg,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (pageBitmap != null) {
                Image(
                    bitmap = pageBitmap!!.asImageBitmap(),
                    contentDescription = "第 ${pageIndex + 1} 页",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = colors.accentPrimary, modifier = Modifier.size(28.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${pageIndex + 1} / $totalPages",
            color = colors.textTertiary,
            fontSize = 11.sp
        )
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

        if (!attachment.errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.statusDanger.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = attachment.errorMessage,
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
                        fontFamily = if (isCode) CodeFontFamily else AppFontFamily,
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
    blobFile: File?,
    onOpenExternal: () -> Unit
) {
    val colors = GeminiTheme.colors
    val isAudio = attachment.kind == AttachmentKind.AUDIO

    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var durationMs by remember {
        mutableIntStateOf(((attachment.metadata?.durationSec ?: 0.0) * 1000).toInt())
    }

    val mediaPlayer = remember(blobFile?.absolutePath, isAudio) {
        if (isAudio && blobFile != null && blobFile.exists()) {
            runCatching {
                MediaPlayer().apply {
                    setDataSource(blobFile.absolutePath)
                    prepare()
                    durationMs = duration.coerceAtLeast(0)
                    setOnCompletionListener {
                        isPlaying = false
                        currentPosMs = 0
                    }
                }
            }.getOrNull()
        } else {
            null
        }
    }

    DisposableEffect(mediaPlayer) {
        onDispose {
            runCatching {
                if (mediaPlayer?.isPlaying == true) mediaPlayer.stop()
                mediaPlayer?.release()
            }
        }
    }

    LaunchedEffect(mediaPlayer, isPlaying) {
        while (mediaPlayer != null && isPlaying) {
            currentPosMs = runCatching { mediaPlayer.currentPosition }.getOrDefault(0)
            delay(250)
        }
    }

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

        if (isAudio && mediaPlayer != null) {
            Spacer(modifier = Modifier.height(24.dp))
            Slider(
                value = if (durationMs > 0) currentPosMs.toFloat() / durationMs else 0f,
                onValueChange = { fraction ->
                    val target = (fraction * durationMs).toInt()
                    currentPosMs = target
                    runCatching { mediaPlayer.seekTo(target) }
                },
                colors = SliderDefaults.colors(
                    thumbColor = colors.accentPrimary,
                    activeTrackColor = colors.accentPrimary,
                    inactiveTrackColor = colors.bgSurfaceTonal
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatDurationMs(currentPosMs), color = colors.textTertiary, fontSize = 12.sp)
                Text(formatDurationMs(durationMs), color = colors.textTertiary, fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                onClick = {
                    if (isPlaying) {
                        runCatching { mediaPlayer.pause() }
                        isPlaying = false
                    } else {
                        runCatching { mediaPlayer.start() }
                        isPlaying = true
                    }
                },
                shape = CircleShape,
                color = colors.accentPrimary,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = colors.accentFg,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }

        if (blobFile != null && blobFile.exists()) {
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
        if (meta.durationSec != null && meta.durationSec > 0) {
            parts += formatDurationMs((meta.durationSec * 1000).toInt())
        }
    }
    return parts.joinToString(" · ")
}

private fun formatDurationMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", min, sec)
}

private fun openFileExternally(
    context: Context,
    file: File,
    mimeType: String,
    authority: String
) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "打开文件"))
    }
}
