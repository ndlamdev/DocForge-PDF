package website.lamnd.docforgepdf.core.pdf.converter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OoxmlAndConverterCoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeZip(name: String, entries: Map<String, String>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(file.outputStream()).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun docxParser_extractsHyperlinkInsSdtAndEmitsWarnings() {
        val docXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                        xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>Tiêu đề</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:rPr><w:rFonts w:ascii="Times New Roman"/></w:rPr><w:t>Đoạn </w:t></w:r>
                  <w:hyperlink r:id="rId1"><w:r><w:t>liên kết</w:t></w:r></w:hyperlink>
                  <w:ins><w:r><w:t> thêm</w:t></w:r></w:ins>
                  <w:sdt><w:sdtContent><w:r><w:t> SDT</w:t></w:r></w:sdtContent></w:sdt>
                  <w:drawing><wp:anchor/></w:drawing>
                </w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:tcPr><w:vMerge w:val="restart"/></w:tcPr><w:p><w:r><w:t>C1</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>C2</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:tcPr><w:vMerge/></w:tcPr><w:p><w:r><w:t></w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>V2</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        val file = writeZip(
            "sample.docx",
            mapOf(
                "word/document.xml" to docXml,
                "word/header1.xml" to "<w:hdr xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"/>",
                "word/charts/chart1.xml" to "<c:chartSpace xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\"/>"
            )
        )

        val parsed = DocxParser().parse(file, "sample.docx")
        val para = parsed.blocks.first { it is DocumentBlock.Paragraph } as DocumentBlock.Paragraph
        val fullText = para.spans.joinToString("") { it.text }
        assertTrue(fullText.contains("liên kết"))
        assertTrue(fullText.contains("thêm"))
        assertTrue(fullText.contains("SDT"))
        assertTrue(para.spans.any { it.text == "liên kết" && it.underline && it.colorRgb == 0x1D4ED8 })

        val codes = parsed.issues.map { it.code }.toSet()
        assertTrue(codes.contains(ConversionIssueCode.DOCX_CUSTOM_FONTS_SUBSTITUTED))
        assertTrue(codes.contains(ConversionIssueCode.DOCX_HEADERS_FOOTERS_OMITTED))
        assertTrue(codes.contains(ConversionIssueCode.DOCX_UNSUPPORTED_ELEMENTS_SKIPPED))
        assertTrue(codes.contains(ConversionIssueCode.DOCX_COMPLEX_LAYOUT_SIMPLIFIED))
        assertTrue(codes.contains(ConversionIssueCode.DOCX_MERGED_TABLE_SIMPLIFIED))
    }

    @Test
    fun xlsxParser_handlesSharedStringsFormulasMergeAndMultiSheet() {
        val wb = """
            <?xml version="1.0" encoding="UTF-8"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets>
                <sheet name="S1" sheetId="1" r:id="rId1"/>
                <sheet name="S2" sheetId="2" r:id="rId2"/>
              </sheets>
            </workbook>
        """.trimIndent()
        val rels = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
            </Relationships>
        """.trimIndent()
        val sharedStrings = """
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>Tên</t></si>
              <si><t>Tổng</t></si>
            </sst>
        """.trimIndent()
        val sheet1 = """
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1"><v>C</v></c>
                  <c r="D1"><v>D</v></c>
                  <c r="E1"><v>E</v></c>
                  <c r="F1"><v>F</v></c>
                  <c r="G1"><v>G</v></c>
                </row>
                <row r="2">
                  <c r="A2"><f>SUM(A1:A1)</f></c>
                  <c r="B2"><f>1+2</f><v>3</v></c>
                </row>
              </sheetData>
              <mergeCells count="1"><mergeCell ref="A1:B1"/></mergeCells>
            </worksheet>
        """.trimIndent()
        val sheet2 = """
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1"><c r="A1" t="inlineStr"><is><t>Sheet2</t></is></c></row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val file = writeZip(
            "book.xlsx",
            mapOf(
                "xl/workbook.xml" to wb,
                "xl/_rels/workbook.xml.rels" to rels,
                "xl/sharedStrings.xml" to sharedStrings,
                "xl/worksheets/sheet1.xml" to sheet1,
                "xl/worksheets/sheet2.xml" to sheet2
            )
        )

        val parsed = XlsxParser().parse(file, "book.xlsx")
        val tables = parsed.blocks.filterIsInstance<DocumentBlock.TableBlock>()
        assertEquals(2, tables.size)
        assertTrue(parsed.blocks.any { it is DocumentBlock.PageBreak })
        assertEquals("Tên", tables[0].headers[0])
        assertEquals("[=SUM(A1:A1)]", tables[0].rows[0][0])
        assertEquals("3", tables[0].rows[0][1])
        assertTrue(parsed.preferredLandscape)

        val codes = parsed.issues.map { it.code }.toSet()
        assertTrue(codes.contains(ConversionIssueCode.XLSX_FORMULAS_CACHED_OR_MISSING))
        assertTrue(codes.contains(ConversionIssueCode.XLSX_MERGED_CELLS_SIMPLIFIED))
        assertTrue(codes.contains(ConversionIssueCode.XLSX_WIDE_SHEET_SCALED_OR_SPLIT))
    }

    @Test
    fun pptxParser_readsRelIdAndFallbackPlaceholdersWithoutXfrm() {
        val pres = """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <p:sldSz cx="9144000" cy="5143500"/>
              <p:sldIdLst>
                <p:sldId id="256" r:id="rId2"/>
              </p:sldIdLst>
            </p:presentation>
        """.trimIndent()
        val presRels = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId2" Target="slides/slide1.xml"/>
            </Relationships>
        """.trimIndent()
        val slide1 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                   xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
              <p:cSld>
                <p:spTree>
                  <p:sp>
                    <p:spPr>
                      <a:xfrm><a:off x="0" y="0"/><a:ext cx="4572000" cy="1000000"/></a:xfrm>
                    </p:spPr>
                    <p:txBody><a:p><a:r><a:t>Positioned</a:t></a:r></a:p></p:txBody>
                  </p:sp>
                  <p:sp>
                    <p:txBody><a:p><a:r><a:t>PlaceholderTitle</a:t></a:r></a:p></p:txBody>
                  </p:sp>
                  <p:sp>
                    <p:txBody><a:p><a:r><a:t>PlaceholderBody</a:t></a:r></a:p></p:txBody>
                  </p:sp>
                  <p:grpSp/>
                </p:spTree>
              </p:cSld>
            </p:sld>
        """.trimIndent()

        val file = writeZip(
            "deck.pptx",
            mapOf(
                "ppt/presentation.xml" to pres,
                "ppt/_rels/presentation.xml.rels" to presRels,
                "ppt/slides/slide1.xml" to slide1,
                "ppt/media/video.mp4" to "fake"
            )
        )

        val parsed = PptxParser().parse(file, "deck.pptx")
        assertEquals(1, parsed.slides.size)
        val allText = parsed.slides.first().elements
            .flatMap { it.paragraphs }
            .flatMap { it.spans }
            .joinToString(" ") { it.text }
        assertTrue(allText.contains("Positioned"))
        assertTrue(allText.contains("PlaceholderTitle"))
        assertTrue(allText.contains("PlaceholderBody"))

        val codes = parsed.issues.map { it.code }.toSet()
        assertTrue(codes.contains(ConversionIssueCode.PPTX_THEME_AND_MASTER_OMITTED))
        assertTrue(codes.contains(ConversionIssueCode.PPTX_SHAPES_CHARTS_SIMPLIFIED))
        assertTrue(codes.contains(ConversionIssueCode.PPTX_MEDIA_SKIPPED))
    }

    @Test
    fun textSanitizer_andWrapText_handleSpecialCharsAndLongWords() {
        val raw = "\uF0B7 Tiếng Việt\u200B 😀"
        val res = PdfTextSanitizer.sanitize(raw) { ch -> ch.code < 0x3000 }
        assertTrue(res.text.startsWith("• Tiếng Việt"))
        assertTrue(res.missingGlyphCount > 0)

        val lines = PdfTextSanitizer.wrapText("hello world SUPERLONGWORD", maxWidthPt = 60f) { s -> s.length * 10f }
        assertTrue(lines.size >= 4)
        assertTrue(lines.all { it.length <= 6 })
    }

    @Test
    fun converterHelpers_sanitizeNameAndComputeFidelity() {
        assertEquals("bao_cao_2026.pdf", UniversalToPdfConverter.sanitizeOutputFileName("bao:cao/2026.pdf"))
        assertTrue(UniversalToPdfConverter.sanitizeOutputFileName("   ").endsWith(".pdf"))

        val info = ConversionIssue(ConversionIssueCode.IMAGE_ALPHA_FLATTENED, IssueSeverity.INFO, "i", "d")
        val warn = ConversionIssue(ConversionIssueCode.DOCX_CUSTOM_FONTS_SUBSTITUTED, IssueSeverity.WARNING, "w", "d")
        val degraded = ConversionIssue(ConversionIssueCode.XLSX_CHARTS_OR_DRAWINGS_SKIPPED, IssueSeverity.WARNING, "g", "d")
        val error = ConversionIssue(ConversionIssueCode.OUTPUT_BLANK_PAGE_DETECTED, IssueSeverity.ERROR, "e", "d")

        assertEquals(ConversionFidelityLevel.HIGH, UniversalToPdfConverter.computeFidelityLevel(emptyList()))
        assertEquals(ConversionFidelityLevel.HIGH, UniversalToPdfConverter.computeFidelityLevel(listOf(info)))
        assertEquals(ConversionFidelityLevel.PARTIAL_LAYOUT_DRIFT, UniversalToPdfConverter.computeFidelityLevel(listOf(info, warn)))
        assertEquals(ConversionFidelityLevel.DEGRADED, UniversalToPdfConverter.computeFidelityLevel(listOf(warn, degraded)))
        assertEquals(ConversionFidelityLevel.DEGRADED, UniversalToPdfConverter.computeFidelityLevel(listOf(error)))
    }
}
