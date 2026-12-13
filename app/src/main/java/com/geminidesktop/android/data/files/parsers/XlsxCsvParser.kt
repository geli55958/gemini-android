package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Pure-Kotlin XLSX and RFC-4180 CSV/TSV parser.
 * Converts sheets/tables to Markdown tables capped at [DEFAULT_MAX_ROWS_PER_SHEET] rows per sheet.
 */
object XlsxCsvParser {

    const val DEFAULT_MAX_ROWS_PER_SHEET: Int = 500
    private val SHEET_FILE_REGEX = Regex("""^xl/worksheets/sheet(\d+)\.xml$""", RegexOption.IGNORE_CASE)

    fun parseXlsx(
        bytes: ByteArray,
        maxRowsPerSheet: Int = DEFAULT_MAX_ROWS_PER_SHEET,
        maxChars: Int = TextCodeParser.MAX_EXTRACTED_CHARS
    ): ParseResult {
        return try {
            var sharedStringsXml: ByteArray? = null
            var workbookXml: ByteArray? = null
            val sheetXmlMap = sortedMapOf<Int, ByteArray>()

            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name
                        when {
                            name.equals("xl/sharedStrings.xml", ignoreCase = true) -> {
                                sharedStringsXml = zis.readBytes()
                            }
                            name.equals("xl/workbook.xml", ignoreCase = true) -> {
                                workbookXml = zis.readBytes()
                            }
                            else -> {
                                val m = SHEET_FILE_REGEX.matchEntire(name)
                                if (m != null) {
                                    val idx = m.groupValues[1].toIntOrNull()
                                    if (idx != null) sheetXmlMap[idx] = zis.readBytes()
                                }
                            }
                        }
                    }
                    entry = zis.nextEntry
                }
            }

            if (sheetXmlMap.isEmpty()) {
                return ParseResult(
                    text = "",
                    status = AttachmentExtractionStatus.ERROR,
                    errorMessage = "No worksheets found in XLSX archive"
                )
            }

            val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) } ?: emptyList()
            val workbookSheetNames = workbookXml?.let { parseWorkbookSheetNames(it) } ?: emptyList()

            val resolvedNames = mutableListOf<String>()
            val sections = mutableListOf<String>()
            var totalRowsAllSheets = 0

            sheetXmlMap.entries.forEachIndexed { pos, (sheetIdx, xmlBytes) ->
                val sheetName = workbookSheetNames.getOrNull(pos) ?: "Sheet $sheetIdx"
                resolvedNames.add(sheetName)
                val rows = parseWorksheetRows(xmlBytes, sharedStrings)
                totalRowsAllSheets += rows.size
                val mdTable = renderMarkdownTable(rows, maxRowsPerSheet)
                sections.add("## $sheetName\n$mdTable")
            }

            val fullText = sections.joinToString("\n\n").trim()
            TextCodeParser.applyTruncation(
                text = fullText,
                maxChars = maxChars,
                baseMetadata = AttachmentMetadata(
                    sheetNames = resolvedNames,
                    totalRows = totalRowsAllSheets
                )
            )
        } catch (e: Throwable) {
            ParseResult(
                text = "",
                status = AttachmentExtractionStatus.ERROR,
                errorMessage = "XLSX parse error: ${e.message ?: e::class.simpleName}"
            )
        }
    }

    fun parseCsv(
        bytes: ByteArray,
        delimiter: Char = ',',
        maxRows: Int = DEFAULT_MAX_ROWS_PER_SHEET,
        maxChars: Int = TextCodeParser.MAX_EXTRACTED_CHARS
    ): ParseResult {
        val textResult = TextCodeParser.parse(bytes, extension = if (delimiter == '\t') "tsv" else "csv", maxChars = Int.MAX_VALUE)
        if (textResult.status == AttachmentExtractionStatus.BINARY_ONLY ||
            textResult.status == AttachmentExtractionStatus.ERROR
        ) {
            return textResult
        }

        val rows = parseRfc4180(textResult.text, delimiter)
        val mdTable = renderMarkdownTable(rows, maxRows)
        return TextCodeParser.applyTruncation(
            text = mdTable,
            maxChars = maxChars,
            baseMetadata = AttachmentMetadata(totalRows = rows.size)
        )
    }

    internal fun parseRfc4180(input: String, delimiter: Char): List<List<String>> {
        if (input.isEmpty()) return emptyList()
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = input.length

        while (i < len) {
            val c = input[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                    } else {
                        inQuotes = false
                        i++
                    }
                } else {
                    field.append(c)
                    i++
                }
            } else {
                when (c) {
                    '"' -> {
                        if (field.isEmpty()) {
                            inQuotes = true
                        } else {
                            field.append(c)
                        }
                        i++
                    }
                    delimiter -> {
                        currentRow.add(field.toString())
                        field.clear()
                        i++
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.clear()
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows.add(currentRow)
                        }
                        currentRow = mutableListOf()
                        i++
                    }
                    '\r' -> {
                        i++
                    }
                    else -> {
                        field.append(c)
                        i++
                    }
                }
            }
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotEmpty() }) {
                rows.add(currentRow)
            }
        }
        return rows
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val doc = DocxParser.parseXml(xmlBytes)
        val result = mutableListOf<String>()
        val root = doc.documentElement
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            if (DocxParser.localNameOf(elem) == "si") {
                val sb = StringBuilder()
                collectAllTextElements(elem, sb)
                result.add(sb.toString())
            }
        }
        return result
    }

    private fun parseWorkbookSheetNames(xmlBytes: ByteArray): List<String> {
        val doc = DocxParser.parseXml(xmlBytes)
        val names = mutableListOf<String>()
        collectSheetNames(doc.documentElement, names)
        return names
    }

    private fun collectSheetNames(element: Element, out: MutableList<String>) {
        if (DocxParser.localNameOf(element) == "sheet") {
            val name = element.getAttribute("name")
            if (name.isNotBlank()) out.add(name)
            return
        }
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                collectSheetNames(node as Element, out)
            }
        }
    }

    private fun parseWorksheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val doc = DocxParser.parseXml(xmlBytes)
        val sheetData = DocxParser.findFirstElementByLocalName(doc.documentElement, "sheetData")
            ?: return emptyList()

        val rows = mutableListOf<List<String>>()
        val rowNodes = sheetData.childNodes
        for (i in 0 until rowNodes.length) {
            val node = rowNodes.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val rowElem = node as Element
            if (DocxParser.localNameOf(rowElem) != "row") continue

            val cellsByCol = sortedMapOf<Int, String>()
            var fallbackCol = 0
            val cellNodes = rowElem.childNodes
            for (j in 0 until cellNodes.length) {
                val cNode = cellNodes.item(j)
                if (cNode.nodeType != Node.ELEMENT_NODE) continue
                val cElem = cNode as Element
                if (DocxParser.localNameOf(cElem) != "c") continue

                val ref = cElem.getAttribute("r")
                val colIdx = parseColumnIndex(ref) ?: fallbackCol
                fallbackCol = colIdx + 1

                val value = extractCellValue(cElem, sharedStrings)
                cellsByCol[colIdx] = value
            }

            if (cellsByCol.isNotEmpty()) {
                val maxCol = cellsByCol.lastKey()
                val rowList = MutableList(maxCol + 1) { col -> cellsByCol[col].orEmpty() }
                if (rowList.any { it.isNotBlank() }) {
                    rows.add(rowList)
                }
            }
        }
        return rows
    }

    private fun extractCellValue(cElem: Element, sharedStrings: List<String>): String {
        val type = cElem.getAttribute("t")
        return when (type) {
            "s" -> {
                val v = DocxParser.findFirstElementByLocalName(cElem, "v")?.textContent?.trim()?.toIntOrNull()
                if (v != null && v in sharedStrings.indices) sharedStrings[v] else ""
            }
            "inlineStr" -> {
                val isElem = DocxParser.findFirstElementByLocalName(cElem, "is")
                if (isElem != null) {
                    val sb = StringBuilder()
                    collectAllTextElements(isElem, sb)
                    sb.toString()
                } else {
                    ""
                }
            }
            "b" -> {
                val v = DocxParser.findFirstElementByLocalName(cElem, "v")?.textContent?.trim()
                if (v == "1") "TRUE" else "FALSE"
            }
            else -> {
                DocxParser.findFirstElementByLocalName(cElem, "v")?.textContent?.trim().orEmpty()
            }
        }
    }

    private fun collectAllTextElements(element: Element, sb: StringBuilder) {
        if (DocxParser.localNameOf(element) == "t") {
            sb.append(element.textContent.orEmpty())
            return
        }
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                collectAllTextElements(node as Element, sb)
            }
        }
    }

    private fun parseColumnIndex(cellRef: String?): Int? {
        if (cellRef.isNullOrBlank()) return null
        var col = 0
        var hasLetters = false
        for (c in cellRef) {
            if (c in 'A'..'Z') {
                col = col * 26 + (c - 'A' + 1)
                hasLetters = true
            } else if (c in 'a'..'z') {
                col = col * 26 + (c - 'a' + 1)
                hasLetters = true
            } else {
                break
            }
        }
        return if (hasLetters) col - 1 else null
    }

    private fun renderMarkdownTable(rows: List<List<String>>, maxRows: Int): String {
        if (rows.isEmpty()) return "(空表格)"
        val visibleRows = rows.take(maxRows)
        val colCount = visibleRows.maxOf { it.size }.coerceAtLeast(1)
        val sb = StringBuilder()

        visibleRows.forEachIndexed { idx, row ->
            sb.append('|')
            for (c in 0 until colCount) {
                val cell = row.getOrElse(c) { "" }
                    .replace("|", "\\|")
                    .replace("\n", " ")
                    .trim()
                sb.append(' ').append(cell).append(" |")
            }
            sb.append('\n')
            if (idx == 0) {
                sb.append('|')
                for (c in 0 until colCount) {
                    sb.append(" --- |")
                }
                sb.append('\n')
            }
        }

        if (rows.size > maxRows) {
            val omitted = rows.size - maxRows
            sb.append("\n_(已省略其余 $omitted 行，共 ${rows.size} 行)_")
        }
        return sb.toString().trimEnd()
    }
}
