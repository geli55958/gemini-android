package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
 * Claude-inspired floating top app bar sitting over the soft gray outer backdrop:
 * - Left: 42dp white circular menu button with asymmetric 2-line icon -> opens Push/Slide Drawer
 * - Center: Clean single-line model + thinking tier trigger -> opens ModelPickerSheet
 * - Right: Split twin-capsule pill (`New Chat` | `Avatar -> Settings`)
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
    val pillBorder = BorderStroke(0.8.dp, colors.borderSubtle)
    val pillElevation = if (colors.isDark) 0.dp else 2.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left circular floating drawer trigger
        Surface(
            shape = CircleShape,
            color = colors.bgFloatingPill,
            border = pillBorder,
            shadowElevation = pillElevation,
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "打开导航抽屉",
                    onClick = onOpenDrawer
                )
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val strokeWidth = 1.9.dp.toPx()
                    val gap = 6.dp.toPx()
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
                        end = Offset(10.dp.toPx().coerceAtMost(size.width), bottomY),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // Center model & thinking tier trigger
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(
                    role = Role.Button,
                    onClickLabel = "切换模型与思考档位",
                    onClick = onOpenModelPicker
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Text(
                text = modelName.ifBlank { "选择模型" },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = thinkingMode.shortLabel(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal
                ),
                color = colors.textTertiary,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "选择模型",
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp)
            )
        }

        // Right split twin-capsule pill (New Chat | Avatar -> Settings)
        if (showNewChatButton) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val leftShape = RoundedCornerShape(
                    topStart = 21.dp,
                    bottomStart = 21.dp,
                    topEnd = 6.dp,
                    bottomEnd = 6.dp
                )
                val rightShape = RoundedCornerShape(
                    topStart = 6.dp,
                    bottomStart = 6.dp,
                    topEnd = 21.dp,
                    bottomEnd = 21.dp
                )

                Surface(
                    shape = leftShape,
                    color = colors.bgFloatingPill,
                    border = pillBorder,
                    shadowElevation = pillElevation,
                    modifier = Modifier
                        .width(44.dp)
                        .height(42.dp)
                        .clip(leftShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "新建对话",
                            onClick = onNewChat
                        )
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "新建对话",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    shape = rightShape,
                    color = colors.bgFloatingPill,
                    border = pillBorder,
                    shadowElevation = pillElevation,
                    modifier = Modifier
                        .width(44.dp)
                        .height(42.dp)
                        .clip(rightShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "打开设置",
                            onClick = onOpenSettings
                        )
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        UserAvatar(
                            displayName = userDisplayName,
                            avatarDataUrl = userAvatarDataUrl,
                            size = 28.dp,
                            fallbackFontSize = 13.sp,
                            onClick = null
                        )
                    }
                }
            }
        } else {
            Surface(
                shape = CircleShape,
                color = colors.bgFloatingPill,
                border = pillBorder,
                shadowElevation = pillElevation,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "打开设置",
                        onClick = onOpenSettings
                    )
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    UserAvatar(
                        displayName = userDisplayName,
                        avatarDataUrl = userAvatarDataUrl,
                        size = 28.dp,
                        fallbackFontSize = 13.sp,
                        onClick = null
                    )
                }
            }
        }
    }
}
