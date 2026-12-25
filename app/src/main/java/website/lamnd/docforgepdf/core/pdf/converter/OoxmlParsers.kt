package website.lamnd.docforgepdf.core.pdf.converter

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

private object OoxmlZipReader {
    private const val MAX_DECOMPRESSED_BYTES = 100L * 1024 * 1024

    class GuardedZip(val zip: ZipFile) : AutoCloseable {
        private var totalBytesRead = 0L

        fun entryNames(): List<String> {
            val list = mutableListOf<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                list.add(entries.nextElement().name)
            }
            return list
        }

        fun hasEntry(name: String): Boolean = zip.getEntry(name) != null

        fun readBytes(name: String): ByteArray? {
            val entry = zip.getEntry(name) ?: return null
            return readEntryBytes(entry)
        }

        fun readXml(name: String): Document? {
            val bytes = readBytes(name) ?: return null
            return parseXmlSafe(bytes)
        }

        private fun readEntryBytes(entry: ZipEntry): ByteArray {
            zip.getInputStream(entry).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    totalBytesRead += read
                    if (totalBytesRead > MAX_DECOMPRESSED_BYTES) {
                        throw IllegalStateException("Tệp nén vượt quá giới hạn giải nén an toàn (100 MB).")
                    }
                    out.write(buf, 0, read)
                }
                return out.toByteArray()
            }
        }

        override fun close() = zip.close()
    }

    fun open(file: File): GuardedZip = GuardedZip(ZipFile(file))

    fun parseXmlSafe(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            // Android's Harmony/Expat DOM may not implement every Xerces feature URI.
            setFeatureSafely(this, "http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeatureSafely(this, "http://xml.org/sax/features/external-general-entities", false)
            setFeatureSafely(this, "http://xml.org/sax/features/external-parameter-entities", false)
        }
        return ByteArrayInputStream(bytes).use { factory.newDocumentBuilder().parse(it) }
    }

    private fun setFeatureSafely(factory: DocumentBuilderFactory, feature: String, value: Boolean) {
        try {
            factory.setFeature(feature, value)
        } catch (_: Exception) {
            // Ignored on DOM implementations that do not recognize the feature URI.
        }
    }

    fun parseRelationships(reader: GuardedZip, relsPath: String): Map<String, String> {
        val doc = reader.readXml(relsPath) ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        val rels = doc.documentElement?.childElements() ?: return emptyMap()
        for (el in rels) {
            if (el.localTag() == "Relationship") {
                val id = el.getAttribute("Id")
                val target = el.getAttribute("Target")
                if (id.isNotEmpty() && target.isNotEmpty()) {
                    map[id] = target
                }
            }
        }
        return map
    }

    fun resolveTarget(baseDir: String, target: String): String {
        val cleanTarget = target.trimStart('/')
        if (target.startsWith("/")) return cleanTarget
        val combined = if (baseDir.isEmpty()) cleanTarget else "$baseDir/$cleanTarget"
        val stack = ArrayDeque<String>()
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }
}

private fun Element.localTag(): String = localName ?: tagName.substringAfter(':')

private fun Element.childElements(): List<Element> {
    val result = mutableListOf<Element>()
    var node: Node? = firstChild
    while (node != null) {
        if (node is Element) result.add(node)
        node = node.nextSibling
    }
    return result
}

private fun Element.firstChildByLocal(name: String): Element? =
    childElements().firstOrNull { it.localTag() == name }

private fun Element.childrenByLocal(name: String): List<Element> =
    childElements().filter { it.localTag() == name }

private fun Element.descendantsByLocal(name: String): List<Element> {
    val out = mutableListOf<Element>()
    fun walk(el: Element) {
        for (child in el.childElements()) {
            if (child.localTag() == name) out.add(child)
            walk(child)
        }
    }
    walk(this)
    return out
}

private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

private fun Element.attrByRelId(): String? {
    val byNs = getAttributeNS(REL_NS, "id")
    if (!byNs.isNullOrEmpty()) return byNs
    val attrs = attributes ?: return null
    for (i in 0 until attrs.length) {
        val attr = attrs.item(i)
        if (attr.nodeName.endsWith(":id") && !attr.nodeValue.isNullOrEmpty()) {
            return attr.nodeValue
        }
    }
    return attrByLocal("id")
}

private fun Element.attrByLocal(name: String): String? {
    val attrs = attributes ?: return null
    for (i in 0 until attrs.length) {
        val attr = attrs.item(i)
        val local = attr.localName ?: attr.nodeName.substringAfter(':')
        if (local == name) return attr.nodeValue
    }
    return null
}

private fun parseHexColorRgb(raw: String?): Int? {
    if (raw.isNullOrBlank() || raw.equals("auto", ignoreCase = true)) return null
    val cleaned = raw.trim().removePrefix("#")
    return if (cleaned.length == 6) cleaned.toIntOrNull(16) else null
}

private fun isRasterImageEntry(path: String): Boolean {
    val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")
}

private fun isVectorUnsupportedEntry(path: String): Boolean {
    val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in setOf("wmf", "emf", "svg")
}

private fun isAudioVideoEntry(path: String): Boolean {
    val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in setOf("mp4", "mov", "avi", "mkv", "wmv", "mp3", "wav", "m4a", "ogg")
}

class DocxParser : DocumentParser {
    override fun parse(file: File, sourceFileName: String): ParsedDocument.FlowDocument {
        val issues = mutableListOf<ConversionIssue>()
        val blocks = mutableListOf<DocumentBlock>()
        val customFonts = linkedSetOf<String>()
        var hasComplexLayout = false
        var hasUnsupportedElements = false
        var hasHeadersFooters = false
        var hasMergedTable = false
        var hasWideTable = false

        try {
            OoxmlZipReader.open(file).use { reader ->
                val docXml = reader.readXml("word/document.xml")
                    ?: return ParsedDocument.FlowDocument(
                        emptyList(),
                        issues = listOf(
                            ConversionIssue(
                                code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                                severity = IssueSeverity.ERROR,
                                title = "Thiếu nội dung word/document.xml",
                                detail = "Tệp DOCX không đúng cấu trúc OOXML hợp lệ.",
                                sourceFileName = sourceFileName
                            )
                        )
                    )

                val entries = reader.entryNames()
                if (entries.any {
                        it.startsWith("word/header") || it.startsWith("word/footer") ||
                            it == "word/footnotes.xml" || it == "word/endnotes.xml"
                    }
                ) {
                    hasHeadersFooters = true
                }
                if (entries.any { it.startsWith("word/charts/") || it.startsWith("word/diagrams/") }) {
                    hasUnsupportedElements = true
                }

                val rels = OoxmlZipReader.parseRelationships(reader, "word/_rels/document.xml.rels")
                val body = docXml.documentElement?.firstChildByLocal("body")
                    ?: return ParsedDocument.FlowDocument(emptyList(), issues = issues)

                for (child in body.childElements()) {
                    when (child.localTag()) {
                        "p" -> {
                            val parsedParagraph = parseParagraph(
                                p = child,
                                reader = reader,
                                rels = rels,
                                customFonts = customFonts
                            )
                            if (parsedParagraph.hasComplexLayout) hasComplexLayout = true
                            if (parsedParagraph.hasUnsupportedElement) hasUnsupportedElements = true
                            blocks.addAll(parsedParagraph.blocks)
                        }
                        "tbl" -> {
                            val tableResult = parseTable(child, customFonts)
                            if (tableResult.hasMergedOrNested) hasMergedTable = true
                            tableResult.table?.let { tbl ->
                                if (tbl.headers.size > 6) hasWideTable = true
                                blocks.add(tbl)
                            }
                        }
                        "sectPr" -> {
                            val cols = child.firstChildByLocal("cols")
                            val num = cols?.attrByLocal("num")?.toIntOrNull() ?: 1
                            if (num > 1) hasComplexLayout = true
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return ParsedDocument.FlowDocument(
                emptyList(),
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể phân tích tệp DOCX",
                        detail = e.localizedMessage ?: "Lỗi cấu trúc tệp.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }

        if (customFonts.isNotEmpty()) {
            val preview = customFonts.take(3).joinToString(", ")
            val suffix = if (customFonts.size > 3) " (+${customFonts.size - 3} font khác)" else ""
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.DOCX_CUSTOM_FONTS_SUBSTITUTED,
                    severity = IssueSeverity.WARNING,
                    title = "Đã thay thế font chữ đặc thù",
                    detail = "Font gốc ($preview$suffix) được thay bằng Noto Sans nên độ rộng dòng và số trang có thể khác Word.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasComplexLayout) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.DOCX_COMPLEX_LAYOUT_SIMPLIFIED,
                    severity = IssueSeverity.WARNING,
                    title = "Bố cục phức tạp đã được đơn giản hóa",
                    detail = "Phát hiện ảnh thả nổi (anchor), hộp văn bản (text box), nhiều cột hoặc hình vẽ; vị trí hiển thị có thể khác bản gốc.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasUnsupportedElements) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.DOCX_UNSUPPORTED_ELEMENTS_SKIPPED,
                    severity = IssueSeverity.WARNING,
                    title = "Một số thành phần không được hỗ trợ offline",
                    detail = "Biểu đồ (chart), SmartArt, công thức toán (OMath), đối tượng nhúng hoặc ảnh WMF/EMF đã bị bỏ qua.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasHeadersFooters) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.DOCX_HEADERS_FOOTERS_OMITTED,
                    severity = IssueSeverity.WARNING,
                    title = "Chưa hiển thị Header, Footer & Footnotes",
                    detail = "Đầu trang, chân trang và chú thích cuối trang của tệp Word không được đưa vào PDF.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasMergedTable) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.DOCX_MERGED_TABLE_SIMPLIFIED,
                    severity = IssueSeverity.WARNING,
                    title = "Bảng có ô gộp hoặc bảng lồng nhau",
                    detail = "Ô gộp dọc (vMerge) hoặc bảng lồng nhau đã được trải phẳng thành bảng đơn giản.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasWideTable) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT,
                    severity = IssueSeverity.WARNING,
                    title = "Bảng có nhiều hơn 6 cột",
                    detail = "Bảng rộng có thể được chia nhóm cột hoặc thu nhỏ chữ để vừa trang.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (blocks.isEmpty()) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.EMPTY_DOCUMENT,
                    severity = IssueSeverity.ERROR,
                    title = "Tài liệu DOCX rỗng",
                    detail = "Không tìm thấy đoạn văn, bảng hoặc ảnh nào trong tài liệu.",
                    sourceFileName = sourceFileName
                )
            )
        }

        return ParsedDocument.FlowDocument(
            blocks = blocks,
            preferredLandscape = hasWideTable,
            issues = issues
        )
    }

    private data class ParagraphParseResult(
        val blocks: List<DocumentBlock>,
        val hasComplexLayout: Boolean,
        val hasUnsupportedElement: Boolean
    )

    private fun parseParagraph(
        p: Element,
        reader: OoxmlZipReader.GuardedZip,
        rels: Map<String, String>,
        customFonts: MutableSet<String>
    ): ParagraphParseResult {
        val out = mutableListOf<DocumentBlock>()
        val spans = mutableListOf<TextSpan>()
        var hasComplex = false
        var hasUnsupported = false

        val pPr = p.firstChildByLocal("pPr")
        val styleVal = pPr?.firstChildByLocal("pStyle")?.attrByLocal("val").orEmpty()
        val headingLevel = parseHeadingLevel(styleVal)
        val alignment = when (pPr?.firstChildByLocal("jc")?.attrByLocal("val")?.lowercase(Locale.ROOT)) {
            "center" -> TextAlignment.CENTER
            "right", "end" -> TextAlignment.RIGHT
            "both", "distribute" -> TextAlignment.JUSTIFY
            else -> TextAlignment.LEFT
        }
        val bulletPrefix = if (pPr?.firstChildByLocal("numPr") != null) "• " else null
        if (pPr?.firstChildByLocal("pageBreakBefore") != null) {
            out.add(DocumentBlock.PageBreak)
        }
        if (p.descendantsByLocal("anchor").isNotEmpty() ||
            p.descendantsByLocal("txbxContent").isNotEmpty() ||
            p.descendantsByLocal("shape").isNotEmpty()
        ) {
            hasComplex = true
        }
        if (p.descendantsByLocal("chart").isNotEmpty() ||
            p.descendantsByLocal("oMath").isNotEmpty() ||
            p.descendantsByLocal("oMathPara").isNotEmpty() ||
            p.descendantsByLocal("object").isNotEmpty()
        ) {
            hasUnsupported = true
        }

        fun flushSpans() {
            if (spans.any { it.text.isNotBlank() }) {
                if (headingLevel > 0) {
                    out.add(DocumentBlock.Heading(headingLevel, spans.toList(), alignment))
                } else {
                    out.add(
                        DocumentBlock.Paragraph(
                            spans = spans.toList(),
                            alignment = alignment,
                            indentPt = if (bulletPrefix != null) 14f else 0f,
                            bulletPrefix = bulletPrefix
                        )
                    )
                }
            }
            spans.clear()
        }

        fun processContainer(container: Element, isHyperlink: Boolean = false) {
            for (child in container.childElements()) {
                when (child.localTag()) {
                    "hyperlink" -> processContainer(child, isHyperlink = true)
                    "ins", "sdt", "sdtContent", "smartTag" -> processContainer(child, isHyperlink = isHyperlink)
                    "r" -> {
                        val rPr = child.firstChildByLocal("rPr")
                        val bold = isOoxmlToggleOn(rPr?.firstChildByLocal("b"))
                        val italic = isOoxmlToggleOn(rPr?.firstChildByLocal("i"))
                        val underline = isHyperlink || (rPr?.firstChildByLocal("u")?.let {
                            it.attrByLocal("val")?.lowercase(Locale.ROOT) != "none"
                        } ?: false)
                        val strike = isOoxmlToggleOn(rPr?.firstChildByLocal("strike"))
                        val sizePt = rPr?.firstChildByLocal("sz")?.attrByLocal("val")?.toFloatOrNull()?.div(2f)
                        val rawColor = parseHexColorRgb(rPr?.firstChildByLocal("color")?.attrByLocal("val"))
                        val colorRgb = rawColor ?: if (isHyperlink) 0x1D4ED8 else null

                        rPr?.firstChildByLocal("rFonts")?.let { rf ->
                            val fontName = rf.attrByLocal("ascii") ?: rf.attrByLocal("hAnsi")
                            if (!fontName.isNullOrBlank() && !fontName.contains("Noto", ignoreCase = true)) {
                                customFonts.add(fontName)
                            }
                        }

                        for (rChild in child.childElements()) {
                            when (rChild.localTag()) {
                                "t" -> {
                                    val txt = rChild.textContent.orEmpty()
                                    if (txt.isNotEmpty()) {
                                        spans.add(TextSpan(txt, bold, italic, underline, strike, false, sizePt, colorRgb))
                                    }
                                }
                                "tab" -> spans.add(TextSpan("    ", bold, italic, underline, strike, false, sizePt, colorRgb))
                                "br" -> {
                                    if (rChild.attrByLocal("type") == "page") {
                                        flushSpans()
                                        out.add(DocumentBlock.PageBreak)
                                    } else {
                                        spans.add(TextSpan(" "))
                                    }
                                }
                                "drawing", "pict" -> {
                                    val blips = rChild.descendantsByLocal("blip")
                                    for (blip in blips) {
                                        val rId = blip.attrByLocal("embed") ?: continue
                                        val target = rels[rId] ?: continue
                                        val resolved = OoxmlZipReader.resolveTarget("word", target)
                                        if (isRasterImageEntry(resolved)) {
                                            val bytes = reader.readBytes(resolved)
                                            if (bytes != null && bytes.isNotEmpty()) {
                                                flushSpans()
                                                out.add(DocumentBlock.EmbeddedImage(bytes, mimeHint = resolved.substringAfterLast('.')))
                                            }
                                        } else if (isVectorUnsupportedEntry(resolved)) {
                                            hasUnsupported = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        processContainer(p)
        flushSpans()
        return ParagraphParseResult(out, hasComplex, hasUnsupported)
    }

    private data class TableParseResult(
        val table: DocumentBlock.TableBlock?,
        val hasMergedOrNested: Boolean
    )

    private fun parseTable(tbl: Element, customFonts: MutableSet<String>): TableParseResult {
        var hasMergedOrNested = tbl.descendantsByLocal("tbl").isNotEmpty()
        val rows = mutableListOf<List<String>>()
        for (tr in tbl.childrenByLocal("tr")) {
            val rowCells = mutableListOf<String>()
            for (tc in tr.childrenByLocal("tc")) {
                val tcPr = tc.firstChildByLocal("tcPr")
                if (tcPr?.firstChildByLocal("vMerge") != null ||
                    (tcPr?.firstChildByLocal("gridSpan")?.attrByLocal("val")?.toIntOrNull() ?: 1) > 1
                ) {
                    hasMergedOrNested = true
                }
                val cellText = tc.childrenByLocal("p").joinToString(" ") { p ->
                    p.descendantsByLocal("rFonts").forEach { rf ->
                        val fn = rf.attrByLocal("ascii") ?: rf.attrByLocal("hAnsi")
                        if (!fn.isNullOrBlank() && !fn.contains("Noto", ignoreCase = true)) {
                            customFonts.add(fn)
                        }
                    }
                    p.descendantsByLocal("t").joinToString("") { it.textContent.orEmpty() }
                }.trim()
                rowCells.add(cellText)
            }
            if (rowCells.isNotEmpty()) rows.add(rowCells)
        }
        if (rows.isEmpty()) return TableParseResult(null, hasMergedOrNested)

        val maxCols = rows.maxOf { it.size }.coerceAtLeast(1)
        val norm = rows.map { if (it.size < maxCols) it + List(maxCols - it.size) { "" } else it }
        return TableParseResult(
            table = DocumentBlock.TableBlock(
                headers = norm.first(),
                rows = norm.drop(1),
                hasHeaderRow = true
            ),
            hasMergedOrNested = hasMergedOrNested
        )
    }

    private fun isOoxmlToggleOn(el: Element?): Boolean {
        if (el == null) return false
        val value = el.attrByLocal("val")?.lowercase(Locale.ROOT)
        return value != "false" && value != "0" && value != "off"
    }

    private fun parseHeadingLevel(style: String): Int {
        val lower = style.lowercase(Locale.ROOT)
        if (lower == "title") return 1
        if (lower == "subtitle") return 2
        val match = Regex("(?:heading|tiêuđề)\\s*([1-6])").find(lower.replace(" ", ""))
        return match?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }
}

class XlsxParser : DocumentParser {
    override fun parse(file: File, sourceFileName: String): ParsedDocument.FlowDocument {
        val issues = mutableListOf<ConversionIssue>()
        val blocks = mutableListOf<DocumentBlock>()
        var hasFormulas = false
        var missingFormulaCache = false
        var hasMergedCells = false
        var hasWideSheet = false
        var hasChartsOrDrawings = false
        var hasStyles = false

        try {
            OoxmlZipReader.open(file).use { reader ->
                val entries = reader.entryNames()
                hasChartsOrDrawings = entries.any {
                    it.startsWith("xl/charts/") || it.startsWith("xl/drawings/")
                }
                hasStyles = reader.hasEntry("xl/styles.xml")

                val sharedStrings = loadSharedStrings(reader)
                val workbookDoc = reader.readXml("xl/workbook.xml")
                    ?: return ParsedDocument.FlowDocument(
                        emptyList(),
                        issues = listOf(
                            ConversionIssue(
                                code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                                severity = IssueSeverity.ERROR,
                                title = "Thiếu xl/workbook.xml",
                                detail = "Tệp XLSX không đúng cấu trúc OOXML hợp lệ.",
                                sourceFileName = sourceFileName
                            )
                        )
                    )
                val rels = OoxmlZipReader.parseRelationships(reader, "xl/_rels/workbook.xml.rels")
                val sheets = workbookDoc.documentElement?.firstChildByLocal("sheets")?.childrenByLocal("sheet")
                    .orEmpty()

                var firstSheetWritten = false
                for (sheetEl in sheets) {
                    val sheetName = sheetEl.attrByLocal("name").orEmpty().ifBlank { "Sheet" }
                    val rId = sheetEl.attrByRelId() ?: continue
                    val target = rels[rId] ?: continue
                    val path = OoxmlZipReader.resolveTarget("xl", target)
                    val sheetDoc = reader.readXml(path) ?: continue

                    if (sheetDoc.documentElement?.firstChildByLocal("mergeCells") != null) {
                        hasMergedCells = true
                    }

                    val sheetData = sheetDoc.documentElement?.firstChildByLocal("sheetData") ?: continue
                    val parsedRows = mutableListOf<List<String>>()
                    var maxCols = 0

                    for (rowEl in sheetData.childrenByLocal("row")) {
                        val cellsByCol = mutableMapOf<Int, String>()
                        for (cellEl in rowEl.childrenByLocal("c")) {
                            val ref = cellEl.attrByLocal("r")
                            val colIdx = if (ref != null) columnIndexFromRef(ref) else cellsByCol.size
                            val type = cellEl.attrByLocal("t")
                            val fEl = cellEl.firstChildByLocal("f")
                            val vEl = cellEl.firstChildByLocal("v")

                            val valueText = when {
                                type == "s" -> {
                                    val idx = vEl?.textContent?.trim()?.toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                                }
                                type == "inlineStr" -> {
                                    cellEl.firstChildByLocal("is")?.descendantsByLocal("t")
                                        ?.joinToString("") { it.textContent.orEmpty() }.orEmpty()
                                }
                                type == "b" -> if (vEl?.textContent?.trim() == "1") "TRUE" else "FALSE"
                                else -> vEl?.textContent.orEmpty()
                            }

                            if (fEl != null) {
                                hasFormulas = true
                                if (vEl == null || vEl.textContent.isNullOrBlank()) {
                                    missingFormulaCache = true
                                }
                            }

                            val finalText = if (fEl != null && valueText.isBlank()) {
                                "[=${fEl.textContent.orEmpty()}]"
                            } else {
                                valueText
                            }
                            cellsByCol[colIdx] = finalText
                            if (colIdx + 1 > maxCols) maxCols = colIdx + 1
                        }
                        if (cellsByCol.isNotEmpty()) {
                            val dense = (0 until maxCols).map { cellsByCol[it].orEmpty() }
                            if (dense.any { it.isNotBlank() }) parsedRows.add(dense)
                        }
                    }

                    if (parsedRows.isEmpty() || maxCols == 0) continue
                    val normalizedRows = parsedRows.map { r ->
                        if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r
                    }
                    if (maxCols > 6) hasWideSheet = true

                    if (firstSheetWritten) blocks.add(DocumentBlock.PageBreak)
                    firstSheetWritten = true
                    blocks.add(
                        DocumentBlock.TableBlock(
                            headers = normalizedRows.first(),
                            rows = normalizedRows.drop(1),
                            title = sheetName,
                            hasHeaderRow = true
                        )
                    )
                }
            }
        } catch (e: Exception) {
            return ParsedDocument.FlowDocument(
                emptyList(),
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể phân tích tệp XLSX",
                        detail = e.localizedMessage ?: "Lỗi cấu trúc tệp.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }

        if (hasFormulas) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.XLSX_FORMULAS_CACHED_OR_MISSING,
                    severity = IssueSeverity.WARNING,
                    title = if (missingFormulaCache) {
                        "Một số công thức không có giá trị tính sẵn"
                    } else {
                        "Công thức Excel dùng giá trị đã lưu sẵn"
                    },
                    detail = if (missingFormulaCache) {
                        "Ứng dụng không tính lại công thức Excel; các ô thiếu cache được hiển thị dạng [=công thức]."
                    } else {
                        "Ứng dụng không chạy bộ tính công thức mới nên giá trị hiển thị lấy từ cache sẵn trong tệp."
                    },
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasChartsOrDrawings) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.XLSX_CHARTS_OR_DRAWINGS_SKIPPED,
                    severity = IssueSeverity.WARNING,
                    title = "Biểu đồ & hình vẽ trong Excel đã bị bỏ qua",
                    detail = "Chuyển đổi offline chỉ xuất dữ liệu dạng bảng của từng sheet.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasWideSheet) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.XLSX_WIDE_SHEET_SCALED_OR_SPLIT,
                    severity = IssueSeverity.WARNING,
                    title = "Sheet có nhiều cột",
                    detail = "PDF sẽ ưu tiên xoay ngang và tự động chia nhóm cột để chữ giữ kích thước đọc được.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasMergedCells) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.XLSX_MERGED_CELLS_SIMPLIFIED,
                    severity = IssueSeverity.WARNING,
                    title = "Các ô gộp (merged cells) đã được đơn giản hóa",
                    detail = "Giá trị chỉ hiển thị tại ô gốc; khung lưới gộp ô không được giữ nguyên.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasStyles) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.XLSX_STYLING_SIMPLIFIED,
                    severity = IssueSeverity.WARNING,
                    title = "Định dạng màu sắc & đường viền Excel đã được đơn giản hóa",
                    detail = "Các quy tắc định dạng số/tiền tệ, màu nền và căn chỉnh phức tạp không được sao chép hoàn toàn.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (blocks.isEmpty()) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.EMPTY_DOCUMENT,
                    severity = IssueSeverity.ERROR,
                    title = "Tệp XLSX không có dữ liệu",
                    detail = "Không tìm thấy ô nào có nội dung trong các sheet.",
                    sourceFileName = sourceFileName
                )
            )
        }

        return ParsedDocument.FlowDocument(
            blocks = blocks,
            preferredLandscape = hasWideSheet,
            issues = issues
        )
    }

    private fun loadSharedStrings(reader: OoxmlZipReader.GuardedZip): List<String> {
        val doc = reader.readXml("xl/sharedStrings.xml") ?: return emptyList()
        return doc.documentElement?.childrenByLocal("si")?.map { si ->
            si.descendantsByLocal("t").joinToString("") { it.textContent.orEmpty() }
        }.orEmpty()
    }

    private fun columnIndexFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (!ch.isLetter()) break
            col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (col - 1).coerceAtLeast(0)
    }
}

class PptxParser : DocumentParser {
    private val emuPerPoint = 12700f

    override fun parse(file: File, sourceFileName: String): ParsedDocument.SlideDeckDocument {
        val issues = mutableListOf<ConversionIssue>()
        val slides = mutableListOf<SlidePage>()
        var hasShapesOrCharts = false
        var hasMedia = false

        try {
            OoxmlZipReader.open(file).use { reader ->
                val entries = reader.entryNames()
                if (entries.any { it.startsWith("ppt/charts/") || it.startsWith("ppt/diagrams/") }) {
                    hasShapesOrCharts = true
                }
                if (entries.any { it.startsWith("ppt/media/") && isAudioVideoEntry(it) }) {
                    hasMedia = true
                }

                val presDoc = reader.readXml("ppt/presentation.xml")
                    ?: return ParsedDocument.SlideDeckDocument(
                        emptyList(),
                        issues = listOf(
                            ConversionIssue(
                                code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                                severity = IssueSeverity.ERROR,
                                title = "Thiếu ppt/presentation.xml",
                                detail = "Tệp PPTX không đúng cấu trúc OOXML hợp lệ.",
                                sourceFileName = sourceFileName
                            )
                        )
                    )

                val sldSz = presDoc.documentElement?.firstChildByLocal("sldSz")
                val slideW = sldSz?.attrByLocal("cx")?.toFloatOrNull()?.div(emuPerPoint) ?: 720f
                val slideH = sldSz?.attrByLocal("cy")?.toFloatOrNull()?.div(emuPerPoint) ?: 405f
                val slideWEmu = slideW * emuPerPoint
                val slideHEmu = slideH * emuPerPoint

                val presRels = OoxmlZipReader.parseRelationships(reader, "ppt/_rels/presentation.xml.rels")
                val slideIds = presDoc.documentElement?.firstChildByLocal("sldIdLst")?.childrenByLocal("sldId")
                    .orEmpty()

                val slidePaths = if (slideIds.isNotEmpty()) {
                    slideIds.mapNotNull { el ->
                        val rId = el.attrByRelId() ?: return@mapNotNull null
                        val target = presRels[rId] ?: return@mapNotNull null
                        OoxmlZipReader.resolveTarget("ppt", target)
                    }
                } else {
                    entries.filter { it.matches(Regex("^ppt/slides/slide\\d+\\.xml$")) }
                        .sortedBy { it.substringAfter("slide").substringBefore(".xml").toIntOrNull() ?: 0 }
                }

                slidePaths.forEachIndexed { idx, slidePath ->
                    val slideDoc = reader.readXml(slidePath) ?: return@forEachIndexed
                    val slideFileName = slidePath.substringAfterLast('/')
                    val slideRels = OoxmlZipReader.parseRelationships(
                        reader,
                        "ppt/slides/_rels/$slideFileName.rels"
                    )
                    val spTree = slideDoc.documentElement?.firstChildByLocal("cSld")
                        ?.firstChildByLocal("spTree") ?: return@forEachIndexed

                    val elements = mutableListOf<SlideElement>()
                    val fallbackTextShapes = mutableListOf<List<DocumentBlock.Paragraph>>()
                    for (child in spTree.childElements()) {
                        when (child.localTag()) {
                            "sp" -> {
                                val prst = child.firstChildByLocal("spPr")
                                    ?.firstChildByLocal("prstGeom")?.attrByLocal("prst")
                                if (prst != null && prst != "rect" && prst != "roundRect") {
                                    hasShapesOrCharts = true
                                }
                                val box = extractTransform(child.firstChildByLocal("spPr"), slideWEmu, slideHEmu)
                                val paragraphs = extractShapeParagraphs(child)
                                if (paragraphs.isNotEmpty()) {
                                    if (box != null) {
                                        elements.add(
                                            SlideElement(
                                                leftRatio = box[0],
                                                topRatio = box[1],
                                                widthRatio = box[2],
                                                heightRatio = box[3],
                                                paragraphs = paragraphs
                                            )
                                        )
                                    } else {
                                        // Placeholders inherit bounds from slide layouts; stack them vertically so text is preserved.
                                        fallbackTextShapes.add(paragraphs)
                                    }
                                }
                            }
                            "pic" -> {
                                val box = extractTransform(child.firstChildByLocal("spPr"), slideWEmu, slideHEmu)
                                val rId = child.descendantsByLocal("blip").firstOrNull()?.attrByLocal("embed")
                                val target = rId?.let { slideRels[it] }
                                if (box != null && target != null) {
                                    val resolved = OoxmlZipReader.resolveTarget("ppt/slides", target)
                                    if (isRasterImageEntry(resolved)) {
                                        val bytes = reader.readBytes(resolved)
                                        if (bytes != null && bytes.isNotEmpty()) {
                                            elements.add(
                                                SlideElement(
                                                    leftRatio = box[0],
                                                    topRatio = box[1],
                                                    widthRatio = box[2],
                                                    heightRatio = box[3],
                                                    imageBytes = bytes
                                                )
                                            )
                                        }
                                    } else if (isVectorUnsupportedEntry(resolved)) {
                                        hasShapesOrCharts = true
                                    }
                                }
                            }
                            "graphicFrame" -> {
                                val box = extractTransform(child, slideWEmu, slideHEmu)
                                val tbl = child.descendantsByLocal("tbl").firstOrNull()
                                if (tbl != null && box != null) {
                                    val rows = tbl.childrenByLocal("tr").map { tr ->
                                        tr.childrenByLocal("tc").map { tc ->
                                            tc.descendantsByLocal("t").joinToString("") { it.textContent.orEmpty() }.trim()
                                        }
                                    }.filter { it.isNotEmpty() }
                                    if (rows.isNotEmpty()) {
                                        val maxCols = rows.maxOf { it.size }.coerceAtLeast(1)
                                        val norm = rows.map { if (it.size < maxCols) it + List(maxCols - it.size) { "" } else it }
                                        elements.add(
                                            SlideElement(
                                                leftRatio = box[0],
                                                topRatio = box[1],
                                                widthRatio = box[2],
                                                heightRatio = box[3],
                                                table = DocumentBlock.TableBlock(norm.first(), norm.drop(1))
                                            )
                                        )
                                    }
                                } else {
                                    hasShapesOrCharts = true
                                }
                            }
                            "grpSp" -> hasShapesOrCharts = true
                        }
                    }

                    if (fallbackTextShapes.isNotEmpty()) {
                        val count = fallbackTextShapes.size
                        fallbackTextShapes.forEachIndexed { shapeIdx, paras ->
                            val (topRatio, heightRatio) = when {
                                count == 1 -> 0.06f to 0.80f
                                shapeIdx == 0 -> 0.06f to 0.18f
                                else -> {
                                    val bodyCount = count - 1
                                    val slotH = (0.94f - 0.26f) / bodyCount
                                    (0.26f + (shapeIdx - 1) * slotH) to slotH
                                }
                            }
                            elements.add(
                                SlideElement(
                                    leftRatio = 0.06f,
                                    topRatio = topRatio,
                                    widthRatio = 0.88f,
                                    heightRatio = heightRatio,
                                    paragraphs = paras
                                )
                            )
                        }
                    }

                    slides.add(
                        SlidePage(
                            slideNumber = idx + 1,
                            aspectWidthPt = slideW.coerceIn(200f, 1600f),
                            aspectHeightPt = slideH.coerceIn(150f, 1200f),
                            elements = elements
                        )
                    )
                }
            }
        } catch (e: Exception) {
            return ParsedDocument.SlideDeckDocument(
                emptyList(),
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể phân tích tệp PPTX",
                        detail = e.localizedMessage ?: "Lỗi cấu trúc tệp.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }

        if (slides.isNotEmpty()) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.PPTX_THEME_AND_MASTER_OMITTED,
                    severity = IssueSeverity.WARNING,
                    title = "Theme/Master Slide & hiệu ứng không được sao chép",
                    detail = "PDF giữ bố cục vị trí cơ bản, chữ, bảng và ảnh; màu nền slide, font đặc thù và hiệu ứng chuyển cảnh sẽ khác PowerPoint.",
                    sourceFileName = sourceFileName
                )
            )
        } else {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.EMPTY_DOCUMENT,
                    severity = IssueSeverity.ERROR,
                    title = "Tệp PPTX không có slide",
                    detail = "Không tìm thấy slide nào trong bài thuyết trình.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasShapesOrCharts) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.PPTX_SHAPES_CHARTS_SIMPLIFIED,
                    severity = IssueSeverity.WARNING,
                    title = "Hình khối, nhóm đối tượng hoặc biểu đồ đã bị đơn giản hóa",
                    detail = "Biểu đồ, SmartArt, nhóm hình (grpSp) và shape phức tạp không được vẽ lại chính xác.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasMedia) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.PPTX_MEDIA_SKIPPED,
                    severity = IssueSeverity.WARNING,
                    title = "Âm thanh / video nhúng đã bị bỏ qua",
                    detail = "Định dạng PDF tĩnh không hỗ trợ phát lại tệp âm thanh hoặc video.",
                    sourceFileName = sourceFileName
                )
            )
        }

        return ParsedDocument.SlideDeckDocument(slides, issues)
    }

    private fun extractTransform(container: Element?, slideWEmu: Float, slideHEmu: Float): FloatArray? {
        val xfrm = container?.firstChildByLocal("xfrm") ?: return null
        val off = xfrm.firstChildByLocal("off") ?: return null
        val ext = xfrm.firstChildByLocal("ext") ?: return null
        val x = off.attrByLocal("x")?.toFloatOrNull() ?: return null
        val y = off.attrByLocal("y")?.toFloatOrNull() ?: return null
        val cx = ext.attrByLocal("cx")?.toFloatOrNull() ?: return null
        val cy = ext.attrByLocal("cy")?.toFloatOrNull() ?: return null
        if (slideWEmu <= 0f || slideHEmu <= 0f) return null
        return floatArrayOf(
            (x / slideWEmu).coerceIn(0f, 1f),
            (y / slideHEmu).coerceIn(0f, 1f),
            (cx / slideWEmu).coerceIn(0.02f, 1f),
            (cy / slideHEmu).coerceIn(0.02f, 1f)
        )
    }

    private fun extractShapeParagraphs(sp: Element): List<DocumentBlock.Paragraph> {
        val txBody = sp.firstChildByLocal("txBody") ?: return emptyList()
        val result = mutableListOf<DocumentBlock.Paragraph>()
        for (p in txBody.childrenByLocal("p")) {
            val pPr = p.firstChildByLocal("pPr")
            val align = when (pPr?.attrByLocal("algn")) {
                "ctr" -> TextAlignment.CENTER
                "r" -> TextAlignment.RIGHT
                "just" -> TextAlignment.JUSTIFY
                else -> TextAlignment.LEFT
            }
            val spans = mutableListOf<TextSpan>()
            for (r in p.childrenByLocal("r")) {
                val t = r.firstChildByLocal("t")?.textContent.orEmpty()
                if (t.isEmpty()) continue
                val rPr = r.firstChildByLocal("rPr")
                val bold = rPr?.attrByLocal("b") == "1" || rPr?.attrByLocal("b") == "true"
                val italic = rPr?.attrByLocal("i") == "1" || rPr?.attrByLocal("i") == "true"
                val sizePt = rPr?.attrByLocal("sz")?.toFloatOrNull()?.div(100f)
                val color = rPr?.firstChildByLocal("solidFill")
                    ?.firstChildByLocal("srgbClr")
                    ?.attrByLocal("val")
                    ?.let(::parseHexColorRgb)
                spans.add(TextSpan(t, bold = bold, italic = italic, fontSizePt = sizePt, colorRgb = color))
            }
            if (spans.any { it.text.isNotBlank() }) {
                result.add(DocumentBlock.Paragraph(spans, alignment = align, spaceAfterPt = 4f))
            }
        }
        return result
    }
}
