package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.GenerationDefaults
import com.geminidesktop.android.ui.theme.GeminiTheme

@Composable
fun GesturesSettingsSection(
    generation: GenerationDefaults,
    onUpdateGeneration: (GenerationDefaults) -> Unit
) {
    val colors = GeminiTheme.colors

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "键盘回车直接发送",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "外接键盘或软键盘按回车键发送消息；关闭后回车将换行。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                Switch(
                    checked = generation.sendOnEnter,
                    onCheckedChange = { checked ->
                        onUpdateGeneration(generation.copy(sendOnEnter = checked))
                    }
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "移动端手势与快捷操作",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )

                GestureRow(
                    gesture = "左边缘向右滑动",
                    action = "推拉展开左侧导航抽屉，切换笔记本与历史对话"
                )
                HorizontalDivider(color = colors.borderSubtle)
                GestureRow(
                    gesture = "长按笔记本或对话项",
                    action = "弹出快捷菜单，支持置顶、重命名与删除"
                )
                HorizontalDivider(color = colors.borderSubtle)
                GestureRow(
                    gesture = "点击回复中的 [来源N] 徽章",
                    action = "即时打开对应笔记本来源的溯源内容预览"
                )
                HorizontalDivider(color = colors.borderSubtle)
                GestureRow(
                    gesture = "向下拖动底部弹窗",
                    action = "快速收起模型选择器、附件菜单或表单弹窗"
                )
            }
        }
    }
}

@Composable
private fun GestureRow(
    gesture: String,
    action: String
) {
    val colors = GeminiTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = gesture,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textPrimary
        )
        Text(
            text = action,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )
    }
}
