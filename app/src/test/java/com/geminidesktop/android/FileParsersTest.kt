package com.geminidesktop.android

import com.geminidesktop.android.data.files.FileBlobStore
import com.geminidesktop.android.data.files.FileIngestionService
import com.geminidesktop.android.data.files.parsers.ZipParser
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileParsersTest {

    private class FakeFileBlobStore : FileBlobStore {
        val raw = mutableMapOf<String, ByteArray>()
        val extracted = mutableMapOf<String, String>()
        val thumbs = mutableMapOf<String, ByteArray>()

        override suspend fun putRaw(sha256: String, bytes: ByteArray, extension: String) {
            raw[sha256] = bytes
        }

        override suspend fun putExtractedText(sha256: String, text: String) {
            extracted[sha256] = text
        }

        override suspend fun putThumbnail(sha256: String, pngBytes: ByteArray) {
            thumbs[sha256] = pngBytes
        }

        override suspend fun hasExtractedText(sha256: String): Boolean = extracted.containsKey(sha256)

        override suspend fun readExtractedText(sha256: String): String? = extracted[sha256]
    }

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun buildMinimalPdf(text: String): ByteArray {
        val stream = "BT /F1 12 Tf 72 720 Td ($text) Tj ET"
        val pdf = """
            %PDF-1.4
            1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj
            4 0 obj << /Length ${stream.length} >>
            stream
            $stream
            endstream
            endobj
            %%EOF
        """.trimIndent()
        return pdf.toByteArray(StandardCharsets.ISO_8859_1)
    }

    @Test
    fun ingestsPdfDocxXlsxCsvPptxZipAndTextFiles() = runTest {
        val store = FakeFileBlobStore()
        val service = FileIngestionService(store)

        // 1. PDF
        val pdfAtt = service.ingestBytes(buildMinimalPdf("Hello Gemini PDF"), "sample.pdf")
        assertEquals(AttachmentKind.PDF, pdfAtt.kind)
        assertEquals(AttachmentExtractionStatus.READY, pdfAtt.extractionStatus)
        assertTrue(store.extracted[pdfAtt.blobSha256]!!.contains("Hello Gemini PDF"))

        // 2. DOCX
        val docxBytes = buildZip(
            mapOf(
                "word/document.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:r><w:t>Hello DOCX World</w:t></w:r></w:p>
                      </w:body>
                    </w:document>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
        )
        val docxAtt = service.ingestBytes(docxBytes, "report.docx")
        assertEquals(AttachmentKind.DOCX, docxAtt.kind)
        assertEquals(AttachmentExtractionStatus.READY, docxAtt.extractionStatus)
        assertTrue(store.extracted[docxAtt.blobSha256]!!.contains("Hello DOCX World"))

        // 3. XLSX
        val xlsxBytes = buildZip(
            mapOf(
                "xl/sharedStrings.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>Product</t></si>
                      <si><t>Gemini</t></si>
                    </sst>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "xl/worksheets/sheet1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1"><v>42</v></c></row>
                        <row r="2"><c r="A2" t="s"><v>1</v></c><c r="B2"><v>99</v></c></row>
                      </sheetData>
                    </worksheet>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
        )
        val xlsxAtt = service.ingestBytes(xlsxBytes, "metrics.xlsx")
        assertEquals(AttachmentKind.SPREADSHEET, xlsxAtt.kind)
        assertEquals(AttachmentExtractionStatus.READY, xlsxAtt.extractionStatus)
        val xlsxText = store.extracted[xlsxAtt.blobSha256]!!
        assertTrue(xlsxText.contains("Product"))
        assertTrue(xlsxText.contains("Gemini"))
        assertTrue(xlsxText.contains("99"))

        // 4. CSV
        val csvAtt = service.ingestBytes("Name,Score\nAlice,95\nBob,88".toByteArray(), "scores.csv")
        assertEquals(AttachmentKind.SPREADSHEET, csvAtt.kind)
        assertTrue(store.extracted[csvAtt.blobSha256]!!.contains("Alice"))

        // 5. PPTX
        val pptxBytes = buildZip(
            mapOf(
                "ppt/slides/slide1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                           xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Slide One Title</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
                    </p:sld>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
        )
        val pptxAtt = service.ingestBytes(pptxBytes, "deck.pptx")
        assertEquals(AttachmentKind.PRESENTATION, pptxAtt.kind)
        assertTrue(store.extracted[pptxAtt.blobSha256]!!.contains("Slide One Title"))

        // 6. ZIP archive
        val zipBytes = buildZip(
            mapOf(
                "src/Main.kt" to "fun main() { println(\"hi\") }".toByteArray(),
                "README.md" to "# Archive Readme".toByteArray()
            )
        )
        val zipAtt = service.ingestBytes(zipBytes, "bundle.zip")
        assertEquals(AttachmentKind.ARCHIVE, zipAtt.kind)
        assertTrue(store.extracted[zipAtt.blobSha256]!!.contains("Archive Readme"))

        // 7. UTF-8 and GBK text/code
        val ktAtt = service.ingestBytes("val greeting = \"你好世界\"".toByteArray(StandardCharsets.UTF_8), "Hello.kt")
        assertEquals(AttachmentKind.CODE, ktAtt.kind)
        assertTrue(store.extracted[ktAtt.blobSha256]!!.contains("你好世界"))

        val gbkBytes = "中文GBK测试内容".toByteArray(Charset.forName("GBK"))
        val gbkAtt = service.ingestBytes(gbkBytes, "legacy.txt")
        assertEquals(AttachmentKind.TEXT, gbkAtt.kind)
        assertTrue(store.extracted[gbkAtt.blobSha256]!!.contains("中文GBK测试内容"))
    }

    @Test
    fun zipParser_guardsAgainstZipBombAndPathTraversal() {
        // Highly compressible payload (>10 MB of zeros) to trigger uncompressed budget / ratio guard
        val zeros = ByteArray(12 * 1024 * 1024)
        val bombZip = buildZip(
            mapOf(
                "../evil.txt" to "traversal".toByteArray(),
                "bomb.txt" to zeros
            )
        )
        val result = ZipParser.parse(bombZip)
        assertNotNull(result)
        // Must sanitize path traversal and guard against 10 MB uncompressed zip-bomb
        assertTrue(!result.text.contains("../"))
        assertTrue(result.text.contains("exceeds 10 MB uncompressed limit"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun fileIngestionService_blocksExecutableExtensions() = runTest {
        val service = FileIngestionService(FakeFileBlobStore())
        service.ingestBytes("MZ".toByteArray(), "malware.exe")
    }
}
