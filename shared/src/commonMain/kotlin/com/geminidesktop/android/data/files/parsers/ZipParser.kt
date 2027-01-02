package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.data.files.MimeRegistry
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata

/**
 * KMP safe ZIP archive manifest & inner text/code extractor with strict zip-bomb guards:
 * - Maximum [MAX_ENTRIES] entries inspected (50)
 * - Maximum [MAX_UNCOMPRESSED_BYTES] total uncompressed bytes read (10 MB)
 */
object ZipParser {

    const val MAX_ENTRIES: Int = 50
    const val MAX_UNCOMPRESSED_BYTES: Long = 10L * 1024L * 1024L // 10 MB

    fun parse(
        bytes: ByteArray,
        maxEntries: Int = MAX_ENTRIES,
        maxUncompressedBytes: Long = MAX_UNCOMPRESSED_BYTES,
        maxChars: Int = TextCodeParser.MAX_EXTRACTED_CHARS
    ): ParseResult {
        return try {
            val outcome = readZipArchive(
                zipBytes = bytes,
                maxEntries = maxEntries,
                maxTotalBytes = maxUncompressedBytes,
                shouldExtractContent = { rawName ->
                    val ext = MimeRegistry.extractExtension(sanitizeEntryName(rawName))
                    MimeRegistry.isTextOrCodeExtension(ext) &&
                        !MimeRegistry.isBlockedExecutableExtension(ext)
                }
            )

            val manifestLines = mutableListOf<String>()
            val extractedFiles = mutableListOf<String>()

            for (entry in outcome.entries) {
                val safeName = sanitizeEntryName(entry.name)
                val ext = MimeRegistry.extractExtension(safeName)
                when {
                    entry.skippedDueToSizeCap -> {
                        manifestLines.add("- `$safeName` (skipped: exceeds 10 MB uncompressed limit)")
                    }
                    entry.bytes != null -> {
                        manifestLines.add("- `$safeName` (${entry.bytes.size} bytes)")
                        val parsed = TextCodeParser.parse(entry.bytes, extension = ext, maxChars = 40_000)
                        if (parsed.status == AttachmentExtractionStatus.READY ||
                            parsed.status == AttachmentExtractionStatus.TRUNCATED
                        ) {
                            val lang = MimeRegistry.resolveLanguage(ext).orEmpty()
                            extractedFiles.add("### $safeName\n```$lang\n${parsed.text}\n```")
                        }
                    }
                    else -> {
                        val sizeLabel = if (entry.declaredSize >= 0) "${entry.declaredSize} bytes" else "binary"
                        manifestLines.add("- `$safeName` ($sizeLabel)")
                    }
                }
            }

            val entryCount = outcome.totalFilesSeen
            val sb = StringBuilder()
            sb.append("## Archive Manifest ($entryCount files)\n")
            if (manifestLines.isEmpty()) {
                sb.append("(空压缩包)")
            } else {
                sb.append(manifestLines.joinToString("\n"))
            }
            if (outcome.hitEntryCap) {
                sb.append("\n\n_(压缩包文件数超过上限 $maxEntries，其余条目已省略)_")
            }
            if (outcome.hitSizeCap) {
                sb.append("\n\n_(解压总大小超过安全上限 ${maxUncompressedBytes / (1024 * 1024)} MB，已停止继续解压)_")
            }
            if (extractedFiles.isNotEmpty()) {
                sb.append("\n\n").append(extractedFiles.joinToString("\n\n"))
            }

            TextCodeParser.applyTruncation(
                text = sb.toString(),
                maxChars = maxChars,
                baseMetadata = AttachmentMetadata(archiveFileCount = entryCount)
            )
        } catch (e: Throwable) {
            ParseResult(
                text = "",
                status = AttachmentExtractionStatus.ERROR,
                errorMessage = "ZIP parse error: ${e.message ?: e::class.simpleName}"
            )
        }
    }

    private fun sanitizeEntryName(raw: String): String =
        raw.replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/")
            .ifEmpty { "unnamed" }
}
