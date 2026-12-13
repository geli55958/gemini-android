package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.data.files.MimeRegistry
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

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
 * Pure-Kotlin text & source-code parser supporting UTF-8 (with BOM stripping),
 * UTF-16 LE/BE, and GBK fallback. Rejects NUL-byte binaries and enforces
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
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }

        // 2. UTF-16 LE BOM (FF FE)
        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }

        // 3. UTF-16 BE BOM (FE FF)
        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }

        // 4. Reject NUL-byte binary files
        if (containsNulByte(bytes, 0)) {
            return null
        }

        // 5. Strict UTF-8 first
        try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            // Fall through to GBK
        }

        // 6. GBK fallback (common for Chinese Windows text/CSV/code files)
        return try {
            val gbk = Charset.forName("GBK")
            String(bytes, gbk)
        } catch (_: Throwable) {
            String(bytes, StandardCharsets.ISO_8859_1)
        }
    }

    private fun containsNulByte(bytes: ByteArray, startOffset: Int): Boolean {
        val limit = minOf(bytes.size, startOffset + BINARY_PROBE_BYTES)
        for (i in startOffset until limit) {
            if (bytes[i] == 0.toByte()) return true
        }
        return false
    }
}
