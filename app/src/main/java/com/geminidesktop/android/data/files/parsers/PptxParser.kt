package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Pure-Kotlin PPTX parser using [ZipInputStream] + [javax.xml.parsers.DocumentBuilderFactory].
 * Reads `ppt/slides/slide*.xml` and `ppt/notesSlides/notesSlide*.xml` `<a:t>` runs in slide order.
 */
object PptxParser {

    private val SLIDE_REGEX = Regex("""^ppt/slides/slide(\d+)\.xml$""", RegexOption.IGNORE_CASE)
    private val NOTES_REGEX = Regex("""^ppt/notesSlides/notesSlide(\d+)\.xml$""", RegexOption.IGNORE_CASE)

    fun parse(
        bytes: ByteArray,
        maxChars: Int = TextCodeParser.MAX_EXTRACTED_CHARS
    ): ParseResult {
        return try {
            val slides = sortedMapOf<Int, ByteArray>()
            val notes = sortedMapOf<Int, ByteArray>()

            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name
                        val slideMatch = SLIDE_REGEX.matchEntire(name)
                        if (slideMatch != null) {
                            val idx = slideMatch.groupValues[1].toIntOrNull()
                            if (idx != null) slides[idx] = zis.readBytes()
                        } else {
                            val notesMatch = NOTES_REGEX.matchEntire(name)
                            if (notesMatch != null) {
                                val idx = notesMatch.groupValues[1].toIntOrNull()
                                if (idx != null) notes[idx] = zis.readBytes()
                            }
                        }
                    }
                    entry = zis.nextEntry
                }
            }

            if (slides.isEmpty()) {
                return ParseResult(
                    text = "",
                    status = AttachmentExtractionStatus.ERROR,
                    errorMessage = "No slides found in PPTX archive"
                )
            }

            val sections = mutableListOf<String>()
            for ((slideNum, slideXml) in slides) {
                val slideText = extractSlideText(slideXml)
                val noteText = notes[slideNum]?.let { extractSlideText(it) }.orEmpty()

                val section = buildString {
                    append("## Slide ").append(slideNum).append('\n')
                    if (slideText.isNotBlank()) {
                        append(slideText)
                    } else {
                        append("(无文本内容)")
                    }
                    if (noteText.isNotBlank()) {
                        append("\n\n> Notes: ").append(noteText.replace("\n", "\n> "))
                    }
                }
                sections.add(section)
            }

            val fullText = sections.joinToString("\n\n")
            TextCodeParser.applyTruncation(
                text = fullText,
                maxChars = maxChars,
                baseMetadata = AttachmentMetadata(pageCount = slides.size)
            )
        } catch (e: Throwable) {
            ParseResult(
                text = "",
                status = AttachmentExtractionStatus.ERROR,
                errorMessage = "PPTX parse error: ${e.message ?: e::class.simpleName}"
            )
        }
    }

    private fun extractSlideText(xmlBytes: ByteArray): String {
        val doc = DocxParser.parseXml(xmlBytes)
        val paragraphs = mutableListOf<String>()
        collectParagraphs(doc.documentElement, paragraphs)
        return paragraphs.joinToString("\n").trim()
    }

    private fun collectParagraphs(element: Element, out: MutableList<String>) {
        if (DocxParser.localNameOf(element) == "p") {
            val sb = StringBuilder()
            collectTextRuns(element, sb)
            val line = sb.toString().trim()
            if (line.isNotEmpty()) {
                out.add(line)
            }
            return
        }
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                collectParagraphs(node as Element, out)
            }
        }
    }

    private fun collectTextRuns(element: Element, sb: StringBuilder) {
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            when (DocxParser.localNameOf(elem)) {
                "t" -> sb.append(elem.textContent.orEmpty())
                "br" -> sb.append('\n')
                else -> collectTextRuns(elem, sb)
            }
        }
    }
}
