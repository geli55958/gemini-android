package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.GenerationDefaults
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.util.NumberFormatting
import com.geminidesktop.android.ui.chat.ThinkingModeSelectorGrid
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlin.math.roundToInt

@Composable
fun GenerationSettingsSection(
    generation: GenerationDefaults,
    onUpdateGeneration: (GenerationDefaults) -> Unit
) {
    val colors = GeminiTheme.colors
    var tempSlider by remember(generation.temperature) { mutableFloatStateOf(generation.temperature.toFloat()) }
    var topPSlider by remember(generation.topP) { mutableFloatStateOf(generation.topP.toFloat()) }
    var maxTokensText by remember(generation.maxOutputTokens) {
        mutableStateOf(generation.maxOutputTokens?.toString().orEmpty())
    }
    var systemPromptText by remember(generation.globalSystemPrompt) {
        mutableStateOf(generation.globalSystemPrompt)
    }

    LaunchedEffect(generation) {
        tempSlider = generation.temperature.toFloat()
        topPSlider = generation.topP.toFloat()
        maxTokensText = generation.maxOutputTokens?.toString().orEmpty()
        systemPromptText = generation.globalSystemPrompt
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Sampling parameters
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "采样与输出控制",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )

                // Temperature
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Temperature（随机性）",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                        Text(
                            text = NumberFormatting.formatDecimal(tempSlider, 2),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accentPrimary
                        )
                    }
                    Slider(
                        value = tempSlider,
                        onValueChange = { tempSlider = (it * 20).roundToInt() / 20f },
                        onValueChangeFinished = {
                            val rounded = (tempSlider * 100.0).roundToInt() / 100.0
                            onUpdateGeneration(generation.copy(temperature = rounded))
                        },
                        valueRange = 0f..2f
                    )
                }

                // Top-P
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Top-P（核采样）",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                        Text(
                            text = NumberFormatting.formatDecimal(topPSlider, 2),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accentPrimary
                        )
                    }
                    Slider(
                        value = topPSlider,
                        onValueChange = { topPSlider = (it * 20).roundToInt() / 20f },
                        onValueChangeFinished = {
                            val rounded = (topPSlider * 100.0).roundToInt() / 100.0
                            onUpdateGeneration(generation.copy(topP = rounded))
                        },
                        valueRange = 0f..1f
                    )
                }

                // Max Output Tokens
                OutlinedTextField(
                    value = maxTokensText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() } && input.length <= 7) {
                            maxTokensText = input
                        }
                    },
                    label = { Text("最大输出 Token 数（留空使用模型默认）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Thinking Depth (all 7 mainstream levels)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "默认思考深度",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                Text(
                    text = "覆盖主流模型的全部 7 个思考深度（None / Minimal / Low / Medium / High / XHigh / Max）。切换模型时，不支持的档位将置灰并自动回退到最接近的可用档位。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                ThinkingModeSelectorGrid(
                    selectedMode = generation.thinkingMode,
                    supportedModes = ThinkingMode.entries.toSet(),
                    onSelect = { mode ->
                        onUpdateGeneration(generation.copy(thinkingMode = mode))
                    }
                )
            }
        }

        // Global System Prompt
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "全局系统提示词",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                OutlinedTextField(
                    value = systemPromptText,
                    onValueChange = { systemPromptText = it },
                    placeholder = { Text("例如：请始终使用简洁、结构化的中文回答…") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                val parsedTokens = maxTokensText.trim().toIntOrNull()
                val textChanged = parsedTokens != generation.maxOutputTokens ||
                    systemPromptText != generation.globalSystemPrompt
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = {
                            onUpdateGeneration(
                                generation.copy(
                                    maxOutputTokens = parsedTokens,
                                    globalSystemPrompt = systemPromptText
                                )
                            )
                        },
                        enabled = textChanged
                    ) {
                        Text("保存文本设置")
                    }
                }
            }
        }
    }
}
