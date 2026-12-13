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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.ui.theme.GeminiTheme
import java.util.Locale

private data class BadgeStyle(
    val bgLight: Color,
    val fgLight: Color,
    val bgDark: Color,
    val fgDark: Color,
    val icon: ImageVector,
    val label: String
)

private fun badgeStyleFor(kind: AttachmentKind): BadgeStyle = when (kind) {
    AttachmentKind.IMAGE -> BadgeStyle(
        bgLight = Color(0xFFEEF1F6), fgLight = Color(0xFF1A73E8),
        bgDark = Color(0xFF282A2C), fgDark = Color(0xFF8AB4F8),
        icon = Icons.Outlined.Image, label = "图片"
    )
    AttachmentKind.PDF -> BadgeStyle(
        bgLight = Color(0xFFFCE8E6), fgLight = Color(0xFFD93025),
        bgDark = Color(0xFF3B2423), fgDark = Color(0xFFF28B82),
        icon = Icons.Outlined.PictureAsPdf, label = "PDF"
    )
    AttachmentKind.DOCX -> BadgeStyle(
        bgLight = Color(0xFFE8F0FE), fgLight = Color(0xFF1A73E8),
        bgDark = Color(0xFF1D2C44), fgDark = Color(0xFF8AB4F8),
        icon = Icons.Outlined.Description, label = "文档"
    )
    AttachmentKind.SPREADSHEET -> BadgeStyle(
        bgLight = Color(0xFFE6F4EA), fgLight = Color(0xFF188038),
        bgDark = Color(0xFF1D3225), fgDark = Color(0xFF81C995),
        icon = Icons.Outlined.TableChart, label = "表格"
    )
    AttachmentKind.PRESENTATION -> BadgeStyle(
        bgLight = Color(0xFFFEF7E0), fgLight = Color(0xFFE37400),
        bgDark = Color(0xFF3B311B), fgDark = Color(0xFFFDD663),
        icon = Icons.Outlined.Slideshow, label = "演示文稿"
    )
    AttachmentKind.AUDIO -> BadgeStyle(
        bgLight = Color(0xFFF3E8FD), fgLight = Color(0xFF9334E6),
        bgDark = Color(0xFF32213F), fgDark = Color(0xFFD7AEFB),
        icon = Icons.Outlined.AudioFile, label = "音频"
    )
    AttachmentKind.VIDEO -> BadgeStyle(
        bgLight = Color(0xFFE4F7FB), fgLight = Color(0xFF007B83),
        bgDark = Color(0xFF1B3338), fgDark = Color(0xFF78D9EC),
        icon = Icons.Outlined.VideoFile, label = "视频"
    )
    AttachmentKind.CODE -> BadgeStyle(
        bgLight = Color(0xFFEDE7F6), fgLight = Color(0xFF5E35B1),
        bgDark = Color(0xFF2D233D), fgDark = Color(0xFFC58AF9),
        icon = Icons.Outlined.Code, label = "代码"
    )
    AttachmentKind.TEXT -> BadgeStyle(
        bgLight = Color(0xFFEDE7F6), fgLight = Color(0xFF5E35B1),
        bgDark = Color(0xFF2D233D), fgDark = Color(0xFFC58AF9),
        icon = Icons.Outlined.TextSnippet, label = "文本"
    )
    AttachmentKind.ARCHIVE -> BadgeStyle(
        bgLight = Color(0xFFFEF3E2), fgLight = Color(0xFFB06000),
        bgDark = Color(0xFF3A2D18), fgDark = Color(0xFFFDD663),
        icon = Icons.Outlined.FolderZip, label = "压缩包"
    )
    AttachmentKind.UNKNOWN -> BadgeStyle(
        bgLight = Color(0xFFF1F2F4), fgLight = Color(0xFF5F6368),
        bgDark = Color(0xFF282A2C), fgDark = Color(0xFFC4C7C5),
        icon = Icons.Outlined.InsertDriveFile, label = "文件"
    )
}

@Composable
fun FileTypeBadge(
    kind: AttachmentKind,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    cornerRadius: Dp = 10.dp
) {
    val isDark = GeminiTheme.colors.isDark
    val style = badgeStyleFor(kind)
    val bgColor = if (isDark) style.bgDark else style.bgLight
    val fgColor = if (isDark) style.fgDark else style.fgLight

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = style.icon,
            contentDescription = style.label,
            tint = fgColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

fun attachmentKindLabel(kind: AttachmentKind): String = badgeStyleFor(kind).label

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "${bytes} B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
