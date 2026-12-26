package website.lamnd.docforgepdf.core.pdf.converter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileFormatAndTextParsersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeBytes(name: String, bytes: ByteArray): File {
        val file = tempFolder.newFile(name)
        file.writeBytes(bytes)
        return file
    }

    private fun writeZip(name: String, entries: Map<String, String>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(file.outputStream()).use { zos ->
            entries.forEach { [path, content] ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun inspector_detectsImagesAndAnimatedWarnings() {
        val jpg = writeBytes("a.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0))
        val png = writeBytes("a.png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0))
        val bmp = writeBytes("a.bmp", byteArrayOf('B'.code.toByte(), 'M'.code.toByte(), 0, 0))
        val heic = writeBytes("a.heic", byteArrayOf(0, 0, 0, 0x18) + "ftypheic".toByteArray())

        assertEquals(SupportedFileFormat.IMAGE, FileFormatInspector.inspect(jpg, "a.jpg").format)
        assertEquals(SupportedFileFormat.IMAGE, FileFormatInspector.inspect(png, "a.png").format)
        assertEquals(SupportedFileFormat.IMAGE, FileFormatInspector.inspect(bmp, "a.bmp").format)
        assertEquals(SupportedFileFormat.IMAGE, FileFormatInspector.inspect(heic, "a.heic").format)

        val staticGif = writeBytes("s.gif", "GIF89a".toByteArray() + ByteArray(10) + byteArrayOf(0x21, 0xF9.toByte(), 4, 0, 0, 0, 0, 0))
        assertTrue(FileFormatInspector.inspect(staticGif, "s.gif").warnings.isEmpty())

        val animGif = writeBytes(
            "anim.gif",
            "GIF89a".toByteArray() + ByteArray(10) +
                byteArrayOf(0x21, 0xF9.toByte(), 4, 0, 0, 0, 0, 0) +
                byteArrayOf(0x21, 0xF9.toByte(), 4, 0, 0, 0, 0, 0)
        )
        assertTrue(FileFormatInspector.inspect(animGif, "anim.gif").warnings.any { it.code == ConversionIssueCode.IMAGE_ANIMATED_FIRST_FRAME })

        val staticWebp = writeBytes("s.webp", "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray() + "VP8 ".toByteArray() + ByteArray(10))
        assertTrue(FileFormatInspector.inspect(staticWebp, "s.webp").warnings.isEmpty())

        val animWebp = writeBytes("a.webp", "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray() + "VP8X".toByteArray() + byteArrayOf(10, 0, 0, 0, 0x02))
        assertTrue(FileFormatInspector.inspect(animWebp, "a.webp").warnings.any { it.code == ConversionIssueCode.IMAGE_ANIMATED_FIRST_FRAME })
    }

    @Test
    fun inspector_rejectsUnsupportedAndInvalidFiles() {
        val pdf = writeBytes("doc.pdf", "%PDF-1.7\n...".toByteArray())
        assertEquals(ConversionIssueCode.ALREADY_PDF, FileFormatInspector.inspect(pdf, "doc.pdf").rejectionError?.code)

        val ole2 = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        val legacyDoc = writeBytes("old.doc", ole2 + ByteArray(16))
        assertEquals(ConversionIssueCode.UNSUPPORTED_LEGACY_OFFICE, FileFormatInspector.inspect(legacyDoc, "old.doc").rejectionError?.code)

        val encryptedDocx = writeBytes("sec.docx", ole2 + ByteArray(16))
        assertEquals(ConversionIssueCode.ENCRYPTED_DOCUMENT, FileFormatInspector.inspect(encryptedDocx, "sec.docx").rejectionError?.code)

        val empty = writeBytes("empty.txt", ByteArray(0))
        assertEquals(ConversionIssueCode.EMPTY_DOCUMENT, FileFormatInspector.inspect(empty, "empty.txt").rejectionError?.code)

        val big = writeBytes("big.txt", "hello world".toByteArray())
        assertEquals(ConversionIssueCode.FILE_TOO_LARGE, FileFormatInspector.inspect(big, "big.txt", maxSizeBytes = 5).rejectionError?.code)

        val fakeTxt = writeBytes("fake.txt", byteArrayOf(1, 2, 0, 4, 5))
        assertEquals(ConversionIssueCode.CORRUPTED_OR_UNREADABLE, FileFormatInspector.inspect(fakeTxt, "fake.txt").rejectionError?.code)

        val plainZip = writeZip("plain.zip", mapOf("hello.txt" to "hi"))
        assertEquals(ConversionIssueCode.UNSUPPORTED_FORMAT, FileFormatInspector.inspect(plainZip, "plain.zip").rejectionError?.code)
    }

    @Test
    fun inspector_detectsOoxmlAndTextFormats() {
        val docx = writeZip("a.docx", mapOf("word/document.xml" to "<document/>"))
        val xlsx = writeZip("a.xlsx", mapOf("xl/workbook.xml" to "<workbook/>"))
        val pptx = writeZip("a.pptx", mapOf("ppt/presentation.xml" to "<presentation/>"))
        val txt = writeBytes("a.txt", "Xin chào".toByteArray())
        val md = writeBytes("a.md", "# Title".toByteArray())
        val csv = writeBytes("a.csv", "a,b\n1,2".toByteArray())
        val html = writeBytes("a.html", "<h1>Hi</h1>".toByteArray())

        assertEquals(SupportedFileFormat.DOCX, FileFormatInspector.inspect(docx, "a.docx").format)
        assertEquals(SupportedFileFormat.XLSX, FileFormatInspector.inspect(xlsx, "a.xlsx").format)
        assertEquals(SupportedFileFormat.PPTX, FileFormatInspector.inspect(pptx, "a.pptx").format)
        assertEquals(SupportedFileFormat.PLAIN_TEXT, FileFormatInspector.inspect(txt, "a.txt").format)
        assertEquals(SupportedFileFormat.MARKDOWN, FileFormatInspector.inspect(md, "a.md").format)
        assertEquals(SupportedFileFormat.CSV, FileFormatInspector.inspect(csv, "a.csv").format)
        assertEquals(SupportedFileFormat.HTML, FileFormatInspector.inspect(html, "a.html").format)
        assertNull(FileFormatInspector.inspect(txt, "a.txt").rejectionError)
    }

    @Test
    fun plainTextParser_handlesBomEncodingLossAndBlank() {
        val utf8Bom = writeBytes("u8.txt", byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Xin chào".toByteArray(Charsets.UTF_8))
        val parsedU8 = PlainTextParser().parse(utf8Bom, "u8.txt")
        assertTrue(parsedU8.issues.isEmpty())
        assertEquals("Xin chào", (parsedU8.blocks.first() as DocumentBlock.Paragraph).spans.first().text)

        val utf16 = writeBytes("u16.txt", byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hello".toByteArray(Charsets.UTF_16LE))
        val parsedU16 = PlainTextParser().parse(utf16, "u16.txt")
        assertTrue(parsedU16.issues.isEmpty())
        assertEquals("Hello", (parsedU16.blocks.first() as DocumentBlock.Paragraph).spans.first().text)

        val badUtf8 = writeBytes("bad.txt", byteArrayOf(0x61, 0xC3.toByte(), 0x28, 0x62))
        assertTrue(PlainTextParser().parse(badUtf8, "bad.txt").issues.any { it.code == ConversionIssueCode.TEXT_ENCODING_LOSS })

        val blank = writeBytes("blank.txt", "   \n\t  ".toByteArray())
        assertTrue(PlainTextParser().parse(blank, "blank.txt").issues.any { it.code == ConversionIssueCode.EMPTY_DOCUMENT })
    }

    @Test
    fun markdownParser_emitsExpectedBlocksAndWarnings() {
        val md = """
            # Tiêu đề
            **Đậm** và <span>raw</span>
            ![ext](https://example.com/a.png)
            ![loc](images/local.png)
            ```mermaid
            graph TD; A-->B
            ```
            | c1 | c2 | c3 | c4 | c5 | c6 | c7 |
            | --- | --- | --- | --- | --- | --- | --- |
            | 1 | 2 | 3 | 4 | 5 | 6 | 7 |
        """.trimIndent()
        val file = writeBytes("doc.md", md.toByteArray(Charsets.UTF_8))
        val parsed = MarkdownParser().parse(file, "doc.md")
        val codes = parsed.issues.map { it.code }.toSet()

        assertTrue(parsed.preferredLandscape)
        assertTrue(parsed.blocks.any { it is DocumentBlock.Heading && it.level == 1 })
        assertTrue(codes.contains(ConversionIssueCode.RAW_HTML_STRIPPED))
        assertTrue(codes.contains(ConversionIssueCode.EXTERNAL_RESOURCE_SKIPPED))
        assertTrue(codes.contains(ConversionIssueCode.UNSUPPORTED_BLOCK_SIMPLIFIED))
        assertTrue(codes.contains(ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT))

        // Local image alone must also trigger EXTERNAL_RESOURCE_SKIPPED.
        val localOnly = writeBytes("loc.md", "![anh](pic.png)".toByteArray())
        assertTrue(MarkdownParser().parse(localOnly, "loc.md").issues.any { it.code == ConversionIssueCode.EXTERNAL_RESOURCE_SKIPPED })
    }

    @Test
    fun csvParser_handlesDelimitersQuotesAndWideTable() {
        val csv = writeBytes("data.csv", "Name,Note\n\"Nguyen, An\",\"Say \"\"hi\"\"\"".toByteArray())
        val parsed = CsvParser().parse(csv, "data.csv")
        val table = parsed.blocks.first() as DocumentBlock.TableBlock
        assertEquals(listOf("Nguyen, An", "Say \"hi\""), table.rows.first())
        assertTrue(parsed.issues.isEmpty())

        val semi = writeBytes("s.csv", "A;B;C\n1;2;3".toByteArray())
        assertEquals(3, (CsvParser().parse(semi, "s.csv").blocks.first() as DocumentBlock.TableBlock).headers.size)

        val tsv = writeBytes("t.tsv", "A\tB\tC\n1\t2\t3".toByteArray())
        assertEquals(3, (CsvParser().parse(tsv, "t.tsv").blocks.first() as DocumentBlock.TableBlock).headers.size)

        val wide = writeBytes("w.csv", "c1,c2,c3,c4,c5,c6,c7\n1,2,3,4,5,6,7".toByteArray())
        val wideParsed = CsvParser().parse(wide, "w.csv")
        assertTrue(wideParsed.preferredLandscape)
        assertTrue(wideParsed.issues.any { it.code == ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT })
    }

    @Test
    fun htmlParser_handlesStructureEntitiesCssAndLocalImage() {
        val html = """
            <html><head><style>body{color:red}</style></head>
            <body>
              <h1>Hello &amp; &#65;</h1>
              <p style="font-size:12px">Body</p>
              <img src="local/photo.png" />
              <table><tr><th>H1</th><th>H2</th></tr><tr><td>V1</td><td>V2</td></tr></table>
            </body></html>
        """.trimIndent()
        val file = writeBytes("page.html", html.toByteArray())
        val parsed = SimpleHtmlParser().parse(file, "page.html")
        val codes = parsed.issues.map { it.code }.toSet()

        assertNotNull(parsed.blocks.firstOrNull { it is DocumentBlock.Heading })
        val headingText = (parsed.blocks.first { it is DocumentBlock.Heading } as DocumentBlock.Heading).spans.joinToString("") { it.text }
        assertTrue(headingText.contains("Hello & A"))
        assertTrue(parsed.blocks.any { it is DocumentBlock.TableBlock })
        assertTrue(codes.contains(ConversionIssueCode.HTML_CSS_SIMPLIFIED))
        assertTrue(codes.contains(ConversionIssueCode.EXTERNAL_RESOURCE_SKIPPED))

        val ext = writeBytes("ext.html", "<p>Hi</p><img src=\"https://example.com/x.png\">".toByteArray())
        assertTrue(SimpleHtmlParser().parse(ext, "ext.html").issues.any { it.code == ConversionIssueCode.EXTERNAL_RESOURCE_SKIPPED })
    }
}
