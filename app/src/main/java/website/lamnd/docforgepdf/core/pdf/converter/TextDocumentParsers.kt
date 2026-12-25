package website.lamnd.docforgepdf.core.pdf.converter

import java.io.File
import java.nio.charset.Charset
import java.util.Locale

internal data class DecodedText(val text: String, val hasEncodingLoss: Boolean)

internal fun readTextWithBomDetection(file: File): DecodedText {
    val bytes = file.readBytes()
    if (bytes.isEmpty()) return DecodedText("", false)

    val (charset, offset) = when {
        bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
            Charsets.UTF_8 to 3
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
            Charsets.UTF_16LE to 2
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
            Charsets.UTF_16BE to 2
        else -> Charset.forName("UTF-8") to 0
    }

    val decoded = String(bytes, offset, bytes.size - offset, charset)
    return DecodedText(decoded, decoded.contains('\uFFFD'))
}

private fun encodingLossIssue(sourceFileName: String) = ConversionIssue(
    code = ConversionIssueCode.TEXT_ENCODING_LOSS,
    severity = IssueSeverity.WARNING,
    title = "Có ký tự bị lỗi bảng mã",
    detail = "Một số ký tự không phải UTF-8/UTF-16 hợp lệ và đã được thay bằng ký tự thay thế (?).",
    sourceFileName = sourceFileName
)

private fun emptyDocumentIssue(sourceFileName: String) = ConversionIssue(
    code = ConversionIssueCode.EMPTY_DOCUMENT,
    severity = IssueSeverity.ERROR,
    title = "Tài liệu không có nội dung",
    detail = "Không tìm thấy văn bản hoặc dữ liệu có thể xuất sang PDF.",
    sourceFileName = sourceFileName
)

class PlainTextParser : DocumentParser {
    override fun parse(file: File, sourceFileName: String): ParsedDocument.FlowDocument {
        val issues = mutableListOf<ConversionIssue>()
        val decoded = try {
            readTextWithBomDetection(file)
        } catch (e: Exception) {
            return ParsedDocument.FlowDocument(
                blocks = emptyList(),
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể đọc tệp văn bản",
                        detail = e.localizedMessage ?: "Lỗi đọc tệp.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }
        if (decoded.hasEncodingLoss) issues.add(encodingLossIssue(sourceFileName))

        val normalized = decoded.text.replace("\r\n", "\n").replace('\r', '\n')
        if (normalized.isBlank()) {
            issues.add(emptyDocumentIssue(sourceFileName))
            return ParsedDocument.FlowDocument(emptyList(), issues = issues)
        }

        val blocks = normalized.split('\n').map { line ->
            if (line.isBlank()) {
                DocumentBlock.Paragraph(emptyList(), spaceAfterPt = 6f)
            } else {
                DocumentBlock.Paragraph(listOf(TextSpan(line)), spaceAfterPt = 3f)
            }
        }
        return ParsedDocument.FlowDocument(blocks, issues = issues)
    }
}

class MarkdownParser : DocumentParser {
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val orderedListRegex = Regex("^\\s*(\\d+\\.)\\s+(.*)$")
    private val bulletListRegex = Regex("^\\s*[-*+]\\s+(.*)$")
    private val hrRegex = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val externalImageRegex = Regex("!\\[([^\\]]*)\\]\\((https?://[^)\\s]+)\\)")
    private val localImageRegex = Regex("!\\[([^\\]]*)\\]\\(([^)\\s]+)\\)")
    private val rawHtmlRegex = Regex("</?[a-zA-Z][a-zA-Z0-9-]*(?:\\s+[^>]*)?/?>")
    private val inlineTokenRegex = Regex("(\\*\\*[^*]+\\*\\*|__[^_]+__|\\*[^*]+\\*|_[^_]+_|`[^`]+`|\\[[^\\]]+\\]\\([^)]+\\))")

    override fun parse(file: File, sourceFileName: String): ParsedDocument.FlowDocument {
        val issues = mutableListOf<ConversionIssue>()
        val decoded = try {
            readTextWithBomDetection(file)
        } catch (e: Exception) {
            return ParsedDocument.FlowDocument(
                emptyList(),
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể đọc tệp Markdown",
                        detail = e.localizedMessage ?: "Lỗi đọc tệp.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }
        if (decoded.hasEncodingLoss) issues.add(encodingLossIssue(sourceFileName))

        val lines = decoded.text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        if (lines.all { it.isBlank() }) {
            issues.add(emptyDocumentIssue(sourceFileName))
            return ParsedDocument.FlowDocument(emptyList(), issues = issues)
        }

        val blocks = mutableListOf<DocumentBlock>()
        var hasExternalResource = false
        var hasRawHtml = false
        var hasUnsupportedBlock = false
        var hasWideTable = false
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val fence = trimmed.take(3)
                val lang = trimmed.drop(3).trim().lowercase(Locale.ROOT)
                if (lang == "mermaid" || lang == "math" || lang == "latex" || lang == "katex") {
                    hasUnsupportedBlock = true
                }
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                blocks.add(DocumentBlock.CodeBlock(codeLines.ifEmpty { listOf("") }))
                continue
            }

            if (trimmed.startsWith("$$")) {
                hasUnsupportedBlock = true
                val mathLines = mutableListOf<String>()
                val rest = trimmed.drop(2)
                if (rest.isNotBlank()) mathLines.add(rest.removeSuffix("$$").trim())
                if (!trimmed.endsWith("$$") || trimmed.length == 2) {
                    i++
                    while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                        mathLines.add(lines[i])
                        i++
                    }
                    if (i < lines.size) {
                        val last = lines[i].trim().removeSuffix("$$").trim()
                        if (last.isNotEmpty()) mathLines.add(last)
                        i++
                    }
                } else {
                    i++
                }
                blocks.add(DocumentBlock.CodeBlock(mathLines.ifEmpty { listOf("") }))
                continue
            }

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            if (hrRegex.matches(trimmed)) {
                blocks.add(DocumentBlock.HorizontalRule)
                i++
                continue
            }

            headingRegex.matchEntire(trimmed)?.let { m ->
                val level = m.groupValues[1].length.coerceIn(1, 6)
                val (clean, htmlFound, extFound) = stripImagesAndHtml(m.groupValues[2])
                if (htmlFound) hasRawHtml = true
                if (extFound) hasExternalResource = true
                blocks.add(DocumentBlock.Heading(level, parseInlineSpans(clean)))
                i++
                continue
            }

            // GFM table detection
            if (trimmed.contains('|') && i + 1 < lines.size && isGfmSeparatorRow(lines[i + 1])) {
                val headers = splitGfmRow(trimmed)
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && lines[i].trim().let { it.isNotEmpty() && it.contains('|') }) {
                    rows.add(splitGfmRow(lines[i].trim()))
                    i++
                }
                if (headers.size > 6 || rows.any { it.size > 6 }) hasWideTable = true
                blocks.add(DocumentBlock.TableBlock(headers, rows, hasHeaderRow = true))
                continue
            }

            if (trimmed.startsWith(">")) {
                val quoteText = trimmed.removePrefix(">").trim()
                val (clean, htmlFound, extFound) = stripImagesAndHtml(quoteText)
                if (htmlFound) hasRawHtml = true
                if (extFound) hasExternalResource = true
                blocks.add(
                    DocumentBlock.Paragraph(
                        spans = parseInlineSpans(clean),
                        indentPt = 14f,
                        spaceAfterPt = 4f,
                        isQuote = true
                    )
                )
                i++
                continue
            }

            orderedListRegex.matchEntire(line)?.let { m ->
                val (clean, htmlFound, extFound) = stripImagesAndHtml(m.groupValues[2])
                if (htmlFound) hasRawHtml = true
                if (extFound) hasExternalResource = true
                blocks.add(
                    DocumentBlock.Paragraph(
                        spans = parseInlineSpans(clean),
                        indentPt = 14f,
                        spaceAfterPt = 3f,
                        bulletPrefix = m.groupValues[1] + " "
                    )
                )
                i++
                continue
            }

            bulletListRegex.matchEntire(line)?.let { m ->
                val (clean, htmlFound, extFound) = stripImagesAndHtml(m.groupValues[1])
                if (htmlFound) hasRawHtml = true
                if (extFound) hasExternalResource = true
                blocks.add(
                    DocumentBlock.Paragraph(
                        spans = parseInlineSpans(clean),
                        indentPt = 14f,
                        spaceAfterPt = 3f,
                        bulletPrefix = "• "
                    )
                )
                i++
                continue
            }

            val (clean, htmlFound, extFound) = stripImagesAndHtml(trimmed)
            if (htmlFound) hasRawHtml = true
            if (extFound) hasExternalResource = true
            if (clean.isNotBlank()) {
                blocks.add(DocumentBlock.Paragraph(parseInlineSpans(clean)))
            }
            i++
        }

        if (hasExternalResource) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.EXTERNAL_RESOURCE_SKIPPED,
                    severity = IssueSeverity.WARNING,
                    title = "Đã bỏ qua ảnh ngoài hoặc ảnh cục bộ",
                    detail = "Chế độ offline không tải ảnh từ URL http/https và không thể nhúng đường dẫn ảnh cục bộ khi chỉ chọn tệp Markdown.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasRawHtml) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.RAW_HTML_STRIPPED,
                    severity = IssueSeverity.WARNING,
                    title = "Đã loại bỏ thẻ HTML thô trong Markdown",
                    detail = "Các thẻ HTML nhúng trực tiếp không được render kiểu dáng, chỉ giữ phần văn bản.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasUnsupportedBlock) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.UNSUPPORTED_BLOCK_SIMPLIFIED,
                    severity = IssueSeverity.WARNING,
                    title = "Biểu đồ/công thức được hiển thị dạng văn bản thô",
                    detail = "Các khối mermaid hoặc công thức LaTeX được giữ dưới dạng khối mã thay vì vẽ đồ họa.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasWideTable) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT,
                    severity = IssueSeverity.WARNING,
                    title = "Bảng Markdown có nhiều cột",
                    detail = "Bảng vượt quá 6 cột có thể được chia nhóm hoặc thu nhỏ chữ để vừa khổ giấy.",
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

    private fun stripImagesAndHtml(input: String): Triple<String, Boolean, Boolean> {
        var extFound = false
        var text = externalImageRegex.replace(input) { m ->
            extFound = true
            val alt = m.groupValues[1]
            if (alt.isNotBlank()) "[Ảnh ngoài: $alt]" else "[Ảnh ngoài đã bỏ qua]"
        }
        text = localImageRegex.replace(text) { m ->
            extFound = true
            val alt = m.groupValues[1]
            if (alt.isNotBlank()) "[Ảnh cục bộ: $alt]" else "[Ảnh cục bộ đã bỏ qua]"
        }
        val htmlFound = rawHtmlRegex.containsMatchIn(text)
        if (htmlFound) {
            text = rawHtmlRegex.replace(text, "")
        }
        return Triple(text.trim(), htmlFound, extFound)
    }

    private fun parseInlineSpans(text: String): List<TextSpan> {
        if (text.isEmpty()) return emptyList()
        val spans = mutableListOf<TextSpan>()
        var cursor = 0
        for (match in inlineTokenRegex.findAll(text)) {
            if (match.range.first > cursor) {
                spans.add(TextSpan(text.substring(cursor, match.range.first)))
            }
            val token = match.value
            when {
                (token.startsWith("**") && token.endsWith("**")) ||
                    (token.startsWith("__") && token.endsWith("__")) ->
                    spans.add(TextSpan(token.substring(2, token.length - 2), bold = true))
                (token.startsWith("*") && token.endsWith("*")) ||
                    (token.startsWith("_") && token.endsWith("_")) ->
                    spans.add(TextSpan(token.substring(1, token.length - 1), italic = true))
                token.startsWith("`") && token.endsWith("`") ->
                    spans.add(TextSpan(token.substring(1, token.length - 1), code = true))
                token.startsWith("[") -> {
                    val label = token.substringAfter('[').substringBefore(']')
                    val url = token.substringAfter("](", "").removeSuffix(")")
                    spans.add(
                        TextSpan(
                            text = if (url.startsWith("http")) "$label ($url)" else label,
                            underline = true,
                            colorRgb = 0x1D4ED8
                        )
                    )
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            spans.add(TextSpan(text.substring(cursor)))
        }
        return spans
    }

    private fun isGfmSeparatorRow(line: String): Boolean {
        val cells = splitGfmRow(line.trim())
        return cells.isNotEmpty() && cells.all { it.matches(Regex("^:?-{2,}:?$")) }
    }

    private fun splitGfmRow(line: String): List<String> =
        line.trim()
            .removePrefix("|")
            .removeSuffix("|")
            .split('|')
            .map { it.trim() }
}

class CsvParser : DocumentParser {
    override fun parse(file: File, sourceFileName: String): ParsedDocument.FlowDocument {
        val issues = mutableListOf<ConversionIssue>()
        val decoded = try {
            readTextWithBomDetection(file)
        } catch (e: Exception) {
            return ParsedDocument.FlowDocument(
                emptyList(),
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể đọc tệp CSV",
                        detail = e.localizedMessage ?: "Lỗi đọc tệp.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }
        if (decoded.hasEncodingLoss) issues.add(encodingLossIssue(sourceFileName))

        val text = decoded.text.replace("\r\n", "\n").replace('\r', '\n')
        if (text.isBlank()) {
            issues.add(emptyDocumentIssue(sourceFileName))
            return ParsedDocument.FlowDocument(emptyList(), issues = issues)
        }

        val delimiter = if (sourceFileName.lowercase(Locale.ROOT).endsWith(".tsv")) {
            '\t'
        } else {
            detectDelimiter(text)
        }

        val allRows = parseRfc4180(text, delimiter)
            .filter { row -> row.any { it.isNotBlank() } }

        if (allRows.isEmpty()) {
            issues.add(emptyDocumentIssue(sourceFileName))
            return ParsedDocument.FlowDocument(emptyList(), issues = issues)
        }

        val colCount = allRows.maxOf { it.size }
        val normalizedRows = allRows.map { row ->
            if (row.size < colCount) row + List(colCount - row.size) { "" } else row
        }

        val headers = normalizedRows.first()
        val dataRows = normalizedRows.drop(1)
        val isWide = colCount > 6

        if (isWide) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT,
                    severity = IssueSeverity.WARNING,
                    title = "Bảng có $colCount cột",
                    detail = "Bảng rộng hơn 6 cột nên PDF sẽ ưu tiên xoay ngang và có thể chia nhóm cột để đảm bảo dễ đọc.",
                    sourceFileName = sourceFileName
                )
            )
        }

        return ParsedDocument.FlowDocument(
            blocks = listOf(
                DocumentBlock.TableBlock(
                    headers = headers,
                    rows = dataRows,
                    hasHeaderRow = true
                )
            ),
            preferredLandscape = isWide,
            issues = issues
        )
    }

    private fun detectDelimiter(text: String): Char {
        val sampleLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        val candidates = listOf(',', ';', '\t')
        return candidates.maxByOrNull { delim -> sampleLine.count { it == delim } }
            ?.takeIf { delim -> sampleLine.contains(delim) }
            ?: ','
    }

    private fun parseRfc4180(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(field.toString().trim())
                        field.clear()
                    }
                    '\n' -> {
                        currentRow.add(field.toString().trim())
                        field.clear()
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString().trim())
            rows.add(currentRow.toList())
        }
        return rows
    }
}

class SimpleHtmlParser : DocumentParser {
    private val scriptRegex = Regex("(?is)<script[^>]*>.*?</script>")
    private val styleBlockRegex = Regex("(?is)<style[^>]*>.*?</style>")
    private val commentRegex = Regex("(?s)<!--.*?-->")
    private val headBlockRegex = Regex("(?is)<head[^>]*>.*?</head>")
    private val inlineStyleAttrRegex = Regex("(?i)\\sstyle\\s*=")
    private val stylesheetLinkRegex = Regex("(?i)<link[^>]+rel\\s*=\\s*[\"']?stylesheet")
    private val externalImgRegex = Regex("(?i)<img\\b[^>]*\\bsrc\\s*=")
    private val iframeRegex = Regex("(?i)<iframe\\b")
    private val tokenRegex = Regex("(?is)(<[^>]+>|[^<]+)")
    private val tagNameRegex = Regex("^</?([a-zA-Z][a-zA-Z0-9]*)")
    private val numericEntityRegex = Regex("&#(x?[0-9a-fA-F]+);")

    override fun parse(file: File, sourceFileName: String): ParsedDocument.FlowDocument {
        val issues = mutableListOf<ConversionIssue>()
        val decoded = try {
            readTextWithBomDetection(file)
        } catch (e: Exception) {
            return ParsedDocument.FlowDocument(
                emptyList(),
                issues = listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                        severity = IssueSeverity.ERROR,
                        title = "Không thể đọc tệp HTML",
                        detail = e.localizedMessage ?: "Lỗi đọc tệp.",
                        sourceFileName = sourceFileName
                    )
                )
            )
        }
        if (decoded.hasEncodingLoss) issues.add(encodingLossIssue(sourceFileName))

        val raw = decoded.text
        if (raw.isBlank()) {
            issues.add(emptyDocumentIssue(sourceFileName))
            return ParsedDocument.FlowDocument(emptyList(), issues = issues)
        }

        val hasCss = styleBlockRegex.containsMatchIn(raw) ||
            inlineStyleAttrRegex.containsMatchIn(raw) ||
            stylesheetLinkRegex.containsMatchIn(raw)
        val hasExternal = externalImgRegex.containsMatchIn(raw) || iframeRegex.containsMatchIn(raw)

        // shortcut: regex-based HTML stripper instead of full DOM parser (jsoup); handles standard structured docs, skips complex malformed nesting.
        val body = raw
            .replace(commentRegex, "")
            .replace(scriptRegex, "")
            .replace(styleBlockRegex, "")
            .replace(headBlockRegex, "")

        val blocks = mutableListOf<DocumentBlock>()
        val currentSpans = mutableListOf<TextSpan>()
        var bold = false
        var italic = false
        var underline = false
        var inCode = false
        var inPre = false
        var inQuote = false
        var headingLevel = 0
        var bulletPrefix: String? = null
        var olCounter = 0
        val preLines = StringBuilder()

        var inTable = false
        var tableRows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        var currentCell = StringBuilder()
        var inCell = false

        fun flushParagraph(spaceAfter: Float = 6f) {
            val cleaned = currentSpans.filter { it.text.isNotEmpty() }
            if (cleaned.any { it.text.isNotBlank() }) {
                if (headingLevel > 0) {
                    blocks.add(DocumentBlock.Heading(headingLevel.coerceIn(1, 6), cleaned))
                } else {
                    blocks.add(
                        DocumentBlock.Paragraph(
                            spans = cleaned,
                            indentPt = if (inQuote || bulletPrefix != null) 14f else 0f,
                            spaceAfterPt = spaceAfter,
                            isQuote = inQuote,
                            bulletPrefix = bulletPrefix
                        )
                    )
                }
            }
            currentSpans.clear()
        }

        for (match in tokenRegex.findAll(body)) {
            val token = match.value
            if (token.startsWith("<")) {
                val isClosing = token.startsWith("</")
                val tag = tagNameRegex.find(token)?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: continue

                when {
                    tag in setOf("h1", "h2", "h3", "h4", "h5", "h6") -> {
                        if (!isClosing) {
                            flushParagraph()
                            headingLevel = tag.drop(1).toIntOrNull() ?: 1
                        } else {
                            flushParagraph(spaceAfter = 6f)
                            headingLevel = 0
                        }
                    }
                    tag == "p" || tag == "div" -> flushParagraph(spaceAfter = 5f)
                    tag == "br" -> {
                        if (inPre) preLines.append('\n')
                        else if (inCell) currentCell.append(' ')
                        else flushParagraph(spaceAfter = 2f)
                    }
                    tag == "hr" -> {
                        flushParagraph()
                        blocks.add(DocumentBlock.HorizontalRule)
                    }
                    tag == "b" || tag == "strong" -> bold = !isClosing
                    tag == "i" || tag == "em" -> italic = !isClosing
                    tag == "u" -> underline = !isClosing
                    tag == "code" -> inCode = !isClosing
                    tag == "pre" -> {
                        if (!isClosing) {
                            flushParagraph()
                            inPre = true
                            preLines.clear()
                        } else {
                            inPre = false
                            blocks.add(
                                DocumentBlock.CodeBlock(
                                    unescapeHtml(preLines.toString())
                                        .replace("\r\n", "\n")
                                        .split('\n')
                                )
                            )
                        }
                    }
                    tag == "blockquote" -> {
                        flushParagraph()
                        inQuote = !isClosing
                    }
                    tag == "ol" -> {
                        flushParagraph()
                        olCounter = if (!isClosing) 1 else 0
                    }
                    tag == "ul" -> {
                        flushParagraph()
                        olCounter = 0
                    }
                    tag == "li" -> {
                        if (!isClosing) {
                            flushParagraph(spaceAfter = 2f)
                            bulletPrefix = if (olCounter > 0) "${olCounter++}. " else "• "
                        } else {
                            flushParagraph(spaceAfter = 2f)
                            bulletPrefix = null
                        }
                    }
                    tag == "table" -> {
                        if (!isClosing) {
                            flushParagraph()
                            inTable = true
                            tableRows = mutableListOf()
                        } else {
                            inTable = false
                            if (tableRows.isNotEmpty()) {
                                val maxCols = tableRows.maxOf { it.size }.coerceAtLeast(1)
                                val norm = tableRows.map { r ->
                                    if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r
                                }
                                blocks.add(
                                    DocumentBlock.TableBlock(
                                        headers = norm.first(),
                                        rows = norm.drop(1),
                                        hasHeaderRow = true
                                    )
                                )
                                if (maxCols > 6) {
                                    issues.add(
                                        ConversionIssue(
                                            code = ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT,
                                            severity = IssueSeverity.WARNING,
                                            title = "Bảng HTML rộng ($maxCols cột)",
                                            detail = "Bảng sẽ được chia nhóm hoặc thu nhỏ chữ để vừa trang PDF.",
                                            sourceFileName = sourceFileName
                                        )
                                    )
                                }
                            }
                        }
                    }
                    tag == "tr" && inTable -> {
                        if (!isClosing) {
                            currentRow = mutableListOf()
                        } else if (currentRow.isNotEmpty()) {
                            tableRows.add(currentRow.toList())
                            currentRow = mutableListOf()
                        }
                    }
                    (tag == "td" || tag == "th") && inTable -> {
                        if (!isClosing) {
                            inCell = true
                            currentCell.clear()
                        } else {
                            inCell = false
                            currentRow.add(unescapeHtml(currentCell.toString()).replace(Regex("\\s+"), " ").trim())
                        }
                    }
                }
            } else {
                val text = unescapeHtml(token)
                when {
                    inPre -> preLines.append(text)
                    inCell -> currentCell.append(text)
                    else -> {
                        val collapsed = text.replace(Regex("\\s+"), " ")
                        if (collapsed.isNotEmpty()) {
                            currentSpans.add(
                                TextSpan(
                                    text = collapsed,
                                    bold = bold,
                                    italic = italic,
                                    underline = underline,
                                    code = inCode
                                )
                            )
                        }
                    }
                }
            }
        }
        flushParagraph()

        if (hasCss) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.HTML_CSS_SIMPLIFIED,
                    severity = IssueSeverity.WARNING,
                    title = "CSS & bố cục HTML đã được đơn giản hóa",
                    detail = "Màu nền, flexbox/grid, vị trí tuyệt đối và stylesheet CSS không được áp dụng khi chuyển đổi offline.",
                    sourceFileName = sourceFileName
                )
            )
        }
        if (hasExternal) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.EXTERNAL_RESOURCE_SKIPPED,
                    severity = IssueSeverity.WARNING,
                    title = "Đã bỏ qua ảnh hoặc iframe nhúng",
                    detail = "Chế độ offline không tải tài nguyên từ URL http/https và không thể đọc ảnh đường dẫn cục bộ từ tệp HTML đơn lẻ.",
                    sourceFileName = sourceFileName
                )
            )
        }

        val hasWideTable = blocks.any { it is DocumentBlock.TableBlock && it.headers.size > 6 }
        if (blocks.isEmpty()) {
            issues.add(emptyDocumentIssue(sourceFileName))
        }
        return ParsedDocument.FlowDocument(blocks, preferredLandscape = hasWideTable, issues = issues)
    }

    private fun unescapeHtml(input: String): String {
        val named = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        return numericEntityRegex.replace(named) { m ->
            val raw = m.groupValues[1]
            val codePoint = if (raw.startsWith("x", ignoreCase = true)) {
                raw.drop(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull(10)
            }
            if (codePoint != null && codePoint in 1..0x10FFFF) {
                String(Character.toChars(codePoint))
            } else {
                m.value
            }
        }
    }
}
