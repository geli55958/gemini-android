package com.geminidesktop.android.ui.files

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okio.Path
import java.io.File

@Composable
actual fun PlatformPdfPreview(
    pdfPath: Path,
    onPageCountResolved: (Int) -> Unit,
    fallbackContent: @Composable () -> Unit,
    modifier: Modifier
) {
    val colors = GeminiTheme.colors
    val blobFile = remember(pdfPath) { File(pdfPath.toString()) }

    val rendererHolder = remember(blobFile.absolutePath) {
        if (blobFile.exists()) {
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

    if (rendererHolder == null) {
        fallbackContent()
        return
    }

    val renderer = rendererHolder.second
    val pageCount = renderer.pageCount
    LaunchedEffect(pageCount) {
        onPageCountResolved(pageCount)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgSurfaceTonal),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(count = pageCount) { pageIndex ->
            AndroidPdfPageCard(
                renderer = renderer,
                pageIndex = pageIndex,
                totalPages = pageCount
            )
        }
    }
}

@Composable
private fun AndroidPdfPageCard(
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
actual fun PlatformAudioPreview(
    audioPath: Path,
    initialDurationMs: Int,
    modifier: Modifier
) {
    val colors = GeminiTheme.colors
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(initialDurationMs) }

    val mediaPlayer = remember(audioPath) {
        val file = File(audioPath.toString())
        if (file.exists()) {
            runCatching {
                MediaPlayer().apply {
                    setDataSource(file.absolutePath)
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

    if (mediaPlayer == null) return

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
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
}
