package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

/**
 * Pure-Kotlin lightweight PDF text extractor.
 *
 * Handles FlateDecode streams via [java.util.zip.Inflater], `BT`/`ET` text objects,
 * `Tj`/`TJ`/`'`/`"` operators, literal & hex strings, and page boundaries (`--- 第 N 页 ---`).
 * Gracefully falls back to [AttachmentExtractionStatus.BINARY_ONLY] for scanned, image-only,
 * or encrypted PDFs (which Gemini Native can still read directly from raw PDF bytes).
 */
object PdfTextExtractor {

    private const val MAX_INFLATED_STREAM_BYTES = 8 * 1024 * 1024 // 8 MB per stream safety cap
    private val PAGE_MARKER_REGEX = Regex("""/Type\s*/Page(?![a-zA-Z])""")
    private val ENCRYPT_REGEX = Regex("""/Encrypt\b""")

    fun parse(
        bytes: ByteArray,
        maxChars: Int = TextCodeParser.MAX_EXTRACTED_CHARS
    ): ParseResult {
        if (bytes.isEmpty()) {
            return ParseResult(
                text = "",
                status = AttachmentExtractionStatus.BINARY_ONLY
            )
        }

        val latin1 = String(bytes, StandardCharsets.ISO_8859_1)
        if (!latin1.take(1024).contains("%PDF-")) {
            return ParseResult(
                text = "",
                status = AttachmentExtractionStatus.ERROR,
                errorMessage = "Invalid PDF header"
            )
        }

        val estimatedPages = PAGE_MARKER_REGEX.findAll(latin1).count().coerceAtLeast(1)

        if (ENCRYPT_REGEX.containsMatchIn(latin1)) {
            return ParseResult(
                text = "",
                status = AttachmentExtractionStatus.BINARY_ONLY,
                metadata = AttachmentMetadata(pageCount = estimatedPages)
            )
        }

        val pageTexts = mutableListOf<String>()
        var searchPos = 0

        while (searchPos < latin1.length) {
            val streamIdx = latin1.indexOf("stream", searchPos)
            if (streamIdx < 0) break

            // Verify "stream" is followed by \r\n or \n (per PDF spec)
            var dataStart = streamIdx + 6
            if (dataStart < latin1.length && latin1[dataStart] == '\r') {
                dataStart++
                if (dataStart < latin1.length && latin1[dataStart] == '\n') {
                    dataStart++
                }
            } else if (dataStart < latin1.length && latin1[dataStart] == '\n') {
                dataStart++
            } else {
                searchPos = streamIdx + 6
                continue
            }

            val endStreamIdx = latin1.indexOf("endstream", dataStart)
            if (endStreamIdx < 0) break

            // Inspect preceding dictionary header (up to 512 chars back)
            val dictStart = (streamIdx - 512).coerceAtLeast(0)
            val dictHeader = latin1.substring(dictStart, streamIdx)

            // Skip image XObjects
            val isImage = dictHeader.contains("/Subtype") && dictHeader.contains("/Image")
            if (!isImage) {
                var dataEnd = endStreamIdx
                while (dataEnd > dataStart && (bytes[dataEnd - 1] == '\n'.code.toByte() || bytes[dataEnd - 1] == '\r'.code.toByte())) {
                    dataEnd--
                }

                val isFlate = dictHeader.contains("/FlateDecode") || dictHeader.contains("/Fl")
                val rawStreamBytes = bytes.copyOfRange(dataStart, dataEnd)
                val contentBytes = if (isFlate) {
                    inflateSafe(rawStreamBytes)
                } else {
                    rawStreamBytes
                }

                if (contentBytes != null && contentBytes.isNotEmpty()) {
                    val contentStr = String(contentBytes, StandardCharsets.ISO_8859_1)
                    if (contentStr.contains("BT") && contentStr.contains("ET")) {
                        val extracted = extractTextFromContentStream(contentStr).trim()
                        if (extracted.isNotEmpty()) {
                            pageTexts.add(extracted)
                        }
                    }
                }
            }

            searchPos = endStreamIdx + 9
        }

        if (pageTexts.isEmpty()) {
            // Scanned or image-only PDF: Gemini Native can still read raw PDF bytes directly.
            return ParseResult(
                text = "",
                status = AttachmentExtractionStatus.BINARY_ONLY,
                metadata = AttachmentMetadata(pageCount = estimatedPages)
            )
        }

        val combined = buildString {
            pageTexts.forEachIndexed { idx, text ->
                if (idx > 0) append("\n\n")
                append("--- 第 ${idx + 1} 页 ---\n")
                append(text)
            }
        }

        val finalPageCount = maxOf(estimatedPages, pageTexts.size)
        return TextCodeParser.applyTruncation(
            text = combined,
            maxChars = maxChars,
            baseMetadata = AttachmentMetadata(pageCount = finalPageCount)
        )
    }

    private fun inflateSafe(input: ByteArray): ByteArray? {
        if (input.isEmpty()) return null
        return inflateWithMode(input, nowrap = false) ?: inflateWithMode(input, nowrap = true)
    }

    private fun inflateWithMode(input: ByteArray, nowrap: Boolean): ByteArray? {
        val inflater = Inflater(nowrap)
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    total += count
                    if (total > MAX_INFLATED_STREAM_BYTES) {
                        out.write(buf, 0, count - (total - MAX_INFLATED_STREAM_BYTES))
                        break
                    }
                    out.write(buf, 0, count)
                }
            }
            val result = out.toByteArray()
            if (result.isEmpty()) null else result
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun extractTextFromContentStream(stream: String): String {
        val sb = StringBuilder()
        var i = 0
        val len = stream.length
        var inTextBlock = false
        val operands = mutableListOf<PdfToken>()

        while (i < len) {
            val ch = stream[i]
            when {
                ch.isWhitespace() -> i++
                ch == '%' -> {
                    // Comment until end of line
                    while (i < len && stream[i] != '\n' && stream[i] != '\r') i++
                }
                ch == '(' -> {
                    val (str, nextIdx) = readLiteralString(stream, i)
                    if (inTextBlock) operands.add(PdfToken.Str(str))
                    i = nextIdx
                }
                ch == '<' && i + 1 < len && stream[i + 1] != '<' -> {
                    val (str, nextIdx) = readHexString(stream, i)
                    if (inTextBlock) operands.add(PdfToken.Str(str))
                    i = nextIdx
                }
                ch == '<' && i + 1 < len && stream[i + 1] == '<' -> {
                    i += 2
                }
                ch == '>' && i + 1 < len && stream[i + 1] == '>' -> {
                    i += 2
                }
                ch == '[' -> {
                    val (arr, nextIdx) = readArray(stream, i)
                    if (inTextBlock) operands.add(PdfToken.Arr(arr))
                    i = nextIdx
                }
                ch == '/' -> {
                    i++
                    while (i < len && !isDelimiter(stream[i])) i++
                }
                ch == '+' || ch == '-' || ch == '.' || ch.isDigit() -> {
                    val start = i
                    i++
                    while (i < len && (stream[i].isDigit() || stream[i] == '.')) i++
                    if (inTextBlock) {
                        val num = stream.substring(start, i).toDoubleOrNull()
                        if (num != null) operands.add(PdfToken.Num(num))
                    }
                }
                else -> {
                    val start = i
                    while (i < len && !isDelimiter(stream[i])) i++
                    val op = stream.substring(start, i)
                    when (op) {
                        "BT" -> {
                            inTextBlock = true
                            operands.clear()
                        }
                        "ET" -> {
                            inTextBlock = false
                            operands.clear()
                            if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                        }
                        "Tj" -> {
                            if (inTextBlock) {
                                val str = (operands.lastOrNull() as? PdfToken.Str)?.value
                                if (!str.isNullOrEmpty()) sb.append(str)
                                operands.clear()
                            }
                        }
                        "TJ" -> {
                            if (inTextBlock) {
                                val arr = (operands.lastOrNull() as? PdfToken.Arr)?.items
                                if (arr != null) {
                                    for (item in arr) {
                                        when (item) {
                                            is PdfToken.Str -> sb.append(item.value)
                                            is PdfToken.Num -> {
                                                // Negative kerning > 120 thousandths of em usually indicates a word space
                                                if (item.value <= -120.0 && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                                                    sb.append(' ')
                                                }
                                            }
                                            else -> Unit
                                        }
                                    }
                                }
                                operands.clear()
                            }
                        }
                        "'", "\"" -> {
                            if (inTextBlock) {
                                if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                                val str = (operands.lastOrNull() as? PdfToken.Str)?.value
                                if (!str.isNullOrEmpty()) sb.append(str)
                                operands.clear()
                            }
                        }
                        "T*", "Td", "TD" -> {
                            if (inTextBlock && sb.isNotEmpty() && sb.last() != '\n') {
                                sb.append('\n')
                            }
                            operands.clear()
                        }
                        else -> {
                            operands.clear()
                        }
                    }
                }
            }
        }
        return sb.toString()
    }

    private sealed interface PdfToken {
        data class Str(val value: String) : PdfToken
        data class Num(val value: Double) : PdfToken
        data class Arr(val items: List<PdfToken>) : PdfToken
    }

    private fun readLiteralString(s: String, start: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = start + 1
        var depth = 1
        val len = s.length
        while (i < len && depth > 0) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < len -> {
                    val next = s[i + 1]
                    when (next) {
                        'n' -> { sb.append('\n'); i += 2 }
                        'r' -> { sb.append('\r'); i += 2 }
                        't' -> { sb.append('\t'); i += 2 }
                        'b' -> { sb.append('\b'); i += 2 }
                        'f' -> { sb.append('\u000C'); i += 2 }
                        '(', ')', '\\' -> { sb.append(next); i += 2 }
                        '\r' -> {
                            i += 2
                            if (i < len && s[i] == '\n') i++
                        }
                        '\n' -> { i += 2 }
                        in '0'..'7' -> {
                            var oct = 0
                            var digits = 0
                            var j = i + 1
                            while (j < len && digits < 3 && s[j] in '0'..'7') {
                                oct = (oct shl 3) or (s[j] - '0')
                                j++
                                digits++
                            }
                            sb.append((oct and 0xFF).toChar())
                            i = j
                        }
                        else -> { sb.append(next); i += 2 }
                    }
                }
                c == '(' -> { depth++; sb.append(c); i++ }
                c == ')' -> {
                    depth--
                    if (depth > 0) sb.append(c)
                    i++
                }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString() to i
    }

    private fun readHexString(s: String, start: Int): Pair<String, Int> {
        var i = start + 1
        val hex = StringBuilder()
        val len = s.length
        while (i < len && s[i] != '>') {
            val c = s[i]
            if (!c.isWhitespace()) hex.append(c)
            i++
        }
        if (i < len && s[i] == '>') i++
        if (hex.length % 2 == 1) hex.append('0')
        val out = ByteArray(hex.length / 2)
        for (k in out.indices) {
            val hi = Character.digit(hex[k * 2], 16)
            val lo = Character.digit(hex[k * 2 + 1], 16)
            if (hi >= 0 && lo >= 0) {
                out[k] = ((hi shl 4) or lo).toByte()
            }
        }
        val decoded = if (out.size >= 2 && out[0] == 0xFE.toByte() && out[1] == 0xFF.toByte()) {
            String(out, 2, out.size - 2, StandardCharsets.UTF_16BE)
        } else {
            String(out, StandardCharsets.ISO_8859_1)
        }
        return decoded to i
    }

    private fun readArray(s: String, start: Int): Pair<List<PdfToken>, Int> {
        val items = mutableListOf<PdfToken>()
        var i = start + 1
        val len = s.length
        while (i < len && s[i] != ']') {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c == '(' -> {
                    val (str, nextIdx) = readLiteralString(s, i)
                    items.add(PdfToken.Str(str))
                    i = nextIdx
                }
                c == '<' -> {
                    val (str, nextIdx) = readHexString(s, i)
                    items.add(PdfToken.Str(str))
                    i = nextIdx
                }
                c == '+' || c == '-' || c == '.' || c.isDigit() -> {
                    val numStart = i
                    i++
                    while (i < len && (s[i].isDigit() || s[i] == '.')) i++
                    s.substring(numStart, i).toDoubleOrNull()?.let { items.add(PdfToken.Num(it)) }
                }
                else -> i++
            }
        }
        if (i < len && s[i] == ']') i++
        return items to i
    }

    private fun isDelimiter(c: Char): Boolean =
        c.isWhitespace() || c in "()<>[]{}/%"
}
