package website.lamnd.docforgepdf.core.pdf.converter

import website.lamnd.docforgepdf.core.pdf.PdfMargin
import website.lamnd.docforgepdf.core.pdf.PdfOrientation
import website.lamnd.docforgepdf.core.pdf.PdfPageSize
import java.io.File

enum class SupportedFileFormat(val label: String, val isImage: Boolean) {
    IMAGE("Hình ảnh", true),
    PLAIN_TEXT("Văn bản", false),
    MARKDOWN("Markdown", false),
    CSV("Bảng CSV", false),
    HTML("Trang HTML", false),
    DOCX("Word (DOCX)", false),
    XLSX("Excel (XLSX)", false),
    PPTX("PowerPoint (PPTX)", false),
    UNSUPPORTED("Không hỗ trợ", false)
}

enum class FidelityExpectation {
    EXACT_OR_HIGH,
    BEST_EFFORT_WITH_WARNINGS,
    UNSUPPORTED
}

enum class IssueSeverity { INFO, WARNING, ERROR }

enum class ConversionFidelityLevel {
    HIGH,
    PARTIAL_LAYOUT_DRIFT,
    DEGRADED
}

enum class ConversionStage { PREPARING, PARSING, RENDERING, VERIFYING, FINALIZING }

enum class ConversionIssueCode {
    ALREADY_PDF,
    UNSUPPORTED_LEGACY_OFFICE,
    UNSUPPORTED_FORMAT,
    ENCRYPTED_DOCUMENT,
    CORRUPTED_OR_UNREADABLE,
    EMPTY_DOCUMENT,
    FILE_TOO_LARGE,
    IMAGE_ANIMATED_FIRST_FRAME,
    IMAGE_DOWNSCALED,
    IMAGE_ALPHA_FLATTENED,
    IMAGE_DECODE_FAILED,
    TEXT_ENCODING_LOSS,
    FONT_FALLBACK_APPLIED,
    EXTERNAL_RESOURCE_SKIPPED,
    RAW_HTML_STRIPPED,
    HTML_CSS_SIMPLIFIED,
    UNSUPPORTED_BLOCK_SIMPLIFIED,
    TABLE_COLUMNS_WIDE_SCALED_OR_SPLIT,
    DOCX_CUSTOM_FONTS_SUBSTITUTED,
    DOCX_COMPLEX_LAYOUT_SIMPLIFIED,
    DOCX_UNSUPPORTED_ELEMENTS_SKIPPED,
    DOCX_HEADERS_FOOTERS_OMITTED,
    DOCX_MERGED_TABLE_SIMPLIFIED,
    XLSX_FORMULAS_CACHED_OR_MISSING,
    XLSX_CHARTS_OR_DRAWINGS_SKIPPED,
    XLSX_WIDE_SHEET_SCALED_OR_SPLIT,
    XLSX_MERGED_CELLS_SIMPLIFIED,
    XLSX_STYLING_SIMPLIFIED,
    PPTX_THEME_AND_MASTER_OMITTED,
    PPTX_SHAPES_CHARTS_SIMPLIFIED,
    PPTX_TEXT_OVERFLOW_POSSIBLE,
    PPTX_MEDIA_SKIPPED,
    OUTPUT_BLANK_PAGE_DETECTED,
    LAYOUT_CONTENT_CLIPPED,
    PARTIAL_FILE_SKIPPED,
    OUTPUT_WRITE_FAILED,
    INTERNAL_ERROR
}

data class ConversionIssue(
    val code: ConversionIssueCode,
    val severity: IssueSeverity,
    val title: String,
    val detail: String,
    val sourceFileName: String? = null,
    val location: String? = null
)

data class PreflightResult(
    val format: SupportedFileFormat,
    val expectation: FidelityExpectation,
    val detectedMime: String?,
    val fileSizeBytes: Long,
    val warnings: List<ConversionIssue> = emptyList(),
    val rejectionError: ConversionIssue? = null
)

data class ConverterSourceFile(
    val id: String,
    val file: File,
    val displayName: String,
    val mimeType: String? = null,
    val preflight: PreflightResult
)

data class ConversionOptions(
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val orientation: PdfOrientation = PdfOrientation.AUTO,
    val margin: PdfMargin = PdfMargin.SMALL,
    val imageQuality: Int = 90,
    val maxImageDimensionPx: Int = 3000,
    val maxInputFileSizeBytes: Long = 50L * 1024 * 1024
)

data class ConversionProgress(
    val currentFileIndex: Int,
    val totalFiles: Int,
    val currentFileName: String,
    val stage: ConversionStage
)

data class FileConversionSummary(
    val fileName: String,
    val format: SupportedFileFormat,
    val pagesGenerated: Int,
    val fidelityLevel: ConversionFidelityLevel,
    val issues: List<ConversionIssue>,
    val succeeded: Boolean
)

data class ConversionReport(
    val outputFile: File,
    val fileName: String,
    val fileSizeBytes: Long,
    val totalPages: Int,
    val thumbnailPath: String?,
    val overallFidelity: ConversionFidelityLevel,
    val fileSummaries: List<FileConversionSummary>,
    val issues: List<ConversionIssue>,
    val verificationPassed: Boolean
)

sealed interface ConversionResult {
    data class Success(val report: ConversionReport) : ConversionResult
    data class Failure(
        val code: ConversionIssueCode,
        val message: String,
        val issues: List<ConversionIssue> = emptyList(),
        val cause: Throwable? = null
    ) : ConversionResult
}

enum class TextAlignment { LEFT, CENTER, RIGHT, JUSTIFY }

data class TextSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val code: Boolean = false,
    val fontSizePt: Float? = null,
    val colorRgb: Int? = null
)

sealed interface DocumentBlock {
    data class Heading(
        val level: Int,
        val spans: List<TextSpan>,
        val alignment: TextAlignment = TextAlignment.LEFT
    ) : DocumentBlock

    data class Paragraph(
        val spans: List<TextSpan>,
        val alignment: TextAlignment = TextAlignment.LEFT,
        val indentPt: Float = 0f,
        val spaceAfterPt: Float = 6f,
        val isQuote: Boolean = false,
        val bulletPrefix: String? = null
    ) : DocumentBlock

    data class CodeBlock(val lines: List<String>) : DocumentBlock

    data class TableBlock(
        val headers: List<String>,
        val rows: List<List<String>>,
        val title: String? = null,
        val hasHeaderRow: Boolean = true
    ) : DocumentBlock

    data class EmbeddedImage(
        val bytes: ByteArray,
        val mimeHint: String? = null,
        val widthPt: Float? = null,
        val heightPt: Float? = null,
        val caption: String? = null
    ) : DocumentBlock {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is EmbeddedImage) return false
            return bytes.contentEquals(other.bytes) &&
                mimeHint == other.mimeHint &&
                widthPt == other.widthPt &&
                heightPt == other.heightPt &&
                caption == other.caption
        }

        override fun hashCode(): Int {
            var result = bytes.contentHashCode()
            result = 31 * result + (mimeHint?.hashCode() ?: 0)
            result = 31 * result + (widthPt?.hashCode() ?: 0)
            result = 31 * result + (heightPt?.hashCode() ?: 0)
            result = 31 * result + (caption?.hashCode() ?: 0)
            return result
        }
    }

    object HorizontalRule : DocumentBlock
    object PageBreak : DocumentBlock
}

data class SlideElement(
    val leftRatio: Float,
    val topRatio: Float,
    val widthRatio: Float,
    val heightRatio: Float,
    val paragraphs: List<DocumentBlock.Paragraph> = emptyList(),
    val table: DocumentBlock.TableBlock? = null,
    val imageBytes: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SlideElement) return false
        return leftRatio == other.leftRatio &&
            topRatio == other.topRatio &&
            widthRatio == other.widthRatio &&
            heightRatio == other.heightRatio &&
            paragraphs == other.paragraphs &&
            table == other.table &&
            imageBytes.contentEquals(other.imageBytes)
    }

    override fun hashCode(): Int {
        var result = leftRatio.hashCode()
        result = 31 * result + topRatio.hashCode()
        result = 31 * result + widthRatio.hashCode()
        result = 31 * result + heightRatio.hashCode()
        result = 31 * result + paragraphs.hashCode()
        result = 31 * result + (table?.hashCode() ?: 0)
        result = 31 * result + (imageBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class SlidePage(
    val slideNumber: Int,
    val aspectWidthPt: Float,
    val aspectHeightPt: Float,
    val elements: List<SlideElement>
)

sealed interface ParsedDocument {
    val issues: List<ConversionIssue>

    data class FlowDocument(
        val blocks: List<DocumentBlock>,
        val preferredLandscape: Boolean = false,
        override val issues: List<ConversionIssue> = emptyList()
    ) : ParsedDocument

    data class SlideDeckDocument(
        val slides: List<SlidePage>,
        override val issues: List<ConversionIssue> = emptyList()
    ) : ParsedDocument
}

interface DocumentParser {
    fun parse(file: File, sourceFileName: String): ParsedDocument
}
