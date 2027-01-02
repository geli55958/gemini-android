package com.geminidesktop.android.data.files

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.util.AppClock
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Android/JVM [InputStream] + [ContentResolver]/[Uri] ingestion adapters for [FileIngestionService].
 */
suspend fun FileIngestionService.ingestStream(
    inputStream: InputStream,
    fileName: String,
    providedMimeType: String? = null,
    nowMillis: Long = AppClock.nowEpochMillis()
): Attachment {
    val bytes = readStreamBounded(inputStream, Limits.MAX_ATTACHMENT_SIZE_BYTES, fileName)
    return ingestBytes(
        bytes = bytes,
        fileName = fileName,
        providedMimeType = providedMimeType,
        nowMillis = nowMillis
    )
}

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

private fun readStreamBounded(
    inputStream: InputStream,
    maxBytes: Long,
    fileName: String
): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val read = inputStream.read(buf)
        if (read <= 0) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException(
                "File '$fileName' exceeds maximum allowed size of ${maxBytes / (1024 * 1024)} MB"
            )
        }
        out.write(buf, 0, read)
    }
    return out.toByteArray()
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
