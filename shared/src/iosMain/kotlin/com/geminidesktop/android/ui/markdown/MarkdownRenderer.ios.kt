package com.geminidesktop.android.ui.markdown

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry

@OptIn(ExperimentalComposeUiApi::class)
actual fun rewriteMathClipEntryIfNeeded(
    clipEntry: ClipEntry?,
    sentinelToLatex: Map<Char, String>
): ClipEntry? {
    if (clipEntry == null || sentinelToLatex.isEmpty()) return clipEntry
    val rawText = clipEntry.getPlainText() ?: return clipEntry
    val expanded = MathSelectionClipboardMapper.expandSentinels(rawText, sentinelToLatex)
    return if (expanded == rawText) clipEntry else ClipEntry.withPlainText(expanded)
}
