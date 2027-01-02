package com.geminidesktop.android.data.files

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.util.AppClock

/**
 * Android-specific [ContentResolver] + [Uri] ingestion adapter for [FileIngestionService].
 * Separated from [FileIngestionService] so the core byte ingestion pipeline stays free of
 * `android.*` imports ahead of KMP `:shared` extraction.
 */
suspend fun FileIngestionService.ingestUri(
    contentResolver: ContentResolver,
    uri: Uri,
    fallbackName: String? = null,
    nowMillis: Long = AppClock.nowEpochMillis()
): Attachment {
    val resolvedName = queryDisplayName(contentResolver, uri)
        ?: fallbackName?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "attachment"
    val resolvedMime = try {
        contentResolver.getType(uri)
    } catch (_: Throwable) {
        null
    }
    val stream = contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("Unable to open input stream for URI: $uri")
    return stream.use { input ->
        ingestStream(
            inputStream = input,
            fileName = resolvedName,
            providedMimeType = resolvedMime,
            nowMillis = nowMillis
        )
    }
}

private fun queryDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
    return try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    } catch (_: Throwable) {
        null
    }
}
