package com.geminidesktop.android.ui.chat

import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.geminidesktop.android.data.search.cn.CnEngineDiagnostics
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Compact tri-state chip above the main chat composer for controlling domestic blindspot search.
 */
@Composable
fun CnSearchChip(
    mode: CnSearchMode,
    onSelected: (CnSearchMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    var open by remember { mutableStateOf(false) }
    val active = mode != CnSearchMode.OFF
    val label = when (mode) {
        CnSearchMode.OFF -> "国内补盲：关"
        CnSearchMode.AUTO -> "国内补盲：智能"
        CnSearchMode.ALWAYS -> "国内补盲：开"
    }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClick = { open = true }
                ),
            shape = CircleShape,
            color = if (active) colors.bgSurfaceActive else colors.bgFloatingPill,
            shadowElevation = if (colors.isDark) 6.dp else 4.dp,
            border = BorderStroke(
                width = 0.8.dp,
                color = if (active) colors.accentPrimary.copy(alpha = 0.32f) else colors.borderDefault
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.TravelExplore,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (active) colors.accentPrimary else colors.textSecondary
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = if (active) colors.accentPrimary else colors.textSecondary
                )
            }
        }

        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.bgSurface
        ) {
            CnSearchMode.entries.forEach { entry ->
                val subtitle = when (entry) {
                    CnSearchMode.OFF -> "仅使用模型与原生搜索"
                    CnSearchMode.AUTO -> "本地规则识别中文查询自动补盲"
                    CnSearchMode.ALWAYS -> "每轮强制检索国内来源"
                }
                val selected = entry == mode
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = entry.label,
                                color = if (selected) colors.accentPrimary else colors.textPrimary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    },
                    onClick = {
                        open = false
                        onSelected(entry)
                    }
                )
            }
        }
    }
}

/**
 * Collapsible domestic blindspot sources card rendered above the assistant's ThinkingPanel.
 * Collapsed by default; clicking any row opens the original URL in the system browser
 * (never pre-resolving Sogou WeChat single-use `/link?...` redirects).
 */
@Composable
fun CnSourcesCard(
    sources: List<CnSearchHit>,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    var expanded by remember(sources) { mutableStateOf(false) }
    val context = LocalContext.current

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.bgMathBlock,
        border = BorderStroke(0.8.dp, colors.borderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.TravelExplore,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = colors.textSecondary
                )
                Text(
                    text = "国内补盲 · ${sources.size} 条来源",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起来源" else "展开来源",
                    modifier = Modifier.size(18.dp),
                    tint = colors.textSecondary
                )
            }

            if (expanded) {
                HorizontalDivider(color = colors.borderSubtle)
                sources.forEachIndexed { index, hit ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = colors.borderSubtle.copy(alpha = 0.7f),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openExternalUrl(context, hit.url) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(
                                        SpanStyle(
                                            color = colors.accentPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    ) {
                                        append(CnEngineDiagnostics.shortTag(hit.engine))
                                    }
                                    append(' ')
                                    append(hit.title)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaLine = listOf(hit.sourceName, hit.publishedHint)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (metaLine.isNotEmpty()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "打开原链接",
                            modifier = Modifier.size(14.dp),
                            tint = colors.textTertiary
                        )
                    }
                }
            }
        }
    }
}

internal fun openExternalUrl(context: Context, rawUrl: String) {
    val trimmed = rawUrl.trim()
    if (!trimmed.startsWith("http://", ignoreCase = true) &&
        !trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, trimmed.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
