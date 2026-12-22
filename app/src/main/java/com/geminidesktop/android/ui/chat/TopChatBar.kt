package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.ui.common.UserAvatar
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Concise Chinese badge label for [ThinkingMode], shared between [TopChatBar] and [ModelPickerSheet].
 */
fun ThinkingMode.shortLabel(): String = when (this) {
    ThinkingMode.NONE -> "关"
    ThinkingMode.MINIMAL -> "极低"
    ThinkingMode.LOW -> "低"
    ThinkingMode.MEDIUM -> "中"
    ThinkingMode.HIGH -> "高"
    ThinkingMode.XHIGH -> "超高"
    ThinkingMode.MAX -> "最高"
}

/**
 * Transparent edge-to-edge top app bar matching the 2026 Gemini Android design:
 * - Left: Minimalist 2-line hamburger menu icon (`=`, 48dp touch target) -> opens Push/Slide Drawer
 * - Left-center: Model & thinking tier trigger (`{modelName} {thinkingBadge} ∨`) -> opens ModelPickerSheet
 * - Right: Quick new chat compose icon (`✎`) + 40dp circular user avatar -> opens Settings
 */
@Composable
fun TopChatBar(
    modelName: String,
    thinkingMode: ThinkingMode,
    userDisplayName: String,
    userAvatarDataUrl: String? = null,
    onOpenDrawer: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    showNewChatButton: Boolean = true
) {
    val colors = GeminiTheme.colors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 4.dp)
            .height(66.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Minimalist 2-line '=' drawer trigger (52dp touch target)
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "打开导航抽屉",
                    onClick = onOpenDrawer
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                val strokeWidth = 2.1.dp.toPx()
                val gap = 7.dp.toPx()
                val centerY = size.height / 2f
                val topY = centerY - gap / 2f
                val bottomY = centerY + gap / 2f
                drawLine(
                    color = colors.textPrimary,
                    start = Offset(0f, topY),
                    end = Offset(size.width, topY),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = colors.textPrimary,
                    start = Offset(0f, bottomY),
                    end = Offset(size.width, bottomY),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }
        }

        // Model & thinking tier trigger pill
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .clickable(
                    role = Role.Button,
                    onClickLabel = "切换模型与思考档位",
                    onClick = onOpenModelPicker
                )
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Text(
                text = modelName.ifBlank { "选择模型" },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = thinkingMode.shortLabel(),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal
                ),
                color = colors.textTertiary,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(3.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "选择模型",
                tint = colors.textTertiary,
                modifier = Modifier.size(22.dp)
            )
        }

        // Quick new chat compose icon
        if (showNewChatButton) {
            IconButton(
                onClick = onNewChat,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "新建对话",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        // 40dp circular user avatar -> opens Settings
        UserAvatar(
            displayName = userDisplayName,
            avatarDataUrl = userAvatarDataUrl,
            size = 40.dp,
            fallbackFontSize = 16.sp,
            onClick = onOpenSettings,
            onClickLabel = "打开设置",
            modifier = Modifier.padding(end = 6.dp)
        )
    }
}
