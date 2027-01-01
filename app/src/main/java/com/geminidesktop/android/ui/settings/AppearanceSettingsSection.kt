package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.AppFontPreset
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.BODY_FONT_SIZE_MAX_SP
import com.geminidesktop.android.domain.model.BODY_FONT_SIZE_MIN_SP
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.ThemeTone
import com.geminidesktop.android.domain.model.snapBodyFontSizeSp
import com.geminidesktop.android.ui.chat.DarkComposerPlaceholderColor
import com.geminidesktop.android.ui.chat.LightComposerPlaceholderColor
import com.geminidesktop.android.ui.theme.GeminiColorTokens
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.ui.theme.geminiColorsFor
import com.geminidesktop.android.ui.theme.resolveAppTypography

@Composable
fun AppearanceSettingsSection(
    settings: AppSettings,
    onThemeChange: (ThemeMode) -> Unit,
    onThemeToneChange: (ThemeTone) -> Unit,
    onFontPresetChange: (AppFontPreset) -> Unit,
    onBodyFontSizeChange: (Float) -> Unit
) {
    val colors = GeminiTheme.colors
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (settings.theme) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }

    val lightTokensForActiveTone = geminiColorsFor(settings.themeTone, isDark = false)
    val darkTokensForActiveTone = geminiColorsFor(settings.themeTone, isDark = true)

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // 1. Theme Mode (Light / Dark / System)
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
                ThemeModeCard(
                    title = "浅色",
                    primaryTokens = lightTokensForActiveTone,
                    secondaryTokens = null,
                    selected = settings.theme == ThemeMode.LIGHT,
                    onClick = { onThemeChange(ThemeMode.LIGHT) },
                    modifier = Modifier.weight(1f)
                )
                ThemeModeCard(
                    title = "深色",
                    primaryTokens = darkTokensForActiveTone,
                    secondaryTokens = null,
                    selected = settings.theme == ThemeMode.DARK,
                    onClick = { onThemeChange(ThemeMode.DARK) },
                    modifier = Modifier.weight(1f)
                )
                ThemeModeCard(
                    title = "跟随系统",
                    primaryTokens = lightTokensForActiveTone,
                    secondaryTokens = darkTokensForActiveTone,
                    selected = settings.theme == ThemeMode.SYSTEM,
                    onClick = { onThemeChange(ThemeMode.SYSTEM) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Color Tone (Warm / Neutral / Cool)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "色彩基调",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TonePresetCard(
                    title = "微暖 Warm",
                    subtitle = "Claude 质感",
                    tokens = geminiColorsFor(ThemeTone.WARM, effectiveDark),
                    selected = settings.themeTone == ThemeTone.WARM,
                    onClick = { onThemeToneChange(ThemeTone.WARM) },
                    modifier = Modifier.weight(1f)
                )
                TonePresetCard(
                    title = "中性 Neutral",
                    subtitle = "极简纯灰",
                    tokens = geminiColorsFor(ThemeTone.NEUTRAL, effectiveDark),
                    selected = settings.themeTone == ThemeTone.NEUTRAL,
                    onClick = { onThemeToneChange(ThemeTone.NEUTRAL) },
                    modifier = Modifier.weight(1f)
                )
                TonePresetCard(
                    title = "冷调 Cool",
                    subtitle = "Gemini 科技",
                    tokens = geminiColorsFor(ThemeTone.COOL, effectiveDark),
                    selected = settings.themeTone == ThemeTone.COOL,
                    onClick = { onThemeToneChange(ThemeTone.COOL) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Live 4-layer surface hierarchy preview card
            LiveSurfacePreviewCard(tokens = colors)
        }

        // 3. Font Style (2x2 WYSIWYG preset grid)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "字体风格",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FontPresetCard(
                        preset = AppFontPreset.GOOGLE_SANS,
                        title = "Google 现代",
                        subtitle = "Google Sans + 思源黑体",
                        badge = "推荐",
                        selected = settings.fontPreset == AppFontPreset.GOOGLE_SANS,
                        onClick = { onFontPresetChange(AppFontPreset.GOOGLE_SANS) },
                        modifier = Modifier.weight(1f)
                    )
                    FontPresetCard(
                        preset = AppFontPreset.IBM_PLEX,
                        title = "IBM 极简",
                        subtitle = "IBM Plex Sans SC",
                        selected = settings.fontPreset == AppFontPreset.IBM_PLEX,
                        onClick = { onFontPresetChange(AppFontPreset.IBM_PLEX) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FontPresetCard(
                        preset = AppFontPreset.MISANS,
                        title = "小米 MiSans",
                        subtitle = "MiSans 可变字体",
                        selected = settings.fontPreset == AppFontPreset.MISANS,
                        onClick = { onFontPresetChange(AppFontPreset.MISANS) },
                        modifier = Modifier.weight(1f)
                    )
                    FontPresetCard(
                        preset = AppFontPreset.SYSTEM,
                        title = "跟随系统",
                        subtitle = "手机默认字体",
                        selected = settings.fontPreset == AppFontPreset.SYSTEM,
                        onClick = { onFontPresetChange(AppFontPreset.SYSTEM) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text(
                text = "开源与商用许可：Google Sans Flex / Code、Noto Sans SC、IBM Plex Sans SC / Mono（SIL OFL 1.1 开源）；MiSans VF（小米免费商用授权）。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary
            )
        }

        // 4. Font Size Slider (14.5 ~ 17sp, step 0.5)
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
                            activeTickColor = colors.accentFg,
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
                        color = colors.bgSurfaceElevated,
                        border = BorderStroke(0.8.dp, colors.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "正文字号实时预览：矩阵分解 A = LU 与公式 E = mc² 将按此字号排版。",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = GeminiTheme.bodyFontFamily,
                                fontSize = currentSp.sp,
                                lineHeight = (currentSp * 1.65f).sp
                            ),
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FontPresetCard(
    preset: AppFontPreset,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null
) {
    val colors = GeminiTheme.colors
    val previewTypography = remember(preset) { resolveAppTypography(preset = preset) }
    val previewBodyFamily = previewTypography.bodyFontFamily
    val previewCodeFamily = previewTypography.codeFontFamily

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
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = previewBodyFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!badge.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentPrimary.copy(alpha = 0.14f))
                            .padding(horizontal = 5.dp, vertical = 1.5.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = previewBodyFamily,
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = colors.accentPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.bgSurfaceElevated)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Aa 现代中文 16.5",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = previewBodyFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp
                        ),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "val x = 16.5f",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = previewCodeFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        ),
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = previewBodyFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                ),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ThemeModeCard(
    title: String,
    primaryTokens: GeminiColorTokens,
    secondaryTokens: GeminiColorTokens?,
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
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (secondaryTokens == null) {
                MiniChatThumbnail(
                    tokens = primaryTokens,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                )
            } else {
                // Split Light | Dark preview for System mode using real active tone tokens
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.8.dp, colors.borderDefault, RoundedCornerShape(10.dp))
                ) {
                    MiniChatHalf(
                        tokens = primaryTokens,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    MiniChatHalf(
                        tokens = secondaryTokens,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) colors.textPrimary else colors.textSecondary
            )
        }
    }
}

@Composable
private fun TonePresetCard(
    title: String,
    subtitle: String,
    tokens: GeminiColorTokens,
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
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MiniChatThumbnail(
                tokens = tokens,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = colors.textPrimary,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MiniChatThumbnail(
    tokens: GeminiColorTokens,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.bgCanvas)
            .border(0.8.dp, tokens.borderDefault, RoundedCornerShape(10.dp))
    ) {
        // Left sidebar strip (deepest layer)
        Box(
            modifier = Modifier
                .width(16.dp)
                .fillMaxHeight()
                .background(tokens.bgDrawer)
        )
        // Main canvas with user bubble + elevated composer bar + accent dot
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // User bubble swatch
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .width(26.dp)
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(tokens.bgUserBubble)
            )
            // AI text line swatch
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tokens.textSecondary.copy(alpha = 0.45f))
            )
            // Elevated composer bar with accent send dot
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(tokens.bgSurfaceElevated)
                    .border(0.5.dp, tokens.borderDefault, RoundedCornerShape(6.dp))
                    .padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(tokens.accentPrimary)
                )
            }
        }
    }
}

@Composable
private fun MiniChatHalf(
    tokens: GeminiColorTokens,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(tokens.bgCanvas)
            .padding(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(tokens.accentPrimary)
                .align(Alignment.BottomEnd)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.7f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(tokens.bgUserBubble)
                .align(Alignment.TopStart)
        )
    }
}

@Composable
private fun LiveSurfacePreviewCard(tokens: GeminiColorTokens) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tokens.bgCanvas,
        border = BorderStroke(1.dp, tokens.borderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // User bubble
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tokens.bgUserBubble)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "对比当前基调的层级质感",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textPrimary
                )
            }

            // Frameless AI response with inline code chip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "无外框正文与行内代码",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(tokens.bgInlineCode)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "inline-code",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = GeminiTheme.codeFontFamily),
                        color = tokens.textSecondary
                    )
                }
            }

            // Elevated composer bar preview
            val previewComposerBorder = if (tokens.isDark) tokens.borderDefault else Color(0x12000000)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(tokens.bgSurfaceElevated)
                    .border(0.5.dp, previewComposerBorder, RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "悬浮输入框预览...",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (tokens.isDark) DarkComposerPlaceholderColor else LightComposerPlaceholderColor
                )
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(tokens.accentPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "↑",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentFg
                    )
                }
            }
        }
    }
}
