package com.geminidesktop.android.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.ui.theme.FileBadgeColorPair
import com.geminidesktop.android.ui.theme.GeminiFileBadgeColors
import com.geminidesktop.android.ui.theme.GeminiTheme
import java.util.Locale

private data class BadgeMeta(
    val icon: ImageVector,
    val label: String
)

private fun badgeMetaFor(kind: AttachmentKind): BadgeMeta = when (kind) {
    AttachmentKind.IMAGE -> BadgeMeta(Icons.Outlined.Image, "图片")
    AttachmentKind.PDF -> BadgeMeta(Icons.Outlined.PictureAsPdf, "PDF")
    AttachmentKind.DOCX -> BadgeMeta(Icons.Outlined.Description, "文档")
    AttachmentKind.SPREADSHEET -> BadgeMeta(Icons.Outlined.TableChart, "表格")
    AttachmentKind.PRESENTATION -> BadgeMeta(Icons.Outlined.Slideshow, "演示文稿")
    AttachmentKind.AUDIO -> BadgeMeta(Icons.Outlined.AudioFile, "音频")
    AttachmentKind.VIDEO -> BadgeMeta(Icons.Outlined.VideoFile, "视频")
    AttachmentKind.CODE -> BadgeMeta(Icons.Outlined.Code, "代码")
    AttachmentKind.TEXT -> BadgeMeta(Icons.Outlined.TextSnippet, "文本")
    AttachmentKind.ARCHIVE -> BadgeMeta(Icons.Outlined.FolderZip, "压缩包")
    AttachmentKind.UNKNOWN -> BadgeMeta(Icons.Outlined.InsertDriveFile, "文件")
}

private fun GeminiFileBadgeColors.pairFor(kind: AttachmentKind): FileBadgeColorPair = when (kind) {
    AttachmentKind.IMAGE -> image
    AttachmentKind.PDF -> pdf
    AttachmentKind.DOCX -> docx
    AttachmentKind.SPREADSHEET -> spreadsheet
    AttachmentKind.PRESENTATION -> presentation
    AttachmentKind.AUDIO -> audio
    AttachmentKind.VIDEO -> video
    AttachmentKind.CODE -> code
    AttachmentKind.TEXT -> text
    AttachmentKind.ARCHIVE -> archive
    AttachmentKind.UNKNOWN -> unknown
}

@Composable
fun FileTypeBadge(
    kind: AttachmentKind,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    cornerRadius: Dp = 10.dp
) {
    val badgeColors = GeminiTheme.colors.fileBadges.pairFor(kind)
    val meta = badgeMetaFor(kind)

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(badgeColors.bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = meta.icon,
            contentDescription = meta.label,
            tint = badgeColors.fg,
            modifier = Modifier.size(iconSize)
        )
    }
}

fun attachmentKindLabel(kind: AttachmentKind): String = badgeMetaFor(kind).label

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "${bytes} B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
