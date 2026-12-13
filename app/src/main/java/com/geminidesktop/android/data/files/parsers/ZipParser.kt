package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.data.files.MimeRegistry
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * Safe ZIP archive manifest & inner text/code extractor with strict zip-bomb guards:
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
            val manifestLines = mutableListOf<String>()
            val extractedFiles = mutableListOf<String>()
            var entryCount = 0
            var totalUncompressedRead = 0L
            var hitEntryCap = false
            var hitSizeCap = false

            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        entryCount++
                        if (entryCount > maxEntries) {
                            hitEntryCap = true
                            break
                        }

                        val safeName = sanitizeEntryName(entry.name)
                        val ext = MimeRegistry.extractExtension(safeName)
                        val canExtractText = MimeRegistry.isTextOrCodeExtension(ext) &&
                            !MimeRegistry.isBlockedExecutableExtension(ext)

                        if (canExtractText && !hitSizeCap) {
                            val remainingBudget = (maxUncompressedBytes - totalUncompressedRead).coerceAtLeast(0L)
                            val entryBytes = readBounded(zis, remainingBudget)
                            if (entryBytes == null) {
                                hitSizeCap = true
                                manifestLines.add("- `$safeName` (skipped: exceeds 10 MB uncompressed limit)")
                            } else {
                                totalUncompressedRead += entryBytes.size
                                manifestLines.add("- `$safeName` (${entryBytes.size} bytes)")
                                val parsed = TextCodeParser.parse(entryBytes, extension = ext, maxChars = 40_000)
                                if (parsed.status == AttachmentExtractionStatus.READY ||
                                    parsed.status == AttachmentExtractionStatus.TRUNCATED
                                ) {
                                    val lang = MimeRegistry.resolveLanguage(ext).orEmpty()
                                    extractedFiles.add(
                                        "### $safeName\n```$lang\n${parsed.text}\n```"
                                    )
                                }
                            }
                        } else {
                            val sizeLabel = if (entry.size >= 0) "${entry.size} bytes" else "binary"
                            manifestLines.add("- `$safeName` ($sizeLabel)")
                        }
                    }
                    entry = zis.nextEntry
                }
            }

            val sb = StringBuilder()
            sb.append("## Archive Manifest ($entryCount files)\n")
            if (manifestLines.isEmpty()) {
                sb.append("(空压缩包)")
            } else {
                sb.append(manifestLines.joinToString("\n"))
            }
            if (hitEntryCap) {
                sb.append("\n\n_(压缩包文件数超过上限 $maxEntries，其余条目已省略)_")
            }
            if (hitSizeCap) {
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

    private fun readBounded(zis: ZipInputStream, maxBytes: Long): ByteArray? {
        if (maxBytes <= 0L) return null
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                return null
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun sanitizeEntryName(raw: String): String =
        raw.replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/")
            .ifEmpty { "unnamed" }
}
