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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.GlowIntensity
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.ui.theme.GeminiTheme

@Composable
fun AppearanceSettingsSection(
    settings: AppSettings,
    onThemeChange: (ThemeMode) -> Unit,
    onFontSizeChange: (FontSizeScale) -> Unit,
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

        // Font Size
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "正文字号",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OptionPillCard(
                    title = "小",
                    subtitle = "14sp",
                    selected = settings.fontSize == FontSizeScale.SM,
                    onClick = { onFontSizeChange(FontSizeScale.SM) },
                    modifier = Modifier.weight(1f)
                )
                OptionPillCard(
                    title = "中",
                    subtitle = "15.5sp",
                    selected = settings.fontSize == FontSizeScale.MD,
                    onClick = { onFontSizeChange(FontSizeScale.MD) },
                    modifier = Modifier.weight(1f)
                )
                OptionPillCard(
                    title = "大",
                    subtitle = "17sp",
                    selected = settings.fontSize == FontSizeScale.LG,
                    onClick = { onFontSizeChange(FontSizeScale.LG) },
                    modifier = Modifier.weight(1f)
                )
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
