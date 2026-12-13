package com.geminidesktop.android.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geminidesktop.android.domain.model.SearchHit
import com.geminidesktop.android.domain.model.SearchHitKind
import com.geminidesktop.android.domain.model.SearchScope
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.SearchViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenNotebook: (notebookId: String, tabIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = GeminiTheme.colors
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        SearchTopBar(
            query = uiState.query,
            onQueryChange = viewModel::setQuery,
            onClear = viewModel::clear,
            onBack = onBack,
            focusRequester = focusRequester
        )

        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

        ScopeFilterRow(
            selectedScope = uiState.scope,
            onSelectScope = viewModel::setScope
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                uiState.query.isBlank() -> {
                    SearchEmptyState(
                        title = "搜索你的对话与知识库",
                        subtitle = "支持检索对话标题、消息内容、笔记本、来源与笔记"
                    )
                }

                uiState.isSearching && uiState.results.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = colors.accentPrimary,
                            strokeWidth = 2.5.dp
                        )
                    }
                }

                uiState.results.isEmpty() -> {
                    SearchEmptyState(
                        title = "未找到相关结果",
                        subtitle = "没有匹配“${uiState.query.trim()}”的内容，试试更换关键词或切换筛选范围"
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(
                            items = uiState.results,
                            key = { it.id }
                        ) { hit ->
                            SearchResultRow(
                                hit = hit,
                                query = uiState.query.trim(),
                                onClick = {
                                    when (hit.kind) {
                                        SearchHitKind.CONVERSATION,
                                        SearchHitKind.MESSAGE -> {
                                            hit.conversationId?.let(onOpenConversation)
                                        }

                                        SearchHitKind.NOTEBOOK -> {
                                            hit.notebookId?.let { onOpenNotebook(it, 0) }
                                        }

                                        SearchHitKind.SOURCE -> {
                                            hit.notebookId?.let { onOpenNotebook(it, 0) }
                                        }

                                        SearchHitKind.NOTE -> {
                                            hit.notebookId?.let { onOpenNotebook(it, 2) }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    focusRequester: FocusRequester
) {
    val colors = GeminiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = colors.textPrimary
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "搜索对话、笔记本、来源与笔记...",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        color = colors.textSecondary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 16.sp,
                    color = colors.textPrimary
                ),
                cursorBrush = SolidColor(colors.accentPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
            )
        }

        if (query.isNotEmpty()) {
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清空",
                    tint = colors.textSecondary
                )
            }
        } else {
            Spacer(modifier = Modifier.width(12.dp))
        }
    }
}

@Composable
private fun ScopeFilterRow(
    selectedScope: SearchScope,
    onSelectScope: (SearchScope) -> Unit
) {
    val colors = GeminiTheme.colors
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(SearchScope.entries) { scope ->
            val selected = scope == selectedScope
            FilterChip(
                selected = selected,
                onClick = { onSelectScope(scope) },
                label = {
                    Text(
                        text = scope.displayLabel(),
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                    )
                },
                shape = RoundedCornerShape(20.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.bgSurfaceTonal,
                    labelColor = colors.textSecondary,
                    selectedContainerColor = colors.bgSurfaceActive,
                    selectedLabelColor = colors.accentPrimary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = Color.Transparent,
                    selectedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@Composable
private fun SearchResultRow(
    hit: SearchHit,
    query: String,
    onClick: () -> Unit
) {
    val colors = GeminiTheme.colors
    val highlightedTitle = remember(hit.title, query, colors.accentPrimary, colors.bgSurfaceActive) {
        buildHighlightedText(
            text = hit.title.ifBlank { hit.kind.fallbackTitle() },
            query = query,
            highlightColor = colors.accentPrimary,
            highlightBackground = colors.bgSurfaceActive
        )
    }
    val highlightedSnippet = remember(hit.snippet, query, colors.accentPrimary, colors.bgSurfaceActive) {
        buildHighlightedText(
            text = hit.snippet,
            query = query,
            highlightColor = colors.accentPrimary,
            highlightBackground = colors.bgSurfaceActive
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceTonal),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = hit.kind.icon(),
                contentDescription = hit.kind.displayLabel(),
                tint = colors.accentPrimary,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = highlightedTitle,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = formatRelativeTime(hit.updatedAt),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        color = colors.textTertiary
                    ),
                    maxLines = 1
                )
            }

            if (hit.snippet.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = highlightedSnippet,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.textSecondary
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SearchEmptyState(
    title: String,
    subtitle: String
) {
    val colors = GeminiTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceTonal),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary
            ),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.textSecondary
            ),
            textAlign = TextAlign.Center
        )
    }
}

private fun SearchScope.displayLabel(): String = when (this) {
    SearchScope.ALL -> "全部"
    SearchScope.CONVERSATIONS -> "对话"
    SearchScope.MESSAGES -> "消息"
    SearchScope.NOTEBOOKS -> "笔记本"
    SearchScope.SOURCES_NOTES -> "来源/笔记"
}

private fun SearchHitKind.displayLabel(): String = when (this) {
    SearchHitKind.CONVERSATION -> "对话"
    SearchHitKind.MESSAGE -> "消息"
    SearchHitKind.NOTEBOOK -> "笔记本"
    SearchHitKind.SOURCE -> "来源"
    SearchHitKind.NOTE -> "笔记"
}

private fun SearchHitKind.fallbackTitle(): String = when (this) {
    SearchHitKind.CONVERSATION -> "未命名对话"
    SearchHitKind.MESSAGE -> "对话消息"
    SearchHitKind.NOTEBOOK -> "未命名笔记本"
    SearchHitKind.SOURCE -> "未命名来源"
    SearchHitKind.NOTE -> "未命名笔记"
}

private fun SearchHitKind.icon(): ImageVector = when (this) {
    SearchHitKind.CONVERSATION -> Icons.Outlined.ChatBubbleOutline
    SearchHitKind.MESSAGE -> Icons.Outlined.Forum
    SearchHitKind.NOTEBOOK -> Icons.Outlined.MenuBook
    SearchHitKind.SOURCE -> Icons.Outlined.Description
    SearchHitKind.NOTE -> Icons.Outlined.StickyNote2
}

private fun buildHighlightedText(
    text: String,
    query: String,
    highlightColor: Color,
    highlightBackground: Color
): AnnotatedString {
    if (query.isBlank() || text.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var startIndex = 0
        while (startIndex < text.length) {
            val matchIndex = text.indexOf(query, startIndex = startIndex, ignoreCase = true)
            if (matchIndex < 0) break
            val endIndex = matchIndex + query.length
            addStyle(
                style = SpanStyle(
                    color = highlightColor,
                    background = highlightBackground,
                    fontWeight = FontWeight.SemiBold
                ),
                start = matchIndex,
                end = endIndex
            )
            startIndex = endIndex
        }
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1L -> "刚刚"
        minutes < 60L -> "${minutes}分钟前"
        hours < 24L -> "${hours}小时前"
        days < 7L -> "${days}天前"
        else -> SimpleDateFormat("MM/dd", Locale.getDefault()).format(Date(timestampMs))
    }
}
