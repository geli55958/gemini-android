package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-Kotlin DOCX parser using [ZipInputStream] + [DocumentBuilderFactory].
 * Works identically on both JVM unit tests and Android runtime.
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

            val doc = parseXml(documentXml)
            val body = findFirstElementByLocalName(doc.documentElement, "body")
                ?: doc.documentElement

            val blocks = mutableListOf<String>()
            val children = body.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val elem = node as Element
                when (localNameOf(elem)) {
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

    private fun extractParagraph(p: Element): String {
        val sb = StringBuilder()
        var headingLevel = 0

        val children = p.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            when (localNameOf(elem)) {
                "pPr" -> {
                    val pStyle = findFirstElementByLocalName(elem, "pStyle")
                    val styleVal = pStyle?.getAttributeNS("*", "val")
                        ?.takeIf { it.isNotEmpty() }
                        ?: pStyle?.getAttribute("w:val")
                        ?: pStyle?.getAttribute("val")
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

    private fun collectRunText(node: Element, sb: StringBuilder) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (localNameOf(elem)) {
                "t" -> sb.append(elem.textContent.orEmpty())
                "tab" -> sb.append('\t')
                "br", "cr" -> sb.append('\n')
                "r", "hyperlink", "ins", "smartTag" -> collectRunText(elem, sb)
            }
        }
    }

    private fun extractTable(tbl: Element): String {
        val rows = mutableListOf<List<String>>()
        val children = tbl.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            if (localNameOf(elem) == "tr") {
                val cells = mutableListOf<String>()
                val rowChildren = elem.childNodes
                for (j in 0 until rowChildren.length) {
                    val cellNode = rowChildren.item(j)
                    if (cellNode.nodeType != Node.ELEMENT_NODE) continue
                    val cellElem = cellNode as Element
                    if (localNameOf(cellElem) == "tc") {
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

    private fun extractCellText(tc: Element): String {
        val parts = mutableListOf<String>()
        val children = tc.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            if (localNameOf(elem) == "p") {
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
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.equals(targetName, ignoreCase = true)) {
                    return zis.readBytes()
                }
                entry = zis.nextEntry
            }
        }
        return null
    }

    internal fun parseXml(xmlBytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            try {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            } catch (_: Throwable) {
                // Ignore if unsupported on a specific Android XML parser implementation
            }
            try {
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            } catch (_: Throwable) {
                // Ignore if unsupported
            }
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
    }

    internal fun localNameOf(element: Element): String =
        element.localName ?: element.tagName.substringAfter(':')

    internal fun findFirstElementByLocalName(root: Element, localName: String): Element? {
        if (localNameOf(root) == localName) return root
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val found = findFirstElementByLocalName(node as Element, localName)
                if (found != null) return found
            }
        }
        return null
    }
}
