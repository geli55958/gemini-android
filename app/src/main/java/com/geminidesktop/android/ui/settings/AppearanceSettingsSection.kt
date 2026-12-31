package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.BODY_FONT_SIZE_MAX_SP
import com.geminidesktop.android.domain.model.BODY_FONT_SIZE_MIN_SP
import com.geminidesktop.android.domain.model.GlowIntensity
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.snapBodyFontSizeSp
import com.geminidesktop.android.ui.theme.GeminiTheme

@Composable
fun AppearanceSettingsSection(
    settings: AppSettings,
    onThemeChange: (ThemeMode) -> Unit,
    onBodyFontSizeChange: (Float) -> Unit,
    onGlowIntensityChange: (GlowIntensity) -> Unit
) {
    val colors = GeminiTheme.colors

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Theme Mode
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "主题模式",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThemeCard(
                    title = "浅色",
                    previewBg = Color(0xFFFFFFFF),
                    previewAccent = Color(0xFF0B57D0),
                    selected = settings.theme == ThemeMode.LIGHT,
                    onClick = { onThemeChange(ThemeMode.LIGHT) },
                    modifier = Modifier.weight(1f)
                )
                ThemeCard(
                    title = "深色",
                    previewBg = Color(0xFF131314),
                    previewAccent = Color(0xFFA8C7FA),
                    selected = settings.theme == ThemeMode.DARK,
                    onClick = { onThemeChange(ThemeMode.DARK) },
                    modifier = Modifier.weight(1f)
                )
                ThemeCard(
                    title = "跟随系统",
                    previewBg = Color(0xFF282A2C),
                    previewAccent = Color(0xFF8AB4F8),
                    selected = settings.theme == ThemeMode.SYSTEM,
                    onClick = { onThemeChange(ThemeMode.SYSTEM) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Font Size Slider (14.5 ~ 17sp, step 0.5)
        val currentSp = settings.effectiveBodyFontSizeSp()
        val formattedSp = if (currentSp % 1f == 0f) {
            "${currentSp.toInt()}sp"
        } else {
            "${currentSp}sp"
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "正文字号",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                Text(
                    text = formattedSp,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accentPrimary
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.bgSurfaceTonal,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Slider(
                        value = currentSp,
                        onValueChange = { onBodyFontSizeChange(snapBodyFontSizeSp(it)) },
                        valueRange = BODY_FONT_SIZE_MIN_SP..BODY_FONT_SIZE_MAX_SP,
                        steps = 4,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accentPrimary,
                            activeTrackColor = colors.accentPrimary,
                            inactiveTrackColor = colors.borderDefault,
                            activeTickColor = colors.bgSurface,
                            inactiveTickColor = colors.textTertiary.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf("14.5", "15", "15.5", "16", "16.5", "17").forEach { tick ->
                            Text(
                                text = tick,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textTertiary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.bgSurface,
                        border = BorderStroke(0.8.dp, colors.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "正文字号实时预览：矩阵分解 A = LU 与公式 E = mc² 将按此字号排版。",
                            fontSize = currentSp.sp,
                            lineHeight = (currentSp * 1.6f).sp,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        // Ambient Glow
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "底部环境辉光",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )
            Text(
                text = "控制首页底部输入框周围的柔和蓝光氛围效果。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OptionPillCard(
                    title = "标准",
                    subtitle = "推荐",
                    selected = settings.glowIntensity == GlowIntensity.STANDARD,
                    onClick = { onGlowIntensityChange(GlowIntensity.STANDARD) },
                    modifier = Modifier.weight(1f)
                )
                OptionPillCard(
                    title = "柔和",
                    subtitle = "低强度",
                    selected = settings.glowIntensity == GlowIntensity.SOFT,
                    onClick = { onGlowIntensityChange(GlowIntensity.SOFT) },
                    modifier = Modifier.weight(1f)
                )
                OptionPillCard(
                    title = "关闭",
                    subtitle = "纯色背景",
                    selected = settings.glowIntensity == GlowIntensity.OFF,
                    onClick = { onGlowIntensityChange(GlowIntensity.OFF) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ThemeCard(
    title: String,
    previewBg: Color,
    previewAccent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.bgSurfaceActive else colors.bgSurfaceTonal,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.accentPrimary else colors.borderSubtle
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(previewBg)
                    .padding(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(previewAccent)
                        .align(Alignment.BottomEnd)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) colors.accentPrimary else colors.textPrimary
            )
        }
    }
}

@Composable
private fun OptionPillCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.bgSurfaceActive else colors.bgSurfaceTonal,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.accentPrimary else colors.borderSubtle
        )
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) colors.accentPrimary else colors.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) colors.accentPrimary else colors.textSecondary
            )
        }
    }
}
