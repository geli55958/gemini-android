package com.geminidesktop.android.data.files

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.geminidesktop.android.data.files.parsers.DocxParser
import com.geminidesktop.android.data.files.parsers.ParseResult
import com.geminidesktop.android.data.files.parsers.PdfTextExtractor
import com.geminidesktop.android.data.files.parsers.PptxParser
import com.geminidesktop.android.data.files.parsers.TextCodeParser
import com.geminidesktop.android.data.files.parsers.XlsxCsvParser
import com.geminidesktop.android.data.files.parsers.ZipParser
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.domain.model.AttachmentMetadata
import com.geminidesktop.android.domain.model.Limits
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID

/**
 * Storage abstraction bridged to [com.geminidesktop.android.data.storage.BlobStore]
 * in `AppContainer`. Decouples file ingestion from concrete filesystem storage so
 * unit tests can supply an in-memory fake.
 */
interface FileBlobStore {
    suspend fun putRaw(sha256: String, bytes: ByteArray, extension: String)
    suspend fun putExtractedText(sha256: String, text: String)
    suspend fun putThumbnail(sha256: String, pngBytes: ByteArray)
    suspend fun hasExtractedText(sha256: String): Boolean
    suspend fun readExtractedText(sha256: String): String?
}

/**
 * Pure-Kotlin 7-format multi-format file ingestion pipeline.
 *
 * Enforces the 100 MB raw size cap, rejects blocked executable extensions, computes
 * SHA-256 content addresses, stores raw blobs + extracted text + image thumbnails via
 * [FileBlobStore], and produces a ready-to-persist [Attachment] domain model.
 */
class FileIngestionService(
    private val blobStore: FileBlobStore
) {

    suspend fun ingestBytes(
        bytes: ByteArray,
        fileName: String,
        providedMimeType: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): Attachment {
        if (bytes.size.toLong() > Limits.MAX_ATTACHMENT_SIZE_BYTES) {
            throw IllegalArgumentException(
                "File '$fileName' exceeds maximum allowed size of ${Limits.MAX_ATTACHMENT_SIZE_BYTES / (1024 * 1024)} MB"
            )
        }

        val cleanName = fileName.trim().ifEmpty { "untitled" }
        val extension = MimeRegistry.extractExtension(cleanName)
        if (MimeRegistry.isBlockedExecutableExtension(extension)) {
            throw IllegalArgumentException("Blocked executable file type: .$extension")
        }

        val mimeType = MimeRegistry.resolveMimeType(extension, providedMimeType)
        val kind = MimeRegistry.resolveKind(extension, mimeType)
        val sha256 = sha256Hex(bytes)

        blobStore.putRaw(sha256, bytes, extension)

        var hasThumbnail = false
        var parseResult: ParseResult

        when (kind) {
            AttachmentKind.IMAGE -> {
                val thumb = ImageThumbnailer.generateThumbnail(bytes)
                val dimensions = if (thumb != null) {
                    blobStore.putThumbnail(sha256, thumb.pngBytes)
                    hasThumbnail = true
                    thumb.width to thumb.height
                } else {
                    ImageThumbnailer.decodeDimensions(bytes)
                }
                parseResult = ParseResult(
                    text = "",
                    status = AttachmentExtractionStatus.BINARY_ONLY,
                    metadata = dimensions?.let { (w, h) ->
                        AttachmentMetadata(width = w, height = h)
                    }
                )
            }
            AttachmentKind.PDF -> {
                parseResult = PdfTextExtractor.parse(bytes)
            }
            AttachmentKind.DOCX -> {
                parseResult = DocxParser.parse(bytes)
            }
            AttachmentKind.SPREADSHEET -> {
                parseResult = when (extension) {
                    "csv" -> XlsxCsvParser.parseCsv(bytes, delimiter = ',')
                    "tsv" -> XlsxCsvParser.parseCsv(bytes, delimiter = '\t')
                    else -> XlsxCsvParser.parseXlsx(bytes)
                }
            }
            AttachmentKind.PRESENTATION -> {
                parseResult = PptxParser.parse(bytes)
            }
            AttachmentKind.ARCHIVE -> {
                parseResult = if (extension == "zip" || mimeType == "application/zip") {
                    ZipParser.parse(bytes)
                } else {
                    ParseResult(text = "", status = AttachmentExtractionStatus.BINARY_ONLY)
                }
            }
            AttachmentKind.CODE, AttachmentKind.TEXT -> {
                parseResult = TextCodeParser.parse(bytes, extension = extension)
            }
            AttachmentKind.AUDIO, AttachmentKind.VIDEO, AttachmentKind.UNKNOWN -> {
                parseResult = ParseResult(text = "", status = AttachmentExtractionStatus.BINARY_ONLY)
            }
        }

        val extractedText = parseResult.text
        if (extractedText.isNotEmpty()) {
            blobStore.putExtractedText(sha256, extractedText)
        }

        val preview = if (extractedText.isNotEmpty()) {
            extractedText.take(Limits.MAX_PREVIEW_TEXT_CHARS)
        } else {
            null
        }
        val charCount = extractedText.length

        return Attachment(
            id = "att_${UUID.randomUUID()}",
            blobSha256 = sha256,
            name = cleanName,
            extension = extension,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            kind = kind,
            extractionStatus = parseResult.status,
            extractedTextPreview = preview,
            extractedCharCount = charCount,
            estimatedTokens = Limits.estimateTokens(charCount),
            hasThumbnail = hasThumbnail,
            errorMessage = parseResult.errorMessage,
            metadata = parseResult.metadata,
            geminiRemoteRefs = null,
            createdAt = nowMillis
        )
    }

    suspend fun ingestStream(
        inputStream: InputStream,
        fileName: String,
        providedMimeType: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): Attachment {
        val bytes = readStreamBounded(inputStream, Limits.MAX_ATTACHMENT_SIZE_BYTES, fileName)
        return ingestBytes(
            bytes = bytes,
            fileName = fileName,
            providedMimeType = providedMimeType,
            nowMillis = nowMillis
        )
    }

    suspend fun ingestUri(
        contentResolver: ContentResolver,
        uri: Uri,
        fallbackName: String? = null,
        nowMillis: Long = System.currentTimeMillis()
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

    suspend fun ingestTextSnippet(
        text: String,
        title: String = "snippet.txt",
        languageExtension: String = "txt",
        nowMillis: Long = System.currentTimeMillis()
    ): Attachment {
        val ext = languageExtension.trim().lowercase().ifEmpty { "txt" }
        val normalizedTitle = title.trim().ifEmpty { "snippet.$ext" }
        val fileName = if (MimeRegistry.extractExtension(normalizedTitle).isEmpty()) {
            "$normalizedTitle.$ext"
        } else {
            normalizedTitle
        }
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        return ingestBytes(
            bytes = bytes,
            fileName = fileName,
            providedMimeType = MimeRegistry.resolveMimeType(ext),
            nowMillis = nowMillis
        )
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

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val hex = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                hex.append(HEX_CHARS[v ushr 4])
                hex.append(HEX_CHARS[v and 0x0F])
            }
            return hex.toString()
        }

        private const val HEX_CHARS = "0123456789abcdef"
    }
}
