package website.lamnd.docforgepdf.core.pdf.converter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import website.lamnd.docforgepdf.core.pdf.PdfOrientation
import website.lamnd.docforgepdf.core.pdf.PdfPageSize
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.core.graphics.createBitmap

data class SanitizedTextResult(
    val text: String,
    val missingGlyphCount: Int
)

/** Pure-JVM text sanitization and wrapping so PDFBox showText() never throws on unsupported glyphs. */
object PdfTextSanitizer {
    private val ZERO_WIDTH_AND_CONTROL = setOf('\r', '\u200B', '\u200C', '\u200D', '\uFEFF')

    fun sanitize(raw: String, canEncode: (Char) -> Boolean): SanitizedTextResult {
        if (raw.isEmpty()) return SanitizedTextResult("", 0)
        val sb = StringBuilder(raw.length)
        var missing = 0
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            val mapped = when (ch) {
                '\uF0B7', '\uF076', '\uF06C' -> "•"
                '\uF0A7', '\uF0D8', '\uF0FC' -> "▪"
                '\u00A0' -> " "
                '\t' -> "    "
                '\u2013', '\u2014' -> "-"
                '\u2018', '\u2019' -> "'"
                '\u201C', '\u201D' -> "\""
                '\u2026' -> "..."
                else -> null
            }
            if (mapped != null) {
                for (mc in mapped) {
                    if (canEncode(mc)) {
                        sb.append(mc)
                    } else {
                        sb.append('?')
                        missing++
                    }
                }
                i++
                continue
            }
            if (ch in ZERO_WIDTH_AND_CONTROL || (ch.code < 0x20 && ch != '\n')) {
                i++
                continue
            }
            // Drop lone or astral-plane surrogate pairs cleanly if font cannot encode them.
            if (Character.isHighSurrogate(ch)) {
                sb.append('?')
                missing++
                if (i + 1 < raw.length && Character.isLowSurrogate(raw[i + 1])) i += 2 else i++
                continue
            }
            if (Character.isLowSurrogate(ch)) {
                sb.append('?')
                missing++
                i++
                continue
            }
            if (ch == '\n' || canEncode(ch)) {
                sb.append(ch)
            } else {
                sb.append('?')
                missing++
            }
            i++
        }
        return SanitizedTextResult(sb.toString(), missing)
    }

    fun wrapText(
        text: String,
        maxWidthPt: Float,
        measureWidth: (String) -> Float
    ): List<String> {
        if (text.isEmpty()) return listOf("")
        val safeMax = maxWidthPt.coerceAtLeast(10f)
        val result = mutableListOf<String>()

        for (rawLine in text.split('\n')) {
            if (rawLine.isEmpty()) {
                result.add("")
                continue
            }
            val words = rawLine.split(Regex("(?<=\\s)|(?=\\s)")).filter { it.isNotEmpty() }
            var current = StringBuilder()

            for (word in words) {
                val candidate =
                    if (current.isEmpty()) word.trimStart() else current.toString() + word
                if (measureWidth(candidate) <= safeMax) {
                    current = StringBuilder(candidate)
                } else {
                    if (current.isNotEmpty()) {
                        result.add(current.toString().trimEnd())
                        current.clear()
                    }
                    val trimmedWord = word.trimStart()
                    if (trimmedWord.isEmpty()) continue
                    if (measureWidth(trimmedWord) <= safeMax) {
                        current.append(trimmedWord)
                    } else {
                        // Break single ultra-long token by character so nothing overflows the box.
                        for (ch in trimmedWord) {
                            val next = current.toString() + ch
                            if (current.isNotEmpty() && measureWidth(next) > safeMax) {
                                result.add(current.toString())
                                current.clear()
                            }
                            current.append(ch)
                        }
                    }
                }
            }
            if (current.isNotEmpty()) {
                result.add(current.toString().trimEnd())
            }
        }
        return result.ifEmpty { listOf("") }
    }
}

class PdfFontSet(
    val regular: PDType0Font,
    val bold: PDType0Font,
    val italic: PDType0Font,
    val boldItalic: PDType0Font
) {
    private val encodeCache = HashMap<Char, Boolean>(256)

    fun pick(isBold: Boolean, isItalic: Boolean): PDType0Font = when {
        isBold && isItalic -> boldItalic
        isBold -> bold
        isItalic -> italic
        else -> regular
    }

    fun canEncode(ch: Char): Boolean {
        encodeCache[ch]?.let { return it }
        val ok = try {
            regular.encode(ch.toString())
            true
        } catch (_: Exception) {
            false
        }
        encodeCache[ch] = ok
        return ok
    }

    fun measureWidth(font: PDType0Font, fontSizePt: Float, text: String): Float {
        if (text.isEmpty()) return 0f
        return try {
            font.getStringWidth(text) / 1000f * fontSizePt
        } catch (_: Exception) {
            text.length * fontSizePt * 0.5f
        }
    }
}

object PdfFontProvider {
    fun load(context: Context, doc: PDDocument): PdfFontSet {
        val assets = context.applicationContext.assets
        fun loadFont(name: String): PDType0Font = assets.open("fonts/$name").use { stream ->
            PDType0Font.load(doc, stream, true)
        }
        return PdfFontSet(
            regular = loadFont("NotoSans-Regular.ttf"),
            bold = loadFont("NotoSans-Bold.ttf"),
            italic = loadFont("NotoSans-Italic.ttf"),
            boldItalic = loadFont("NotoSans-BoldItalic.ttf")
        )
    }
}

data class LayoutRenderResult(
    val pagesAdded: Int,
    val issues: List<ConversionIssue>
)

object PdfDocumentLayoutEngine {

    private const val DEFAULT_BODY_SIZE = 10.5f
    private const val DEFAULT_TABLE_SIZE = 8.5f
    private const val MIN_TABLE_SIZE = 7.5f
    private const val MIN_TEXT_MARGIN_PT = 24f

    fun renderDocument(
        document: PDDocument,
        fonts: PdfFontSet,
        parsed: ParsedDocument,
        sourceFileName: String,
        options: ConversionOptions
    ): LayoutRenderResult = when (parsed) {
        is ParsedDocument.FlowDocument -> renderFlowDocument(
            document,
            fonts,
            parsed,
            sourceFileName,
            options
        )

        is ParsedDocument.SlideDeckDocument -> renderSlideDeck(
            document,
            fonts,
            parsed,
            sourceFileName
        )
    }

    private fun renderFlowDocument(
        doc: PDDocument,
        fonts: PdfFontSet,
        parsed: ParsedDocument.FlowDocument,
        sourceFileName: String,
        options: ConversionOptions
    ): LayoutRenderResult {
        val issues = mutableListOf<ConversionIssue>()
        var missingGlyphs = 0
        var wideTableNoted = false
        var clippedNoted = false

        val [pageW, pageH] = resolveTextPageDimensions(options, parsed.preferredLandscape)
        val margin = max(options.margin.marginPoints, MIN_TEXT_MARGIN_PT)
        val contentW = (pageW - margin * 2).coerceAtLeast(100f)
        val topY = pageH - margin

        var pagesAdded = 0
        var currentPage: PDPage? = null
        var cs: PDPageContentStream? = null
        var y = topY
        var pendingPageBreak = false

        fun openNewPage() {
            cs?.close()
            val page = PDPage(PDRectangle(pageW, pageH))
            doc.addPage(page)
            currentPage = page
            cs = PDPageContentStream(doc, page)
            pagesAdded++
            y = topY
        }

        fun flushPendingPageBreak() {
            if (pendingPageBreak) {
                openNewPage()
                pendingPageBreak = false
            }
        }

        fun ensureSpace(neededPt: Float) {
            if (currentPage == null || y - neededPt < margin) {
                openNewPage()
            }
        }

        fun sanitize(raw: String): String {
            val res = PdfTextSanitizer.sanitize(raw, fonts::canEncode)
            missingGlyphs += res.missingGlyphCount
            return res.text
        }

        fun drawTextLine(
            stream: PDPageContentStream,
            font: PDType0Font,
            size: Float,
            text: String,
            x: Float,
            baselineY: Float,
            colorRgb: Int = 0x111827,
            underline: Boolean = false
        ) {
            if (text.isEmpty()) return
            stream.setNonStrokingColor(
                ((colorRgb shr 16) and 0xFF) / 255f,
                ((colorRgb shr 8) and 0xFF) / 255f,
                (colorRgb and 0xFF) / 255f
            )
            stream.setFont(font, size)
            stream.beginText()
            stream.newLineAtOffset(x, baselineY)
            stream.showText(text)
            stream.endText()
            if (underline) {
                val w = fonts.measureWidth(font, size, text)
                stream.setStrokingColor(
                    ((colorRgb shr 16) and 0xFF) / 255f,
                    ((colorRgb shr 8) and 0xFF) / 255f,
                    (colorRgb and 0xFF) / 255f
                )
                stream.setLineWidth(0.5f)
                stream.moveTo(x, baselineY - 1.5f)
                stream.lineTo(x + w, baselineY - 1.5f)
                stream.stroke()
            }
        }

        fun drawRichParagraph(
            spans: List<TextSpan>,
            baseSize: Float,
            alignment: TextAlignment,
            indentPt: Float,
            spaceAfterPt: Float,
            isQuote: Boolean,
            bulletPrefix: String?,
            isHeading: Boolean
        ) {
            if (spans.isEmpty()) {
                ensureSpace(baseSize * 0.8f)
                y -= baseSize * 0.8f
                return
            }

            val firstStyle = spans.first()
            val hasUniformStyle = spans.all {
                it.bold == firstStyle.bold && it.italic == firstStyle.italic &&
                        it.underline == firstStyle.underline && it.colorRgb == firstStyle.colorRgb &&
                        it.fontSizePt == firstStyle.fontSizePt
            }
            val availableW = (contentW - indentPt).coerceAtLeast(40f)
            val fontSize = (firstStyle.fontSizePt ?: baseSize).coerceIn(7f, 34f)
            val lineHeight = fontSize * 1.38f

            val drawFont = fonts.pick(isHeading || firstStyle.bold, firstStyle.italic)
            val prefixSafe = bulletPrefix?.let(::sanitize).orEmpty()
            val fullText = if (hasUniformStyle) {
                prefixSafe + sanitize(spans.joinToString("") { it.text })
            } else {
                // Keep mixed inline styling via per-span draw on single line flow or merged sanitize.
                prefixSafe + sanitize(spans.joinToString("") { it.text })
            }
            val lines = PdfTextSanitizer.wrapText(fullText, availableW) { s ->
                fonts.measureWidth(drawFont, fontSize, s)
            }

            val textColor = firstStyle.colorRgb ?: if (isQuote) 0x4B5563 else 0x111827
            for (lineIdx in lines.indices) {
                ensureSpace(lineHeight)
                val stream = cs ?: continue
                val line = lines[lineIdx]

                if (isQuote) {
                    stream.setStrokingColor(156 / 255f, 163 / 255f, 175 / 255f)
                    stream.setLineWidth(2f)
                    stream.moveTo(margin + 4f, y)
                    stream.lineTo(margin + 4f, y - lineHeight + 2f)
                    stream.stroke()
                }

                val lineW = fonts.measureWidth(drawFont, fontSize, line)
                val x = when (alignment) {
                    TextAlignment.CENTER -> margin + indentPt + (availableW - lineW) / 2f
                    TextAlignment.RIGHT -> margin + indentPt + (availableW - lineW)
                    else -> margin + indentPt
                }.coerceAtLeast(margin)

                val baselineY = y - fontSize
                if (hasUniformStyle || lines.size > 1 || isHeading) {
                    drawTextLine(
                        stream = stream,
                        font = drawFont,
                        size = fontSize,
                        text = line,
                        x = x,
                        baselineY = baselineY,
                        colorRgb = textColor,
                        underline = firstStyle.underline
                    )
                } else {
                    // Single-line mixed inline runs (bold/italic/underline/color).
                    var cursorX = x
                    if (prefixSafe.isNotEmpty()) {
                        drawTextLine(
                            stream,
                            fonts.regular,
                            fontSize,
                            prefixSafe,
                            cursorX,
                            baselineY,
                            textColor
                        )
                        cursorX += fonts.measureWidth(fonts.regular, fontSize, prefixSafe)
                    }
                    for ((text, bold, italic, underline, _, _, fontSizePt, colorRgb) in spans) {
                        val sFont = fonts.pick(bold, italic)
                        val sSize = (fontSizePt ?: baseSize).coerceIn(7f, 34f)
                        val sText = sanitize(text)
                        val sColor = colorRgb ?: textColor
                        drawTextLine(
                            stream,
                            sFont,
                            sSize,
                            sText,
                            cursorX,
                            baselineY,
                            sColor,
                            underline
                        )
                        cursorX += fonts.measureWidth(sFont, sSize, sText)
                    }
                }
                y -= lineHeight
            }
            y -= spaceAfterPt
        }

        fun drawTableBlock(table: DocumentBlock.TableBlock) {
            val allCols = table.headers.size.coerceAtLeast(1)
            val minColWidth = 62f
            val maxColsPerBand = max(1, (contentW / minColWidth).toInt())
            val fontSize = if (allCols > 5) MIN_TABLE_SIZE else DEFAULT_TABLE_SIZE
            val lineHeight = fontSize * 1.32f
            val cellPad = 4f

            if (allCols > maxColsPerBand) {
                wideTableNoted = true
            }

            if (!table.title.isNullOrBlank()) {
                drawRichParagraph(
                    spans = listOf(TextSpan(table.title, bold = true)),
                    baseSize = 12f,
                    alignment = TextAlignment.LEFT,
                    indentPt = 0f,
                    spaceAfterPt = 4f,
                    isQuote = false,
                    bulletPrefix = null,
                    isHeading = true
                )
            }

            var startCol = 0
            while (startCol < allCols) {
                val endCol = min(startCol + maxColsPerBand, allCols)
                val bandCols = endCol - startCol
                val colW = contentW / bandCols

                if (allCols > maxColsPerBand) {
                    val bandLabel = "Cột ${startCol + 1}–$endCol / $allCols"
                    ensureSpace(14f)
                    cs?.let {
                        drawTextLine(
                            it,
                            fonts.italic,
                            8f,
                            sanitize(bandLabel),
                            margin,
                            y - 8f,
                            0x6B7280
                        )
                    }
                    y -= 13f
                }

                fun drawRow(cells: List<String>, isHeader: Boolean) {
                    val rowFont = if (isHeader) fonts.bold else fonts.regular
                    val wrappedCells = (startCol until endCol).map { colIdx ->
                        val raw = cells.getOrNull(colIdx).orEmpty()
                        PdfTextSanitizer.wrapText(
                            sanitize(raw),
                            (colW - cellPad * 2).coerceAtLeast(16f)
                        ) { s ->
                            fonts.measureWidth(rowFont, fontSize, s)
                        }
                    }
                    val maxLines = wrappedCells.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                    val rowH = maxLines * lineHeight + cellPad * 2
                    val maxAllowedRowH = (topY - margin) * 0.9f
                    val drawRowH = if (rowH > maxAllowedRowH) {
                        clippedNoted = true
                        maxAllowedRowH
                    } else {
                        rowH
                    }
                    val willBreak = currentPage == null || y - drawRowH < margin
                    if (willBreak) {
                        openNewPage()
                        if (!isHeader && table.hasHeaderRow) {
                            drawRow(table.headers, isHeader = true)
                        }
                    }
                    val stream = cs ?: return
                    if (isHeader) {
                        stream.setNonStrokingColor(229 / 255f, 231 / 255f, 235 / 255f)
                        stream.addRect(margin, y - drawRowH, contentW, drawRowH)
                        stream.fill()
                    }
                    stream.setStrokingColor(156 / 255f, 163 / 255f, 175 / 255f)
                    stream.setLineWidth(0.5f)
                    stream.addRect(margin, y - drawRowH, contentW, drawRowH)
                    stream.stroke()

                    for (c in 0 until bandCols) {
                        val cellX = margin + c * colW
                        if (c > 0) {
                            stream.moveTo(cellX, y)
                            stream.lineTo(cellX, y - drawRowH)
                            stream.stroke()
                        }
                        val linesToDraw = wrappedCells[c]
                        var lineY = y - cellPad - fontSize
                        for (line in linesToDraw) {
                            if (lineY < y - drawRowH + 1f) break
                            drawTextLine(
                                stream,
                                rowFont,
                                fontSize,
                                line,
                                cellX + cellPad,
                                lineY,
                                0x111827
                            )
                            lineY -= lineHeight
                        }
                    }
                    y -= drawRowH
                }

                if (table.hasHeaderRow) drawRow(table.headers, isHeader = true)
                for (row in table.rows) drawRow(row, isHeader = false)

                y -= 8f
                startCol = endCol
            }
        }

        fun drawEmbeddedImage(block: DocumentBlock.EmbeddedImage) {
            val bmp = try {
                BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size)
            } catch (_: Exception) {
                null
            } ?: return

            var whiteBmp: Bitmap? = null
            try {
                val drawBmp = if (bmp.hasAlpha()) {
                    flattenAlphaToWhite(bmp).also { whiteBmp = it }
                } else {
                    bmp
                }
                val aspect = drawBmp.width.toFloat() / drawBmp.height.coerceAtLeast(1).toFloat()
                val maxH = (topY - margin) * 0.75f
                var targetW = min(contentW, block.widthPt ?: contentW)
                var targetH = targetW / aspect.coerceAtLeast(0.05f)
                if (targetH > maxH) {
                    targetH = maxH
                    targetW = targetH * aspect
                }
                ensureSpace(targetH + 8f)
                val pdImg = JPEGFactory.createFromImage(
                    doc,
                    drawBmp,
                    (options.imageQuality / 100f).coerceIn(0.4f, 0.95f)
                )
                val x = margin + (contentW - targetW) / 2f
                cs?.drawImage(pdImg, x, y - targetH, targetW, targetH)
                y -= targetH + 8f
            } catch (_: Exception) {
                clippedNoted = true
            } finally {
                whiteBmp?.recycle()
                bmp.recycle()
            }
        }

        cs.use { cs ->
            for (block in parsed.blocks) {
                when (block) {
                    is DocumentBlock.Heading -> {
                        flushPendingPageBreak()
                        val size = when (block.level) {
                            1 -> 18f
                            2 -> 15f
                            3 -> 13f
                            else -> 11.5f
                        }
                        if (currentPage != null) y -= 4f
                        drawRichParagraph(
                            spans = block.spans,
                            baseSize = size,
                            alignment = block.alignment,
                            indentPt = 0f,
                            spaceAfterPt = 6f,
                            isQuote = false,
                            bulletPrefix = null,
                            isHeading = true
                        )
                    }

                    is DocumentBlock.Paragraph -> {
                        flushPendingPageBreak()
                        drawRichParagraph(
                            spans = block.spans,
                            baseSize = DEFAULT_BODY_SIZE,
                            alignment = block.alignment,
                            indentPt = block.indentPt,
                            spaceAfterPt = block.spaceAfterPt,
                            isQuote = block.isQuote,
                            bulletPrefix = block.bulletPrefix,
                            isHeading = false
                        )
                    }

                    is DocumentBlock.CodeBlock -> {
                        flushPendingPageBreak()
                        val codeSize = 8.8f
                        val lineH = codeSize * 1.35f
                        val pad = 6f
                        val wrappedLines = block.lines.flatMap { raw ->
                            PdfTextSanitizer.wrapText(sanitize(raw), contentW - pad * 2) { s ->
                                fonts.measureWidth(fonts.regular, codeSize, s)
                            }
                        }
                        for (line in wrappedLines) {
                            ensureSpace(lineH + 2f)
                            val stream = cs ?: continue
                            stream.setNonStrokingColor(243 / 255f, 244 / 255f, 246 / 255f)
                            stream.addRect(margin, y - lineH - 2f, contentW, lineH + 2f)
                            stream.fill()
                            drawTextLine(
                                stream,
                                fonts.regular,
                                codeSize,
                                line,
                                margin + pad,
                                y - codeSize,
                                0x1F2937
                            )
                            y -= lineH + 2f
                        }
                        y -= 6f
                    }

                    is DocumentBlock.TableBlock -> {
                        flushPendingPageBreak()
                        drawTableBlock(block)
                    }

                    is DocumentBlock.EmbeddedImage -> {
                        flushPendingPageBreak()
                        drawEmbeddedImage(block)
                    }

                    is DocumentBlock.HorizontalRule -> {
                        flushPendingPageBreak()
                        ensureSpace(12f)
                        cs?.let { stream ->
                            stream.setStrokingColor(209 / 255f, 213 / 255f, 219 / 255f)
                            stream.setLineWidth(0.75f)
                            stream.moveTo(margin, y - 5f)
                            stream.lineTo(margin + contentW, y - 5f)
                            stream.stroke()
                        }
                        y -= 12f
                    }

                    is DocumentBlock.PageBreak -> {
                        if (currentPage != null) pendingPageBreak = true
                    }
                }
            }
        }

        if (missingGlyphs > 0) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.FONT_FALLBACK_APPLIED,
                    severity = IssueSeverity.WARNING,
                    title = "Thiếu glyph cho $missingGlyphs ký tự",
                    detail = "Một số ký tự đặc biệt (emoji, CJK hoặc ký hiệu hiếm) không có trong font Noto Sans và đã được thay bằng '?'.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (wideTableNoted) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT,
                    severity = IssueSeverity.WARNING,
                    title = "Bảng rộng đã được chia thành nhiều nhóm cột",
                    detail = "Để chữ không quá nhỏ, các cột bảng được tách thành từng nhóm nối tiếp nhau trên trang PDF.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (clippedNoted) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.LAYOUT_CONTENT_CLIPPED,
                    severity = IssueSeverity.WARNING,
                    title = "Một số nội dung quá lớn đã bị cắt hoặc bỏ qua",
                    detail = "Có ô bảng cao hơn 1 trang hoặc ảnh nhúng không giải mã được.",
                    sourceFileName = sourceFileName
                )
            )
        }
        return LayoutRenderResult(pagesAdded, issues)
    }

    private fun renderSlideDeck(
        doc: PDDocument,
        fonts: PdfFontSet,
        parsed: ParsedDocument.SlideDeckDocument,
        sourceFileName: String
    ): LayoutRenderResult {
        val issues = mutableListOf<ConversionIssue>()
        var missingGlyphs = 0
        var overflowDetected = false
        var pagesAdded = 0

        fun sanitize(raw: String): String {
            val res = PdfTextSanitizer.sanitize(raw, fonts::canEncode)
            missingGlyphs += res.missingGlyphCount
            return res.text
        }

        for ((slideNumber, aspectWidthPt, aspectHeightPt, elements) in parsed.slides) {
            val page = PDPage(PDRectangle(aspectWidthPt, aspectHeightPt))
            doc.addPage(page)
            pagesAdded++

            PDPageContentStream(doc, page).use { cs ->
                cs.setNonStrokingColor(1f, 1f, 1f)
                cs.addRect(0f, 0f, aspectWidthPt, aspectHeightPt)
                cs.fill()

                for ((leftRatio, topRatio, widthRatio, heightRatio, paragraphs, table, imageBytes) in elements) {
                    val left = leftRatio * aspectWidthPt
                    val width = (widthRatio * aspectWidthPt).coerceAtLeast(16f)
                    val top = aspectHeightPt - (topRatio * aspectHeightPt)
                    val height = (heightRatio * aspectHeightPt).coerceAtLeast(12f)
                    val bottom = (top - height).coerceAtLeast(0f)

                    if (imageBytes != null) {
                        val bmp = try {
                            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        } catch (_: Exception) {
                            null
                        }
                        if (bmp != null) {
                            var whiteBmp: Bitmap? = null
                            try {
                                val drawBmp = if (bmp.hasAlpha()) {
                                    flattenAlphaToWhite(bmp).also { whiteBmp = it }
                                } else {
                                    bmp
                                }
                                val pdImg = JPEGFactory.createFromImage(doc, drawBmp, 0.85f)
                                cs.drawImage(pdImg, left, bottom, width, height)
                            } finally {
                                whiteBmp?.recycle()
                                bmp.recycle()
                            }
                        }
                    }

                    if (paragraphs.isNotEmpty()) {
                        var cursorY = top - 4f
                        for ((spans, alignment, _, spaceAfterPt) in paragraphs) {
                            val first = spans.firstOrNull() ?: continue
                            val fontSize = (first.fontSizePt ?: 14f).coerceIn(8f, 36f)
                            val font = fonts.pick(first.bold, first.italic)
                            val text = sanitize(spans.joinToString("") { it.text })
                            val lines = PdfTextSanitizer.wrapText(text, width - 6f) { s ->
                                fonts.measureWidth(font, fontSize, s)
                            }
                            val lineH = fontSize * 1.25f
                            val rgb = first.colorRgb ?: 0x111827
                            cs.setNonStrokingColor(
                                ((rgb shr 16) and 0xFF) / 255f,
                                ((rgb shr 8) and 0xFF) / 255f,
                                (rgb and 0xFF) / 255f
                            )
                            cs.setFont(font, fontSize)
                            for (line in lines) {
                                if (cursorY - fontSize < bottom - 2f) {
                                    overflowDetected = true
                                    break
                                }
                                val lw = fonts.measureWidth(font, fontSize, line)
                                val lx = when (alignment) {
                                    TextAlignment.CENTER -> left + (width - lw) / 2f
                                    TextAlignment.RIGHT -> left + width - lw - 3f
                                    else -> left + 3f
                                }.coerceAtLeast(left)
                                cs.beginText()
                                cs.newLineAtOffset(lx, cursorY - fontSize)
                                cs.showText(line)
                                cs.endText()
                                cursorY -= lineH
                            }
                            cursorY -= spaceAfterPt
                        }
                    }

                    table?.let { tbl ->
                        val allRows = listOf(tbl.headers) + tbl.rows
                        val colCount = tbl.headers.size.coerceAtLeast(1)
                        val rowH = (height / allRows.size.coerceAtLeast(1)).coerceAtLeast(14f)
                        val colW = width / colCount
                        var ry = top
                        for ([rIdx, row] in allRows.withIndex()) {
                            if (ry - rowH < bottom - 2f) {
                                overflowDetected = true
                                break
                            }
                            cs.setStrokingColor(156 / 255f, 163 / 255f, 175 / 255f)
                            cs.setLineWidth(0.5f)
                            cs.addRect(left, ry - rowH, width, rowH)
                            cs.stroke()
                            val font = if (rIdx == 0) fonts.bold else fonts.regular
                            val fSize = 8.5f
                            cs.setNonStrokingColor(17 / 255f, 24 / 255f, 39 / 255f)
                            cs.setFont(font, fSize)
                            for (c in 0 until colCount) {
                                val txt = sanitize(row.getOrNull(c).orEmpty())
                                val firstLine = PdfTextSanitizer.wrapText(txt, colW - 6f) { s ->
                                    fonts.measureWidth(font, fSize, s)
                                }.firstOrNull().orEmpty()
                                cs.beginText()
                                cs.newLineAtOffset(left + c * colW + 3f, ry - fSize - 3f)
                                cs.showText(firstLine)
                                cs.endText()
                            }
                            ry -= rowH
                        }
                    }
                }

                // Subtle slide number marker at bottom-right.
                cs.setNonStrokingColor(107 / 255f, 114 / 255f, 128 / 255f)
                cs.setFont(fonts.regular, 8f)
                val label = "$slideNumber / ${parsed.slides.size}"
                val lw = fonts.measureWidth(fonts.regular, 8f, label)
                cs.beginText()
                cs.newLineAtOffset(aspectWidthPt - lw - 12f, 10f)
                cs.showText(label)
                cs.endText()
            }
        }

        if (overflowDetected) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.PPTX_TEXT_OVERFLOW_POSSIBLE,
                    severity = IssueSeverity.WARNING,
                    title = "Nội dung trong một số khung slide vượt giới hạn",
                    detail = "Do font chữ thay thế khác PowerPoint, một vài dòng chữ hoặc hàng bảng có thể bị cắt bớt trong slide.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (missingGlyphs > 0) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.FONT_FALLBACK_APPLIED,
                    severity = IssueSeverity.WARNING,
                    title = "Thiếu glyph cho $missingGlyphs ký tự",
                    detail = "Một số ký tự đặc biệt đã được thay bằng '?' vì không có trong font Noto Sans.",
                    sourceFileName = sourceFileName
                )
            )
        }
        return LayoutRenderResult(pagesAdded, issues)
    }

    private fun resolveTextPageDimensions(
        options: ConversionOptions,
        preferredLandscape: Boolean
    ): Pair<Float, Float> {
        val baseSize =
            if (options.pageSize == PdfPageSize.FIT_IMAGE) PdfPageSize.A4 else options.pageSize
        val landscape = when (options.orientation) {
            PdfOrientation.AUTO -> preferredLandscape
            PdfOrientation.PORTRAIT -> false
            PdfOrientation.LANDSCAPE -> true
        }
        return if (landscape) {
            baseSize.heightPoints to baseSize.widthPoints
        } else {
            baseSize.widthPoints to baseSize.heightPoints
        }
    }
}

object ImagePageRenderer {
    fun renderImageFile(
        document: PDDocument,
        imageFile: File,
        sourceFileName: String,
        options: ConversionOptions
    ): LayoutRenderResult {
        val issues = mutableListOf<ConversionIssue>()
        var isAnimated = false
        var wasDownscaled = false
        var originalSize = ""
        var scaledSize = ""

        val decodedBitmap: Bitmap
        try {
            val source = ImageDecoder.createSource(imageFile)
            val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxDim = max(w, h)
                if (maxDim > options.maxImageDimensionPx) {
                    val scale = options.maxImageDimensionPx.toFloat() / maxDim.toFloat()
                    val tw = (w * scale).roundToInt().coerceAtLeast(1)
                    val th = (h * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(tw, th)
                    wasDownscaled = true
                    originalSize = "${w}×${h}"
                    scaledSize = "${tw}×${th}"
                }
            }
            when (drawable) {
                is AnimatedImageDrawable -> {
                    isAnimated = true
                    val w = drawable.intrinsicWidth.coerceAtLeast(1)
                    val h = drawable.intrinsicHeight.coerceAtLeast(1)
                    val bmp = createBitmap(w, h)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    drawable.setBounds(0, 0, w, h)
                    drawable.draw(canvas)
                    decodedBitmap = bmp
                }

                is BitmapDrawable -> {
                    decodedBitmap = drawable.bitmap
                }

                else -> {
                    val w = drawable.intrinsicWidth.coerceAtLeast(1)
                    val h = drawable.intrinsicHeight.coerceAtLeast(1)
                    val bmp = createBitmap(w, h)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    drawable.setBounds(0, 0, w, h)
                    drawable.draw(canvas)
                    decodedBitmap = bmp
                }
            }
        } catch (e: Exception) {
            return LayoutRenderResult(
                pagesAdded = 0,
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.IMAGE_DECODE_FAILED,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể giải mã hình ảnh",
                        detail = e.localizedMessage
                            ?: "Tệp ảnh bị hỏng hoặc định dạng không được hỗ trợ.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }

        if (isAnimated) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.IMAGE_ANIMATED_FIRST_FRAME,
                    severity = IssueSeverity.WARNING,
                    title = "Ảnh động chỉ xuất khung hình đầu tiên",
                    detail = "PDF không hỗ trợ ảnh động (GIF/WEBP động).",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (wasDownscaled) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.IMAGE_DOWNSCALED,
                    severity = IssueSeverity.WARNING,
                    title = "Ảnh độ phân giải cao đã được thu nhỏ",
                    detail = "Kích thước giảm từ ${originalSize}px xuống ${scaledSize}px để tránh hết bộ nhớ khi xuất PDF.",
                    sourceFileName = sourceFileName
                )
            )
        }

        var flattened: Bitmap? = null
        try {
            val working = if (decodedBitmap.hasAlpha()) {
                issues.add(
                    ConversionIssue(
                        code = ConversionIssueCode.IMAGE_ALPHA_FLATTENED,
                        severity = IssueSeverity.INFO,
                        title = "Đã ghép nền trắng cho ảnh trong suốt",
                        detail = "Vùng trong suốt của ảnh PNG/WEBP được chuyển sang nền trắng.",
                        sourceFileName = sourceFileName
                    )
                )
                flattenAlphaToWhite(decodedBitmap).also { flattened = it }
            } else {
                decodedBitmap
            }

            val margin = options.margin.marginPoints
            val isLandscapeImg = working.width > working.height
            val useLandscape = when (options.orientation) {
                PdfOrientation.AUTO -> isLandscapeImg
                PdfOrientation.PORTRAIT -> false
                PdfOrientation.LANDSCAPE -> true
            }
            val [pageW, pageH] = if (options.pageSize == PdfPageSize.FIT_IMAGE) {
                working.width.toFloat().coerceAtLeast(1f) to working.height.toFloat()
                    .coerceAtLeast(1f)
            } else {
                if (useLandscape) {
                    options.pageSize.heightPoints to options.pageSize.widthPoints
                } else {
                    options.pageSize.widthPoints to options.pageSize.heightPoints
                }
            }

            val availW = max(1f, pageW - margin * 2)
            val availH = max(1f, pageH - margin * 2)
            val scale = min(availW / working.width.toFloat(), availH / working.height.toFloat())
            val drawW = working.width * scale
            val drawH = working.height * scale
            val drawX = margin + (availW - drawW) / 2f
            val drawY = margin + (availH - drawH) / 2f

            val page = PDPage(PDRectangle(pageW, pageH))
            document.addPage(page)

            val quality = (options.imageQuality / 100f).coerceIn(0.4f, 0.95f)
            val pdImg = JPEGFactory.createFromImage(document, working, quality)
            PDPageContentStream(document, page).use { cs ->
                cs.drawImage(pdImg, drawX, drawY, drawW, drawH)
            }
            return LayoutRenderResult(1, issues)
        } catch (e: Exception) {
            return LayoutRenderResult(
                pagesAdded = 0,
                issues = issues + ConversionIssue(
                    code = ConversionIssueCode.IMAGE_DECODE_FAILED,
                    severity = IssueSeverity.ERROR,
                    title = "Lỗi khi vẽ ảnh vào PDF",
                    detail = e.localizedMessage ?: "Không thể nhúng hình ảnh vào trang PDF.",
                    sourceFileName = sourceFileName
                )
            )
        } finally {
            flattened?.recycle()
            if (!decodedBitmap.isRecycled) decodedBitmap.recycle()
        }
    }
}

private fun flattenAlphaToWhite(src: Bitmap): Bitmap {
    val out = createBitmap(src.width.coerceAtLeast(1), src.height.coerceAtLeast(1))
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(src, 0f, 0f, null)
    return out
}
