package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.data.search.cn.CnEngineDiagnostics
import com.geminidesktop.android.data.search.cn.CnEngineStatus
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.CnSearchSettings
import com.geminidesktop.android.domain.util.NumberFormatting
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlin.math.roundToLong

@Composable
fun CnSearchSettingsSection(
    cnSearch: CnSearchSettings,
    engineStatuses: List<CnEngineStatus>,
    resetConfirmed: Boolean,
    onModeChange: (CnSearchMode) -> Unit,
    onEngineToggle: (CnEngineId, Boolean) -> Unit,
    onTimeoutChange: (Long) -> Unit,
    onResetRuntime: () -> Unit,
    onRefreshStatuses: () -> Unit
) {
    val colors = GeminiTheme.colors
    var timeoutSlider by remember(cnSearch.timeoutMs) {
        mutableFloatStateOf(cnSearch.normalizedTimeoutMs.toFloat())
    }

    LaunchedEffect(Unit) {
        onRefreshStatuses()
    }

    LaunchedEffect(cnSearch.timeoutMs) {
        timeoutSlider = cnSearch.normalizedTimeoutMs.toFloat()
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Trigger Mode Card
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
                    text = "触发模式",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                Text(
                    text = "零 API Key 前置并发检索，单轮仅发送 1 次模型请求；全链路 Fail-Open，不破坏 Prompt Caching 前缀。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CnSearchMode.entries.forEach { mode ->
                        val selected = cnSearch.mode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) colors.bgSurfaceActive else colors.bgSurfaceTonal
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.accentPrimary else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onModeChange(mode) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (selected) colors.accentPrimary else colors.textPrimary
                            )
                        }
                    }
                }
            }
        }

        // Engine Status Card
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
                    text = "国内补盲引擎状态",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )

                val displayStatuses = if (engineStatuses.isNotEmpty()) {
                    engineStatuses
                } else {
                    CnEngineDiagnostics.DISPLAY_ORDER.map { engine ->
                        CnEngineStatus(
                            engine = engine,
                            enabled = cnSearch.isEngineEnabled(engine),
                            remainingCooldownMs = 0L
                        )
                    }
                }

                displayStatuses.forEachIndexed { index, status ->
                    if (index > 0) {
                        HorizontalDivider(color = colors.borderSubtle)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = CnEngineDiagnostics.displayName(status.engine),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary
                            )
                            Text(
                                text = status.statusLabel(),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (status.isCoolingDown) {
                                    colors.statusDanger
                                } else {
                                    colors.textSecondary
                                }
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = status.enabled,
                            onCheckedChange = { enabled ->
                                onEngineToggle(status.engine, enabled)
                            }
                        )
                    }
                }

                OutlinedButton(
                    onClick = onResetRuntime,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("重置冷却与 Cookie")
                }

                if (resetConfirmed) {
                    Text(
                        text = "已重置所有引擎冷却状态与 Cookie",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentPrimary
                    )
                }

                Text(
                    text = "提示：开启 VPN/代理时，建议将 weixin.sogou.com、api.bilibili.com、so.toutiao.com、cn.bing.com 设为直连（DIRECT），可大幅降低验证码触发率。",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }

        // Timeout Budget Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.bgSurface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "检索超时预算",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${NumberFormatting.formatDecimal(timeoutSlider / 1000f, 1)} 秒",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accentPrimary
                    )
                }
                Text(
                    text = "达到预算上限时立即收割已完成引擎的部分结果，绝不阻塞模型回复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Slider(
                    value = timeoutSlider,
                    onValueChange = { raw ->
                        val stepped = ((raw / 500f).roundToLong() * 500L)
                            .coerceIn(CnSearchSettings.MIN_TIMEOUT_MS, CnSearchSettings.MAX_TIMEOUT_MS)
                        timeoutSlider = stepped.toFloat()
                    },
                    onValueChangeFinished = {
                        onTimeoutChange(timeoutSlider.roundToLong())
                    },
                    valueRange = CnSearchSettings.MIN_TIMEOUT_MS.toFloat()..CnSearchSettings.MAX_TIMEOUT_MS.toFloat(),
                    steps = 13
                )
            }
        }
    }
}
