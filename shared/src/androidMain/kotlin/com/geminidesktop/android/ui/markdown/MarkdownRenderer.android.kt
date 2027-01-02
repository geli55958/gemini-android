package com.geminidesktop.android.ui.markdown

import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.toClipEntry

actual fun rewriteMathClipEntryIfNeeded(
    clipEntry: ClipEntry?,
    sentinelToLatex: Map<Char, String>
): ClipEntry? {
    if (clipEntry == null || sentinelToLatex.isEmpty()) return clipEntry
    val clipData = clipEntry.clipData
    val rawText = if (clipData.itemCount > 0) {
        clipData.getItemAt(0)?.text?.toString()
    } else {
        null
    } ?: return clipEntry
    val expanded = MathSelectionClipboardMapper.expandSentinels(rawText, sentinelToLatex)
    if (expanded == rawText) return clipEntry
    val label = clipData.description?.label ?: "text"
    return ClipData.newPlainText(label, expanded).toClipEntry()
}
