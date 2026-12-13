package com.geminidesktop.android.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.NotebookSummary
import com.geminidesktop.android.ui.theme.GeminiTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookActionSheet(
    notebook: NotebookSummary,
    onOpenNotebook: (NotebookSummary) -> Unit,
    onTogglePin: (NotebookSummary) -> Unit,
    onRename: (NotebookSummary) -> Unit,
    onDelete: (NotebookSummary) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = GeminiTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.bgSurface,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.textTertiary.copy(alpha = 0.5f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            DrawerActionSheetRow(
                icon = Icons.Outlined.AutoStories,
                label = "打开笔记本",
                tint = colors.textPrimary,
                onClick = {
                    onDismiss()
                    onOpenNotebook(notebook)
                }
            )
            DrawerActionSheetRow(
                icon = Icons.Outlined.PushPin,
                label = if (notebook.pinned) "取消固定" else "固定",
                tint = colors.textPrimary,
                onClick = {
                    onDismiss()
                    onTogglePin(notebook)
                }
            )
            DrawerActionSheetRow(
                icon = Icons.Outlined.Edit,
                label = "重命名",
                tint = colors.textPrimary,
                onClick = {
                    onDismiss()
                    onRename(notebook)
                }
            )
            DrawerActionSheetRow(
                icon = Icons.Outlined.DeleteOutline,
                label = "删除",
                tint = colors.statusDanger,
                onClick = {
                    onDismiss()
                    onDelete(notebook)
                }
            )
        }
    }
}

@Composable
internal fun DrawerActionSheetRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(18.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 16.sp
        )
    }
}
