package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.ui.theme.GeminiTheme

private val DisabledBgLight = Color(0xFFF6F7F9)
private val DisabledBorderLight = Color(0xFFECEEF2)
private val DisabledTitleLight = Color(0xFFBDC1C6)
private val DisabledSubtitleLight = Color(0xFFC9CDD2)

private val DisabledBgDark = Color(0xFF1F2022)
private val DisabledTitleDark = Color(0xFF5A5E62)
private val DisabledSubtitleDark = Color(0xFF474B4F)

private val FirstRowModes = listOf(
    ThinkingMode.NONE,
    ThinkingMode.MINIMAL,
    ThinkingMode.LOW,
    ThinkingMode.MEDIUM
)

private val SecondRowModes = listOf(
    ThinkingMode.HIGH,
    ThinkingMode.XHIGH,
    ThinkingMode.MAX
)

/**
 * Balanced 2-row selector showing all 7 mainstream [ThinkingMode] depths.
 * Unsupported modes remain visible in light gray and are non-interactive.
 */
@Composable
fun ThinkingModeSelectorGrid(
    selectedMode: ThinkingMode,
    supportedModes: Set<ThinkingMode>,
    onSelect: (ThinkingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FirstRowModes.forEach { mode ->
                ThinkingModePill(
                    mode = mode,
                    selected = mode == selectedMode,
                    enabled = mode in supportedModes,
                    onClick = { onSelect(mode) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SecondRowModes.forEach { mode ->
                ThinkingModePill(
                    mode = mode,
                    selected = mode == selectedMode,
                    enabled = mode in supportedModes,
                    onClick = { onSelect(mode) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ThinkingModePill(
    mode: ThinkingMode,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val shape = RoundedCornerShape(14.dp)

    val bgColor = when {
        !enabled -> if (colors.isDark) DisabledBgDark else DisabledBgLight
        selected -> colors.bgSurfaceActive
        else -> colors.bgSurfaceTonal
    }
    val borderColor = when {
        !enabled -> if (colors.isDark) colors.borderSubtle.copy(alpha = 0.55f) else DisabledBorderLight
        selected -> colors.accentPrimary.copy(alpha = 0.50f)
        else -> colors.borderDefault
    }
    val titleColor = when {
        !enabled -> if (colors.isDark) DisabledTitleDark else DisabledTitleLight
        selected -> colors.accentPrimary
        else -> colors.textPrimary
    }
    val subtitleColor = when {
        !enabled -> if (colors.isDark) DisabledSubtitleDark else DisabledSubtitleLight
        selected -> colors.accentPrimary.copy(alpha = 0.80f)
        else -> colors.textSecondary
    }

    val interactionModifier = if (enabled) {
        Modifier.clickable(
            role = Role.RadioButton,
            onClick = onClick
        )
    } else {
        Modifier.semantics { disabled() }
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .then(interactionModifier)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = mode.shortLabel(),
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = when {
                    !enabled -> FontWeight.Normal
                    selected -> FontWeight.SemiBold
                    else -> FontWeight.Medium
                }
            ),
            color = titleColor,
            maxLines = 1
        )
        Text(
            text = mode.apiDisplayName,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal
            ),
            color = subtitleColor,
            maxLines = 1
        )
    }
}
