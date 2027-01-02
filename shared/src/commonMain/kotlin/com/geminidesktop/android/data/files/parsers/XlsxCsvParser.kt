package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata

/**
 * KMP XLSX and RFC-4180 CSV/TSV parser.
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
            val sheetXmlMap = mutableMapOf<Int, ByteArray>()

            val outcome = readZipArchive(
                zipBytes = bytes,
                shouldExtractContent = { name ->
                    name.equals("xl/sharedStrings.xml", ignoreCase = true) ||
                        name.equals("xl/workbook.xml", ignoreCase = true) ||
                        SHEET_FILE_REGEX.matches(name)
                }
            )
            for (entry in outcome.entries) {
                val data = entry.bytes ?: continue
                when {
                    entry.name.equals("xl/sharedStrings.xml", ignoreCase = true) -> sharedStringsXml = data
                    entry.name.equals("xl/workbook.xml", ignoreCase = true) -> workbookXml = data
                    else -> {
                        val m = SHEET_FILE_REGEX.matchEntire(entry.name)
                        if (m != null) {
                            m.groupValues[1].toIntOrNull()?.let { sheetXmlMap[it] = data }
                        }
                    }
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

            sheetXmlMap.entries.sortedBy { it.key }.forEachIndexed { pos, (sheetIdx, xmlBytes) ->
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
        val textResult = TextCodeParser.parse(
            bytes,
            extension = if (delimiter == '\t') "tsv" else "csv",
            maxChars = Int.MAX_VALUE
        )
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
                    '\r' -> i++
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
        val root = parseXmlElement(xmlBytes)
        val result = mutableListOf<String>()
        for (elem in root.children) {
            if (elem.localName == "si") {
                val sb = StringBuilder()
                collectAllTextElements(elem, sb)
                result.add(sb.toString())
            }
        }
        return result
    }

    private fun parseWorkbookSheetNames(xmlBytes: ByteArray): List<String> {
        val root = parseXmlElement(xmlBytes)
        val names = mutableListOf<String>()
        collectSheetNames(root, names)
        return names
    }

    private fun collectSheetNames(element: XmlElement, out: MutableList<String>) {
        if (element.localName == "sheet") {
            val name = element.attr("name")
            if (name.isNotBlank()) out.add(name)
            return
        }
        for (child in element.children) {
            collectSheetNames(child, out)
        }
    }

    private fun parseWorksheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val root = parseXmlElement(xmlBytes)
        val sheetData = DocxParser.findFirstElementByLocalName(root, "sheetData")
            ?: return emptyList()

        val rows = mutableListOf<List<String>>()
        for (rowElem in sheetData.children) {
            if (rowElem.localName != "row") continue

            val cellsByCol = mutableMapOf<Int, String>()
            var fallbackCol = 0
            for (cElem in rowElem.children) {
                if (cElem.localName != "c") continue
                val ref = cElem.attr("r")
                val colIdx = parseColumnIndex(ref) ?: fallbackCol
                fallbackCol = colIdx + 1
                cellsByCol[colIdx] = extractCellValue(cElem, sharedStrings)
            }

            if (cellsByCol.isNotEmpty()) {
                val maxCol = cellsByCol.keys.max()
                val rowList = MutableList(maxCol + 1) { col -> cellsByCol[col].orEmpty() }
                if (rowList.any { it.isNotBlank() }) {
                    rows.add(rowList)
                }
            }
        }
        return rows
    }

    private fun extractCellValue(cElem: XmlElement, sharedStrings: List<String>): String {
        val type = cElem.attr("t")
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

    private fun collectAllTextElements(element: XmlElement, sb: StringBuilder) {
        if (element.localName == "t") {
            sb.append(element.textContent)
            return
        }
        for (child in element.children) {
            collectAllTextElements(child, sb)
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
