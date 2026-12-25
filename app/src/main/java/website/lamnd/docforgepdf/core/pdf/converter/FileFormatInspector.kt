package website.lamnd.docforgepdf.core.pdf.converter

import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.zip.ZipFile

object FileFormatInspector {

    private const val HEADER_READ_BYTES = 32
    private const val TEXT_PROBE_BYTES = 4096
    private const val SUPPORTED_LIST =
        "JPG, PNG, WEBP, BMP, HEIC/HEIF, GIF, DOCX, XLSX, PPTX, TXT, MD, CSV, HTML"

    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    private val PLAIN_TEXT_EXTS = setOf("txt", "log", "json", "xml", "yaml", "yml", "ini")
    private val MARKDOWN_EXTS = setOf("md", "markdown")
    private val CSV_EXTS = setOf("csv", "tsv")
    private val HTML_EXTS = setOf("html", "htm")
    private val OOXML_EXTS = setOf("docx", "xlsx", "pptx")
    private val LEGACY_OFFICE_EXTS = setOf("doc", "xls", "ppt")
    private val HEIF_BRANDS = setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1", "heif")

    fun inspect(
        file: File,
        displayName: String,
        mimeHint: String? = null,
        maxSizeBytes: Long = 50L * 1024 * 1024
    ): PreflightResult {
        if (!file.exists() || !file.canRead()) {
            return rejected(
                code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                title = "Không thể đọc tệp",
                detail = "Tệp không tồn tại hoặc ứng dụng không có quyền đọc.",
                fileName = displayName,
                fileSize = 0L
            )
        }

        val size = file.length()
        if (size <= 0L) {
            return rejected(
                code = ConversionIssueCode.EMPTY_DOCUMENT,
                title = "Tệp rỗng",
                detail = "Tệp không có dữ liệu để chuyển đổi.",
                fileName = displayName,
                fileSize = 0L
            )
        }
        if (size > maxSizeBytes) {
            val maxMb = maxSizeBytes / (1024 * 1024)
            return rejected(
                code = ConversionIssueCode.FILE_TOO_LARGE,
                title = "Tệp vượt quá giới hạn",
                detail = "Dung lượng vượt quá ${maxMb} MB. Vui lòng nén hoặc chia nhỏ tệp trước khi chuyển đổi.",
                fileName = displayName,
                fileSize = size
            )
        }

        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val header = readBytes(file, HEADER_READ_BYTES)

        if (startsWith(header, byteArrayOf('%'.code.toByte(), 'P'.code.toByte(), 'D'.code.toByte(), 'F'.code.toByte(), '-'.code.toByte()))) {
            return rejected(
                code = ConversionIssueCode.ALREADY_PDF,
                title = "Tệp đã là PDF",
                detail = "Hãy dùng tính năng Đọc PDF, Gộp PDF hoặc Chỉnh sửa PDF thay vì chuyển đổi.",
                fileName = displayName,
                detectedMime = "application/pdf",
                fileSize = size
            )
        }

        if (startsWith(header, OLE2_MAGIC)) {
            return when {
                ext in OOXML_EXTS -> rejected(
                    code = ConversionIssueCode.ENCRYPTED_DOCUMENT,
                    title = "Tài liệu có mật khẩu / mã hóa",
                    detail = "Tệp .$ext này đang được bảo vệ bằng mật khẩu (dạng OLE2). Vui lòng gỡ mật khẩu rồi thử lại.",
                    fileName = displayName,
                    fileSize = size
                )
                ext in LEGACY_OFFICE_EXTS -> rejected(
                    code = ConversionIssueCode.UNSUPPORTED_LEGACY_OFFICE,
                    title = "Định dạng Office cũ (.$ext) chưa được hỗ trợ",
                    detail = "Ứng dụng chỉ hỗ trợ chuẩn OOXML (.docx, .xlsx, .pptx). Vui lòng mở bằng Office/Google Docs và lưu lại sang định dạng mới.",
                    fileName = displayName,
                    fileSize = size
                )
                else -> unsupported(displayName, size, mimeHint)
            }
        }

        detectImage(file, header, displayName, size)?.let { return it }

        if (isZipHeader(header)) {
            return inspectZipContainer(file, displayName, size)
        }

        val normalizedMime = mimeHint?.lowercase(Locale.ROOT)
        val textFormat = when {
            ext in PLAIN_TEXT_EXTS -> SupportedFileFormat.PLAIN_TEXT
            ext in MARKDOWN_EXTS -> SupportedFileFormat.MARKDOWN
            ext in CSV_EXTS -> SupportedFileFormat.CSV
            ext in HTML_EXTS -> SupportedFileFormat.HTML
            ext.isEmpty() && normalizedMime == "text/plain" -> SupportedFileFormat.PLAIN_TEXT
            ext.isEmpty() && normalizedMime == "text/csv" -> SupportedFileFormat.CSV
            ext.isEmpty() && normalizedMime == "text/html" -> SupportedFileFormat.HTML
            ext.isEmpty() && normalizedMime == "text/markdown" -> SupportedFileFormat.MARKDOWN
            else -> null
        }

        if (textFormat != null) {
            if (looksLikeBinary(file)) {
                return rejected(
                    code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                    title = "Nội dung tệp không phải văn bản hợp lệ",
                    detail = "Tệp mang đuôi .$ext nhưng chứa dữ liệu nhị phân nên không thể đọc như văn bản.",
                    fileName = displayName,
                    fileSize = size
                )
            }
            val (expectation, warnings, mime) = when (textFormat) {
                SupportedFileFormat.PLAIN_TEXT -> Triple(FidelityExpectation.EXACT_OR_HIGH, emptyList(), "text/plain")
                SupportedFileFormat.MARKDOWN -> Triple(
                    FidelityExpectation.BEST_EFFORT_WITH_WARNINGS,
                    listOf(
                        ConversionIssue(
                            code = ConversionIssueCode.UNSUPPORTED_BLOCK_SIMPLIFIED,
                            severity = IssueSeverity.INFO,
                            title = "Chuyển đổi Markdown cơ bản",
                            detail = "Hỗ trợ tiêu đề, định dạng chữ, danh sách, bảng GFM và khối mã. HTML thô hoặc ảnh ngoài sẽ bị bỏ qua.",
                            sourceFileName = displayName
                        )
                    ),
                    "text/markdown"
                )
                SupportedFileFormat.CSV -> Triple(
                    FidelityExpectation.BEST_EFFORT_WITH_WARNINGS,
                    listOf(
                        ConversionIssue(
                            code = ConversionIssueCode.TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT,
                            severity = IssueSeverity.INFO,
                            title = "Bảng CSV được dàn trang tự động",
                            detail = "Nếu bảng có quá nhiều cột, các cột sẽ được chia nhóm hoặc thu nhỏ chữ để vừa khổ giấy.",
                            sourceFileName = displayName
                        )
                    ),
                    "text/csv"
                )
                SupportedFileFormat.HTML -> Triple(
                    FidelityExpectation.BEST_EFFORT_WITH_WARNINGS,
                    listOf(
                        ConversionIssue(
                            code = ConversionIssueCode.HTML_CSS_SIMPLIFIED,
                            severity = IssueSeverity.WARNING,
                            title = "CSS & bố cục HTML sẽ được đơn giản hóa",
                            detail = "Chỉ trích xuất cấu trúc văn bản và bảng cơ bản; CSS phức tạp, JavaScript và tài nguyên từ Internet sẽ không được render.",
                            sourceFileName = displayName
                        )
                    ),
                    "text/html"
                )
                else -> Triple(FidelityExpectation.UNSUPPORTED, emptyList(), null)
            }
            return PreflightResult(
                format = textFormat,
                expectation = expectation,
                detectedMime = mime,
                fileSizeBytes = size,
                warnings = warnings
            )
        }

        if (ext in LEGACY_OFFICE_EXTS) {
            return rejected(
                code = ConversionIssueCode.UNSUPPORTED_LEGACY_OFFICE,
                title = "Định dạng Office cũ (.$ext) chưa được hỗ trợ",
                detail = "Vui lòng lưu lại tệp dưới dạng .docx, .xlsx hoặc .pptx trước khi chuyển đổi.",
                fileName = displayName,
                fileSize = size
            )
        }

        return unsupported(displayName, size, mimeHint)
    }

    private fun inspectZipContainer(file: File, displayName: String, size: Long): PreflightResult {
        return try {
            ZipFile(file).use { zip ->
                val (format, mime, detail) = when {
                    zip.getEntry("word/document.xml") != null -> Triple(
                        SupportedFileFormat.DOCX,
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "Chuyển đổi offline giữ nội dung, kiểu chữ cơ bản, bảng và ảnh nhúng. Font đặc thù, bố cục nhiều cột, header/footer hoặc biểu đồ có thể khác so với Word."
                    )
                    zip.getEntry("xl/workbook.xml") != null -> Triple(
                        SupportedFileFormat.XLSX,
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "Chuyển đổi offline xuất giá trị ô và bảng tính theo từng sheet. Công thức dùng giá trị đã lưu sẵn, biểu đồ và định dạng màu nâng cao có thể bị đơn giản hóa."
                    )
                    zip.getEntry("ppt/presentation.xml") != null -> Triple(
                        SupportedFileFormat.PPTX,
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        "Chuyển đổi offline dựng lại bố cục từng slide ở mức cơ bản. Theme/Master slide, hiệu ứng, biểu đồ và hình khối phức tạp có thể lệch so với PowerPoint."
                    )
                    else -> return unsupported(displayName, size, "application/zip")
                }

                val warningCode = when (format) {
                    SupportedFileFormat.DOCX -> ConversionIssueCode.DOCX_COMPLEX_LAYOUT_SIMPLIFIED
                    SupportedFileFormat.XLSX -> ConversionIssueCode.XLSX_STYLING_SIMPLIFIED
                    SupportedFileFormat.PPTX -> ConversionIssueCode.PPTX_THEME_AND_MASTER_OMITTED
                    else -> ConversionIssueCode.UNSUPPORTED_BLOCK_SIMPLIFIED
                }

                PreflightResult(
                    format = format,
                    expectation = FidelityExpectation.BEST_EFFORT_WITH_WARNINGS,
                    detectedMime = mime,
                    fileSizeBytes = size,
                    warnings = listOf(
                        ConversionIssue(
                            code = warningCode,
                            severity = IssueSeverity.WARNING,
                            title = "Chuyển đổi ${format.label} ở chế độ Best-Effort",
                            detail = detail,
                            sourceFileName = displayName
                        )
                    )
                )
            }
        } catch (_: Exception) {
            rejected(
                code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                title = "Tệp bị hỏng hoặc không đúng cấu trúc",
                detail = "Không thể mở cấu trúc nén của tệp tài liệu này.",
                fileName = displayName,
                fileSize = size
            )
        }
    }

    private fun detectImage(
        file: File,
        header: ByteArray,
        displayName: String,
        size: Long
    ): PreflightResult? {
        val isJpeg = header.size >= 3 &&
            header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()
        if (isJpeg) return imageResult("image/jpeg", size)

        val isPng = header.size >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte() &&
            header[4] == 0x0D.toByte() && header[5] == 0x0A.toByte() &&
            header[6] == 0x1A.toByte() && header[7] == 0x0A.toByte()
        if (isPng) return imageResult("image/png", size)

        val isBmp = header.size >= 2 && header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte()
        if (isBmp) return imageResult("image/bmp", size)

        val isGif = header.size >= 6 &&
            (startsWith(header, "GIF87a".toByteArray(Charsets.US_ASCII)) ||
                startsWith(header, "GIF89a".toByteArray(Charsets.US_ASCII)))
        if (isGif) {
            val warnings = if (isAnimatedGif(file)) {
                listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.IMAGE_ANIMATED_FIRST_FRAME,
                        severity = IssueSeverity.WARNING,
                        title = "Ảnh GIF động chỉ giữ khung hình đầu",
                        detail = "PDF không hỗ trợ ảnh động; chỉ khung hình đầu tiên của GIF sẽ được đưa vào tệp PDF.",
                        sourceFileName = displayName
                    )
                )
            } else {
                emptyList()
            }
            return imageResult("image/gif", size, warnings)
        }

        val isWebp = header.size >= 12 &&
            startsWith(header, "RIFF".toByteArray(Charsets.US_ASCII)) &&
            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
        if (isWebp) {
            val warnings = if (isAnimatedWebp(file)) {
                listOf(
                    ConversionIssue(
                        code = ConversionIssueCode.IMAGE_ANIMATED_FIRST_FRAME,
                        severity = IssueSeverity.WARNING,
                        title = "Ảnh WEBP động chỉ giữ khung hình đầu",
                        detail = "PDF chỉ hỗ trợ ảnh tĩnh; khung hình đầu tiên của WEBP sẽ được chuyển đổi.",
                        sourceFileName = displayName
                    )
                )
            } else {
                emptyList()
            }
            return imageResult("image/webp", size, warnings)
        }

        val isHeif = header.size >= 12 &&
            header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte() &&
            String(header, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT) in HEIF_BRANDS
        if (isHeif) return imageResult("image/heic", size)

        return null
    }

    private fun imageResult(
        mime: String,
        size: Long,
        warnings: List<ConversionIssue> = emptyList()
    ) = PreflightResult(
        format = SupportedFileFormat.IMAGE,
        expectation = FidelityExpectation.EXACT_OR_HIGH,
        detectedMime = mime,
        fileSizeBytes = size,
        warnings = warnings
    )

    // shortcut: scans up to 256 KB for multiple GIF image descriptors (0x2C) or GCE blocks (0x21 0xF9); avoids full LZW parse.
    private fun isAnimatedGif(file: File): Boolean {
        val bytes = readBytes(file, 256 * 1024)
        var gceCount = 0
        var i = 13
        while (i < bytes.size - 1) {
            if (bytes[i] == 0x21.toByte() && bytes[i + 1] == 0xF9.toByte()) {
                gceCount++
                if (gceCount >= 2) return true
                i += 7
                continue
            }
            i++
        }
        return false
    }

    // Checks RIFF/WEBP header window for VP8X animation flag or ANIM chunk.
    private fun isAnimatedWebp(file: File): Boolean {
        val bytes = readBytes(file, 4096)
        if (bytes.size >= 21 &&
            bytes[12] == 'V'.code.toByte() && bytes[13] == 'P'.code.toByte() &&
            bytes[14] == '8'.code.toByte() && bytes[15] == 'X'.code.toByte()
        ) {
            if ((bytes[20].toInt() and 0x02) != 0) return true
        }
        val anim = "ANIM".toByteArray(Charsets.US_ASCII)
        outer@ for (i in 12..bytes.size - anim.size) {
            for (j in anim.indices) {
                if (bytes[i + j] != anim[j]) continue@outer
            }
            return true
        }
        return false
    }

    private fun looksLikeBinary(file: File): Boolean {
        val bytes = readBytes(file, TEXT_PROBE_BYTES)
        if (bytes.isEmpty()) return false
        val hasUtf16Bom = bytes.size >= 2 && (
            (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
            )
        if (hasUtf16Bom) return false
        return bytes.any { it == 0.toByte() }
    }

    private fun isZipHeader(header: ByteArray): Boolean =
        header.size >= 4 &&
            header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() && header[3] == 0x04.toByte()

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) {
            if (data[i] != prefix[i]) return false
        }
        return true
    }

    private fun readBytes(file: File, maxLen: Int): ByteArray {
        val target = minOf(file.length(), maxLen.toLong()).toInt().coerceAtLeast(0)
        if (target == 0) return ByteArray(0)
        return FileInputStream(file).use { input ->
            val buffer = ByteArray(target)
            var total = 0
            while (total < target) {
                val read = input.read(buffer, total, target - total)
                if (read <= 0) break
                total += read
            }
            if (total == buffer.size) buffer else buffer.copyOf(total)
        }
    }

    private fun unsupported(displayName: String, size: Long, mimeHint: String?) = rejected(
        code = ConversionIssueCode.UNSUPPORTED_FORMAT,
        title = "Định dạng chưa được hỗ trợ",
        detail = "Chỉ hỗ trợ: $SUPPORTED_LIST.",
        fileName = displayName,
        detectedMime = mimeHint,
        fileSize = size
    )

    private fun rejected(
        code: ConversionIssueCode,
        title: String,
        detail: String,
        fileName: String,
        detectedMime: String? = null,
        fileSize: Long
    ) = PreflightResult(
        format = SupportedFileFormat.UNSUPPORTED,
        expectation = FidelityExpectation.UNSUPPORTED,
        detectedMime = detectedMime,
        fileSizeBytes = fileSize,
        rejectionError = ConversionIssue(
            code = code,
            severity = IssueSeverity.ERROR,
            title = title,
            detail = detail,
            sourceFileName = fileName
        )
    )
}
