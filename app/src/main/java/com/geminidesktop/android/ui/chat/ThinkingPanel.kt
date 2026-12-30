package com.geminidesktop.android.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiMotion
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Claude-style ultra-clean inline collapsible thinking row (`🕒 已思考 2.6s  >`).
 * No heavy outer pill or border when collapsed; expands smoothly into a soft rounded prose card.
 */
@Composable
fun ThinkingPanel(
    thinkingContent: String,
    isThinking: Boolean,
    thinkingDurationMs: Long? = null,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    var expanded by rememberSaveable { mutableStateOf(isThinking) }
    var wasThinking by remember { mutableStateOf(isThinking) }
    var liveElapsedMs by remember { mutableLongStateOf(thinkingDurationMs ?: 0L) }

    LaunchedEffect(isThinking) {
        if (isThinking) {
            expanded = true
            wasThinking = true
            val startTime = System.currentTimeMillis() - liveElapsedMs
            while (true) {
                liveElapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(0L)
                delay(100L)
            }
        } else if (wasThinking) {
            wasThinking = false
            expanded = false
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = GeminiMotion.standardTween(GeminiMotion.DURATION_FAST_MS),
        label = "thinking_chevron_rotation"
    )

    val displayDurationMs = when {
        isThinking -> liveElapsedMs
        thinkingDurationMs != null && thinkingDurationMs > 0L -> thinkingDurationMs
        liveElapsedMs > 0L -> liveElapsedMs
        else -> null
    }

    val headerLabel = when {
        isThinking -> {
            val sec = formatSeconds(displayDurationMs ?: 0L)
            "思考中... $sec"
        }
        displayDurationMs != null -> "已思考 ${formatSeconds(displayDurationMs)}"
        else -> "思考过程"
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Minimal inline header row (no heavy card/border when collapsed)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = if (isThinking) colors.accentPrimary else colors.textTertiary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = headerLabel,
                color = if (isThinking) colors.textPrimary else colors.textSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = if (expanded) "收起思考过程" else "展开思考过程",
                tint = colors.textTertiary,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(chevronRotation)
            )
        }

        // Collapsible muted prose card
        AnimatedVisibility(
            visible = expanded && thinkingContent.isNotBlank(),
            enter = expandVertically(
                animationSpec = GeminiMotion.standardTween(GeminiMotion.DURATION_MEDIUM_MS)
            ) + fadeIn(animationSpec = GeminiMotion.standardTween(GeminiMotion.DURATION_FAST_MS)),
            exit = shrinkVertically(
                animationSpec = GeminiMotion.standardTween(GeminiMotion.DURATION_MEDIUM_MS)
            ) + fadeOut(animationSpec = GeminiMotion.standardTween(GeminiMotion.DURATION_FAST_MS))
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                shape = RoundedCornerShape(14.dp),
                color = colors.bgThinking,
                border = BorderStroke(0.8.dp, colors.borderSubtle)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.accentPrimary.copy(alpha = 0.45f))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    SelectionContainer {
                        Text(
                            text = thinkingContent.trim(),
                            color = colors.textSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp
                        )
                    }
                }
            }
        }
    }
}

internal fun formatSeconds(durationMs: Long): String {
    val seconds = durationMs / 1000.0
    return String.format(Locale.US, "%.1fs", seconds)
}
