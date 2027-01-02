@file:OptIn(ExperimentalForeignApi::class)

package com.geminidesktop.android.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.UIKitView
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.coroutines.delay
import okio.Path
import platform.AVFAudio.AVAudioPlayer
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFView

@Composable
actual fun PlatformPdfPreview(
    pdfPath: Path,
    onPageCountResolved: (Int) -> Unit,
    fallbackContent: @Composable () -> Unit,
    modifier: Modifier
) {
    val pdfDoc = remember(pdfPath) {
        runCatching {
            val url = NSURL.fileURLWithPath(pdfPath.toString())
            PDFDocument(uRL = url)
        }.getOrNull()
    }

    if (pdfDoc == null) {
        fallbackContent()
        return
    }

    val pageCount = pdfDoc.pageCount.toInt()
    LaunchedEffect(pageCount) {
        onPageCountResolved(pageCount)
    }

    UIKitView(
        modifier = modifier,
        factory = {
            PDFView(frame = CGRectZero.readValue()).apply {
                autoScales = true
                document = pdfDoc
            }
        },
        update = { view ->
            if (view.document !== pdfDoc) {
                view.document = pdfDoc
            }
        }
    )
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

    val player = remember(audioPath) {
        runCatching {
            val url = NSURL.fileURLWithPath(audioPath.toString())
            AVAudioPlayer(contentsOfURL = url, error = null).apply {
                prepareToPlay()
                val sec = duration
                if (sec > 0.0) {
                    durationMs = (sec * 1000.0).toInt()
                }
            }
        }.getOrNull()
    }

    DisposableEffect(player) {
        onDispose {
            runCatching { player?.stop() }
        }
    }

    LaunchedEffect(player, isPlaying) {
        while (player != null && isPlaying) {
            if (!player.isPlaying()) {
                isPlaying = false
                currentPosMs = 0
                break
            }
            currentPosMs = (player.currentTime * 1000.0).toInt().coerceAtLeast(0)
            delay(250)
        }
    }

    if (player == null) return

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Slider(
            value = if (durationMs > 0) currentPosMs.toFloat() / durationMs else 0f,
            onValueChange = { fraction ->
                val targetMs = (fraction * durationMs).toInt()
                currentPosMs = targetMs
                player.currentTime = targetMs / 1000.0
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
                    player.pause()
                    isPlaying = false
                } else {
                    player.play()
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
