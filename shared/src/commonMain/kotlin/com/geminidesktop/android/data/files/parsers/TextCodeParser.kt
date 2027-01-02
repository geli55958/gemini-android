package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.data.files.MimeRegistry
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata

/**
 * Unified result returned by all format parsers in the file ingestion pipeline.
 */
data class ParseResult(
    val text: String,
    val status: AttachmentExtractionStatus,
    val truncated: Boolean = false,
    val originalCharCount: Int = text.length,
    val metadata: AttachmentMetadata? = null,
    val errorMessage: String? = null
)

/**
 * KMP text & source-code parser supporting UTF-8 (with BOM stripping), UTF-16 LE/BE,
 * and GBK fallback via [decodeGbkFallback]. Rejects NUL-byte binaries and enforces
 * [MAX_EXTRACTED_CHARS] with a clear truncation notice.
 */
object TextCodeParser {

    const val MAX_EXTRACTED_CHARS: Int = 200_000
    private const val BINARY_PROBE_BYTES: Int = 8_192

    fun parse(
        bytes: ByteArray,
        extension: String = "",
        maxChars: Int = MAX_EXTRACTED_CHARS
    ): ParseResult {
        if (bytes.isEmpty()) {
            return ParseResult(
                text = "",
                status = AttachmentExtractionStatus.READY,
                metadata = MimeRegistry.resolveLanguage(extension)?.let { AttachmentMetadata(language = it) }
            )
        }

        val decoded = decodeBytes(bytes) ?: return ParseResult(
            text = "",
            status = AttachmentExtractionStatus.BINARY_ONLY,
            errorMessage = "Binary content detected (NUL bytes present)"
        )

        val normalized = decoded
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        return applyTruncation(
            text = normalized,
            maxChars = maxChars,
            baseMetadata = MimeRegistry.resolveLanguage(extension)?.let { AttachmentMetadata(language = it) }
        )
    }

    internal fun applyTruncation(
        text: String,
        maxChars: Int = MAX_EXTRACTED_CHARS,
        baseMetadata: AttachmentMetadata? = null
    ): ParseResult {
        val originalLen = text.length
        if (originalLen <= maxChars) {
            return ParseResult(
                text = text,
                status = AttachmentExtractionStatus.READY,
                truncated = false,
                originalCharCount = originalLen,
                metadata = baseMetadata?.copy(truncated = false, originalCharCount = originalLen)
                    ?: AttachmentMetadata(truncated = false, originalCharCount = originalLen)
            )
        }

        val notice = "\n\n[... 内容已截断：原始共 $originalLen 字符，仅保留前 $maxChars 字符 ...]"
        val truncatedText = text.substring(0, maxChars) + notice
        val mergedMeta = (baseMetadata ?: AttachmentMetadata()).copy(
            truncated = true,
            originalCharCount = originalLen
        )
        return ParseResult(
            text = truncatedText,
            status = AttachmentExtractionStatus.TRUNCATED,
            truncated = true,
            originalCharCount = originalLen,
            metadata = mergedMeta
        )
    }

    private fun decodeBytes(bytes: ByteArray): String? {
        // 1. UTF-8 BOM (EF BB BF)
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            if (containsNulByte(bytes, 3)) return null
            return bytes.decodeToString(startIndex = 3, endIndex = bytes.size)
        }

        // 2. UTF-16 LE BOM (FF FE)
        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            return decodeUtf16(bytes, startOffset = 2, bigEndian = false)
        }

        // 3. UTF-16 BE BOM (FE FF)
        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            return decodeUtf16(bytes, startOffset = 2, bigEndian = true)
        }

        // 4. Reject NUL-byte binary files
        if (containsNulByte(bytes, 0)) {
            return null
        }

        // 5. Strict UTF-8 first
        runCatching {
            bytes.decodeToString(throwOnInvalidSequence = true)
        }.getOrNull()?.let { return it }

        // 6. GBK fallback (common for Chinese Windows text/CSV/code files)
        return decodeGbkFallback(bytes) ?: decodeLatin1(bytes)
    }

    internal fun decodeUtf16(bytes: ByteArray, startOffset: Int, bigEndian: Boolean): String {
        val charCount = ((bytes.size - startOffset).coerceAtLeast(0)) / 2
        val chars = CharArray(charCount)
        var i = startOffset
        var outIdx = 0
        while (i + 1 < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            val codeUnit = if (bigEndian) (b0 shl 8) or b1 else b0 or (b1 shl 8)
            chars[outIdx++] = codeUnit.toChar()
            i += 2
        }
        return chars.concatToString()
    }

    internal fun decodeLatin1(bytes: ByteArray): String {
        val chars = CharArray(bytes.size) { idx -> (bytes[idx].toInt() and 0xFF).toChar() }
        return chars.concatToString()
    }

    private fun containsNulByte(bytes: ByteArray, startOffset: Int): Boolean {
        val limit = minOf(bytes.size, startOffset + BINARY_PROBE_BYTES)
        for (i in startOffset until limit) {
            if (bytes[i] == 0.toByte()) return true
        }
        return false
    }
}
