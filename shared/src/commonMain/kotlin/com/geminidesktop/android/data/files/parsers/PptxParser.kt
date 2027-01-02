package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentMetadata

/**
 * KMP PPTX parser using [readZipArchive] + [parseXmlElement].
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
            val slides = mutableMapOf<Int, ByteArray>()
            val notes = mutableMapOf<Int, ByteArray>()

            val outcome = readZipArchive(
                zipBytes = bytes,
                shouldExtractContent = { name ->
                    SLIDE_REGEX.matches(name) || NOTES_REGEX.matches(name)
                }
            )
            for (entry in outcome.entries) {
                val data = entry.bytes ?: continue
                val slideMatch = SLIDE_REGEX.matchEntire(entry.name)
                if (slideMatch != null) {
                    slideMatch.groupValues[1].toIntOrNull()?.let { slides[it] = data }
                } else {
                    val notesMatch = NOTES_REGEX.matchEntire(entry.name)
                    if (notesMatch != null) {
                        notesMatch.groupValues[1].toIntOrNull()?.let { notes[it] = data }
                    }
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
            for ((slideNum, slideXml) in slides.entries.sortedBy { it.key }) {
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
        val root = parseXmlElement(xmlBytes)
        val paragraphs = mutableListOf<String>()
        collectParagraphs(root, paragraphs)
        return paragraphs.joinToString("\n").trim()
    }

    private fun collectParagraphs(element: XmlElement, out: MutableList<String>) {
        if (element.localName == "p") {
            val sb = StringBuilder()
            collectTextRuns(element, sb)
            val line = sb.toString().trim()
            if (line.isNotEmpty()) {
                out.add(line)
            }
            return
        }
        for (child in element.children) {
            collectParagraphs(child, out)
        }
    }

    private fun collectTextRuns(element: XmlElement, sb: StringBuilder) {
        for (elem in element.children) {
            when (elem.localName) {
                "t" -> sb.append(elem.textContent)
                "br" -> sb.append('\n')
                else -> collectTextRuns(elem, sb)
            }
        }
    }
}
