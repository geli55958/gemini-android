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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.GenerationDefaults
import com.geminidesktop.android.domain.model.UserProfile
import com.geminidesktop.android.ui.theme.GeminiTheme

@Composable
fun ProfileGeneralSection(
    profile: UserProfile,
    generation: GenerationDefaults,
    onUpdateProfile: (UserProfile) -> Unit,
    onUpdateGeneration: (GenerationDefaults) -> Unit
) {
    val colors = GeminiTheme.colors
    var displayName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var badgeText by remember(profile.badgeText) { mutableStateOf(profile.badgeText) }

    LaunchedEffect(profile) {
        displayName = profile.displayName
        badgeText = profile.badgeText
    }

    val hasChanges = displayName.trim() != profile.displayName || badgeText.trim() != profile.badgeText

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
                    text = "个人资料",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("称呼 / 显示名称") },
                    supportingText = {
                        val preview = displayName.trim().ifBlank { "Gemini 用户" }
                        Text("首页问候语预览：「${preview}，今天有什么安排？」")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = badgeText,
                    onValueChange = { badgeText = it },
                    label = { Text("侧边栏徽章文字") },
                    supportingText = { Text("显示在抽屉底部个人资料区域") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = {
                            onUpdateProfile(
                                profile.copy(
                                    displayName = displayName.trim().ifBlank { "Gemini 用户" },
                                    badgeText = badgeText.trim().ifBlank { "Gemini API" }
                                )
                            )
                        },
                        enabled = hasChanges
                    ) {
                        Text("保存资料")
                    }
                }
            }
        }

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
                        text = "自动生成对话标题",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "首轮对话结束后，由当前模型自动总结简洁标题。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                Switch(
                    checked = generation.autoGenerateTitle,
                    onCheckedChange = { checked ->
                        onUpdateGeneration(generation.copy(autoGenerateTitle = checked))
                    }
                )
            }
        }
    }
}
