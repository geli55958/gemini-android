package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.domain.model.AttachmentExtractionStatus

/**
 * KMP DOCX parser using [readZipArchive] + [parseXmlElement].
 * Extracts `word/document.xml` paragraphs (with heading levels) and tables as Markdown.
 */
object DocxParser {

    fun parse(
        bytes: ByteArray,
        maxChars: Int = TextCodeParser.MAX_EXTRACTED_CHARS
    ): ParseResult {
        return try {
            val documentXml = readZipEntry(bytes, "word/document.xml")
                ?: return ParseResult(
                    text = "",
                    status = AttachmentExtractionStatus.ERROR,
                    errorMessage = "Missing word/document.xml in DOCX archive"
                )

            val root = parseXmlElement(documentXml)
            val body = findFirstElementByLocalName(root, "body") ?: root

            val blocks = mutableListOf<String>()
            for (elem in body.children) {
                when (elem.localName) {
                    "p" -> {
                        val paragraphText = extractParagraph(elem)
                        if (paragraphText.isNotBlank()) {
                            blocks.add(paragraphText)
                        }
                    }
                    "tbl" -> {
                        val tableMd = extractTable(elem)
                        if (tableMd.isNotBlank()) {
                            blocks.add(tableMd)
                        }
                    }
                }
            }

            val fullText = blocks.joinToString("\n\n").trim()
            TextCodeParser.applyTruncation(text = fullText, maxChars = maxChars)
        } catch (e: Throwable) {
            ParseResult(
                text = "",
                status = AttachmentExtractionStatus.ERROR,
                errorMessage = "DOCX parse error: ${e.message ?: e::class.simpleName}"
            )
        }
    }

    private fun extractParagraph(p: XmlElement): String {
        val sb = StringBuilder()
        var headingLevel = 0

        for (elem in p.children) {
            when (elem.localName) {
                "pPr" -> {
                    val pStyle = findFirstElementByLocalName(elem, "pStyle")
                    val styleVal = pStyle?.attr("val")?.takeIf { it.isNotEmpty() }
                    headingLevel = parseHeadingLevel(styleVal)
                }
                "r", "hyperlink", "ins", "smartTag" -> {
                    collectRunText(elem, sb)
                }
            }
        }

        val text = sb.toString().trim()
        if (text.isEmpty()) return ""
        return if (headingLevel in 1..6) {
            "${"#".repeat(headingLevel)} $text"
        } else {
            text
        }
    }

    private fun collectRunText(node: XmlElement, sb: StringBuilder) {
        for (elem in node.children) {
            when (elem.localName) {
                "t" -> sb.append(elem.textContent)
                "tab" -> sb.append('\t')
                "br", "cr" -> sb.append('\n')
                "r", "hyperlink", "ins", "smartTag" -> collectRunText(elem, sb)
            }
        }
    }

    private fun extractTable(tbl: XmlElement): String {
        val rows = mutableListOf<List<String>>()
        for (elem in tbl.children) {
            if (elem.localName == "tr") {
                val cells = mutableListOf<String>()
                for (cellElem in elem.children) {
                    if (cellElem.localName == "tc") {
                        cells.add(extractCellText(cellElem))
                    }
                }
                if (cells.isNotEmpty()) {
                    rows.add(cells)
                }
            }
        }
        if (rows.isEmpty()) return ""
        val colCount = rows.maxOf { it.size }
        val sb = StringBuilder()
        rows.forEachIndexed { rowIdx, row ->
            sb.append('|')
            for (c in 0 until colCount) {
                val cell = row.getOrElse(c) { "" }
                    .replace("|", "\\|")
                    .replace("\n", " ")
                sb.append(' ').append(cell).append(" |")
            }
            sb.append('\n')
            if (rowIdx == 0) {
                sb.append('|')
                for (c in 0 until colCount) {
                    sb.append(" --- |")
                }
                sb.append('\n')
            }
        }
        return sb.toString().trimEnd()
    }

    private fun extractCellText(tc: XmlElement): String {
        val parts = mutableListOf<String>()
        for (elem in tc.children) {
            if (elem.localName == "p") {
                val pText = extractParagraph(elem)
                if (pText.isNotEmpty()) parts.add(pText)
            }
        }
        return parts.joinToString(" ").trim()
    }

    private fun parseHeadingLevel(styleVal: String?): Int {
        if (styleVal.isNullOrBlank()) return 0
        val lower = styleVal.lowercase()
        val match = Regex("""(?:heading|标题)\s*([1-6])""").find(lower)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    internal fun readZipEntry(bytes: ByteArray, targetName: String): ByteArray? {
        val outcome = readZipArchive(
            zipBytes = bytes,
            shouldExtractContent = { it.equals(targetName, ignoreCase = true) }
        )
        return outcome.entries.firstOrNull { it.name.equals(targetName, ignoreCase = true) }?.bytes
    }

    internal fun findFirstElementByLocalName(root: XmlElement, localName: String): XmlElement? {
        if (root.localName == localName) return root
        for (child in root.children) {
            val found = findFirstElementByLocalName(child, localName)
            if (found != null) return found
        }
        return null
    }
}
