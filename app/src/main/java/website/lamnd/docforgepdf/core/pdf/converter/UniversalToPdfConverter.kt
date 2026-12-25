package website.lamnd.docforgepdf.core.pdf.converter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.utils.helper.FileHelper
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

data class PdfVerificationResult(
    val passed: Boolean,
    val actualPageCount: Int,
    val thumbnailPath: String?,
    val issues: List<ConversionIssue>
)

object PdfOutputVerifier {
    fun verify(
        context: Context,
        pdfFile: File,
        expectedPageCount: Int,
        expectNonBlankContent: Boolean
    ): PdfVerificationResult {
        val issues = mutableListOf<ConversionIssue>()
        var actualPages = 0
        var thumbPath: String? = null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null

        try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            actualPages = renderer.pageCount

            if (actualPages <= 0) {
                issues.add(
                    ConversionIssue(
                        code = ConversionIssueCode.OUTPUT_BLANK_PAGE_DETECTED,
                        severity = IssueSeverity.ERROR,
                        title = "Tệp PDF xuất ra không có trang nào",
                        detail = "Kiểm tra hậu kỳ không đọc được trang nào trong tệp đầu ra."
                    )
                )
                return PdfVerificationResult(false, 0, null, issues)
            }

            if (actualPages != expectedPageCount) {
                issues.add(
                    ConversionIssue(
                        code = ConversionIssueCode.LAYOUT_CONTENT_CLIPPED,
                        severity = IssueSeverity.WARNING,
                        title = "Số trang đầu ra khác dự kiến",
                        detail = "Dự kiến $expectedPageCount trang nhưng PDF thực tế có $actualPages trang."
                    )
                )
            }

            // Generate first-page thumbnail for RecentFileDao.
            renderer.openPage(0).use { firstPage ->
                val tw = 300
                val th = (firstPage.height.toFloat() / firstPage.width.coerceAtLeast(1) * tw)
                    .roundToInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                try {
                    bmp.eraseColor(Color.WHITE)
                    firstPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val outThumb = File(context.cacheDir, "thumb_conv_${pdfFile.nameWithoutExtension}.jpg")
                    FileOutputStream(outThumb).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
                    }
                    thumbPath = outThumb.absolutePath
                } finally {
                    bmp.recycle()
                }
            }

            if (expectNonBlankContent) {
                val sampleIndices = buildSampleIndices(actualPages)
                val blankPages = mutableListOf<Int>()
                for (idx in sampleIndices) {
                    renderer.openPage(idx).use { page ->
                        val sw = 150
                        val sh = (page.height.toFloat() / page.width.coerceAtLeast(1) * sw)
                            .roundToInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
                        try {
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            if (isCompletelyBlank(bmp)) blankPages.add(idx + 1)
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
                if (blankPages.isNotEmpty()) {
                    issues.add(
                        ConversionIssue(
                            code = ConversionIssueCode.OUTPUT_BLANK_PAGE_DETECTED,
                            severity = IssueSeverity.ERROR,
                            title = "Phát hiện trang trắng bất thường",
                            detail = "Trang ${blankPages.joinToString(", ")} không có nội dung hiển thị. Vui lòng mở tệp để kiểm tra lại."
                        )
                    )
                }
            }

            val passed = issues.none { it.severity == IssueSeverity.ERROR }
            return PdfVerificationResult(passed, actualPages, thumbPath, issues)
        } catch (e: Exception) {
            issues.add(
                ConversionIssue(
                    code = ConversionIssueCode.INTERNAL_ERROR,
                    severity = IssueSeverity.WARNING,
                    title = "Không thể chạy kiểm tra hậu kỳ PDF",
                    detail = e.localizedMessage ?: "Lỗi mở PdfRenderer để xác minh."
                )
            )
            return PdfVerificationResult(false, actualPages, thumbPath, issues)
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    private fun buildSampleIndices(pageCount: Int): List<Int> {
        if (pageCount <= 10) return (0 until pageCount).toList()
        return ((0 until 9) + (pageCount - 1)).distinct()
    }

    private fun isCompletelyBlank(bmp: Bitmap): Boolean {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        for (px in pixels) {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            if (r < 250 || g < 250 || b < 250) return false
        }
        return true
    }
}

object UniversalToPdfConverter {

    private val DEGRADED_CODES = setOf(
        ConversionIssueCode.OUTPUT_BLANK_PAGE_DETECTED,
        ConversionIssueCode.TEXT_ENCODING_LOSS,
        ConversionIssueCode.DOCX_UNSUPPORTED_ELEMENTS_SKIPPED,
        ConversionIssueCode.XLSX_CHARTS_OR_DRAWINGS_SKIPPED,
        ConversionIssueCode.PPTX_MEDIA_SKIPPED,
        ConversionIssueCode.PARTIAL_FILE_SKIPPED
    )

    fun sanitizeOutputFileName(raw: String): String {
        val cleaned = raw.trim()
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "DocForge_Converted_${System.currentTimeMillis()}" }
        return "$cleaned.pdf"
    }

    fun computeFidelityLevel(issues: List<ConversionIssue>): ConversionFidelityLevel {
        if (issues.any { it.severity == IssueSeverity.ERROR || it.code in DEGRADED_CODES }) {
            return ConversionFidelityLevel.DEGRADED
        }
        if (issues.any { it.severity == IssueSeverity.WARNING }) {
            return ConversionFidelityLevel.PARTIAL_LAYOUT_DRIFT
        }
        return ConversionFidelityLevel.HIGH
    }

    suspend fun convert(
        context: Context,
        sources: List<ConverterSourceFile>,
        outputFileName: String,
        options: ConversionOptions = ConversionOptions(),
        onProgress: (ConversionProgress) -> Unit = {}
    ): ConversionResult = withContext(Dispatchers.IO) {
        if (sources.isEmpty()) {
            return@withContext ConversionResult.Failure(
                code = ConversionIssueCode.EMPTY_DOCUMENT,
                message = "Chưa chọn tệp nào để chuyển đổi."
            )
        }

        val finalName = sanitizeOutputFileName(outputFileName)
        val outputDir = resolveWritableOutputDir(context)
        val finalFile = File(outputDir, finalName)
        val tmpFile = File(outputDir, "${finalFile.nameWithoutExtension}.${System.currentTimeMillis()}.tmp")

        val allIssues = mutableListOf<ConversionIssue>()
        val summaries = mutableListOf<FileConversionSummary>()
        var totalPagesWritten = 0
        var fonts: PdfFontSet? = null

        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { document ->
                sources.forEachIndexed { idx, source ->
                    currentCoroutineContext().ensureActive()
                    val stepIndex = idx + 1
                    onProgress(ConversionProgress(stepIndex, sources.size, source.displayName, ConversionStage.PREPARING))

                    val fileIssues = mutableListOf<ConversionIssue>()

                    if (source.preflight.rejectionError != null) {
                        fileIssues.addAll(source.preflight.warnings)
                        val err = source.preflight.rejectionError
                        fileIssues.add(err)
                        allIssues.addAll(fileIssues)
                        allIssues.add(
                            ConversionIssue(
                                code = ConversionIssueCode.PARTIAL_FILE_SKIPPED,
                                severity = IssueSeverity.ERROR,
                                title = "Đã bỏ qua tệp không hợp lệ",
                                detail = "${source.displayName}: ${err.title}",
                                sourceFileName = source.displayName
                            )
                        )
                        summaries.add(
                            FileConversionSummary(
                                fileName = source.displayName,
                                format = source.preflight.format,
                                pagesGenerated = 0,
                                fidelityLevel = ConversionFidelityLevel.DEGRADED,
                                issues = fileIssues,
                                succeeded = false
                            )
                        )
                        return@forEachIndexed
                    }

                    try {
                        val renderResult = if (source.preflight.format.isImage) {
                            onProgress(ConversionProgress(stepIndex, sources.size, source.displayName, ConversionStage.RENDERING))
                            ImagePageRenderer.renderImageFile(context, document, source.file, source.displayName, options)
                        } else {
                            onProgress(ConversionProgress(stepIndex, sources.size, source.displayName, ConversionStage.PARSING))
                            val parser = parserFor(source.preflight.format)
                            val parsed = parser.parse(source.file, source.displayName)
                            fileIssues.addAll(parsed.issues)

                            val hasContent = when (parsed) {
                                is ParsedDocument.FlowDocument -> parsed.blocks.isNotEmpty()
                                is ParsedDocument.SlideDeckDocument -> parsed.slides.isNotEmpty()
                            }
                            if (!hasContent) {
                                LayoutRenderResult(0, emptyList())
                            } else {
                                onProgress(ConversionProgress(stepIndex, sources.size, source.displayName, ConversionStage.RENDERING))
                                val loadedFonts = fonts ?: PdfFontProvider.load(context, document).also { fonts = it }
                                PdfDocumentLayoutEngine.renderDocument(document, loadedFonts, parsed, source.displayName, options)
                            }
                        }

                        fileIssues.addAll(renderResult.issues)
                        totalPagesWritten += renderResult.pagesAdded

                        val dedupFileIssues = deduplicateIssues(fileIssues)
                        allIssues.addAll(dedupFileIssues)

                        val succeeded = renderResult.pagesAdded > 0
                        if (!succeeded) {
                            allIssues.add(
                                ConversionIssue(
                                    code = ConversionIssueCode.PARTIAL_FILE_SKIPPED,
                                    severity = IssueSeverity.ERROR,
                                    title = "Tệp không tạo được trang PDF nào",
                                    detail = "Đã bỏ qua \"${source.displayName}\" do không có nội dung hoặc lỗi khi đọc.",
                                    sourceFileName = source.displayName
                                )
                            )
                        }
                        summaries.add(
                            FileConversionSummary(
                                fileName = source.displayName,
                                format = source.preflight.format,
                                pagesGenerated = renderResult.pagesAdded,
                                fidelityLevel = if (succeeded) computeFidelityLevel(dedupFileIssues) else ConversionFidelityLevel.DEGRADED,
                                issues = dedupFileIssues,
                                succeeded = succeeded
                            )
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        val err = ConversionIssue(
                            code = ConversionIssueCode.PARTIAL_FILE_SKIPPED,
                            severity = IssueSeverity.ERROR,
                            title = "Không thể chuyển đổi tệp",
                            detail = e.localizedMessage ?: "Lỗi xử lý nội bộ.",
                            sourceFileName = source.displayName
                        )
                        fileIssues.add(err)
                        allIssues.addAll(deduplicateIssues(fileIssues))
                        summaries.add(
                            FileConversionSummary(
                                fileName = source.displayName,
                                format = source.preflight.format,
                                pagesGenerated = 0,
                                fidelityLevel = ConversionFidelityLevel.DEGRADED,
                                issues = fileIssues,
                                succeeded = false
                            )
                        )
                    }
                }

                if (totalPagesWritten <= 0) {
                    tmpFile.delete()
                    val dedup = deduplicateIssues(allIssues)
                    val firstError = dedup.firstOrNull { it.severity == IssueSeverity.ERROR }
                    return@withContext ConversionResult.Failure(
                        code = firstError?.code ?: ConversionIssueCode.EMPTY_DOCUMENT,
                        message = firstError?.detail ?: "Không tạo được trang PDF nào từ các tệp đã chọn.",
                        issues = dedup
                    )
                }

                onProgress(ConversionProgress(sources.size, sources.size, finalName, ConversionStage.FINALIZING))
                document.save(tmpFile)
            }

            currentCoroutineContext().ensureActive()
            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }

            onProgress(ConversionProgress(sources.size, sources.size, finalName, ConversionStage.VERIFYING))
            val verification = PdfOutputVerifier.verify(
                context = context,
                pdfFile = finalFile,
                expectedPageCount = totalPagesWritten,
                expectNonBlankContent = true
            )
            allIssues.addAll(verification.issues)

            val dedupAll = deduplicateIssues(allIssues)
            return@withContext ConversionResult.Success(
                ConversionReport(
                    outputFile = finalFile,
                    fileName = finalFile.name,
                    fileSizeBytes = finalFile.length(),
                    totalPages = if (verification.actualPageCount > 0) verification.actualPageCount else totalPagesWritten,
                    thumbnailPath = verification.thumbnailPath,
                    overallFidelity = computeFidelityLevel(dedupAll),
                    fileSummaries = summaries,
                    issues = dedupAll,
                    verificationPassed = verification.passed
                )
            )
        } catch (ce: CancellationException) {
            tmpFile.delete()
            throw ce
        } catch (e: Exception) {
            tmpFile.delete()
            val code = if (e.message?.contains("space", ignoreCase = true) == true) {
                ConversionIssueCode.OUTPUT_WRITE_FAILED
            } else {
                ConversionIssueCode.INTERNAL_ERROR
            }
            return@withContext ConversionResult.Failure(
                code = code,
                message = e.localizedMessage ?: "Đã xảy ra lỗi khi tạo tệp PDF.",
                issues = deduplicateIssues(allIssues),
                cause = e
            )
        }
    }

    private fun parserFor(format: SupportedFileFormat): DocumentParser = when (format) {
        SupportedFileFormat.PLAIN_TEXT -> PlainTextParser()
        SupportedFileFormat.MARKDOWN -> MarkdownParser()
        SupportedFileFormat.CSV -> CsvParser()
        SupportedFileFormat.HTML -> SimpleHtmlParser()
        SupportedFileFormat.DOCX -> DocxParser()
        SupportedFileFormat.XLSX -> XlsxParser()
        SupportedFileFormat.PPTX -> PptxParser()
        else -> PlainTextParser()
    }

    private fun deduplicateIssues(issues: List<ConversionIssue>): List<ConversionIssue> {
        val seen = LinkedHashMap<Triple<ConversionIssueCode, String?, String?>, ConversionIssue>()
        for (issue in issues) {
            val key = Triple(issue.code, issue.sourceFileName, issue.location)
            val existing = seen[key]
            // Prefer parser-specific more detailed message over generic preflight duplicate of same code.
            if (existing == null || issue.severity.ordinal > existing.severity.ordinal || issue.detail.length >= existing.detail.length) {
                seen[key] = issue
            }
        }
        return seen.values.toList()
    }

    private fun resolveWritableOutputDir(context: Context): File {
        return try {
            val dir = FileHelper.getDocForgeOutputDir()
            if (dir.exists() && dir.isDirectory && dir.canWrite()) dir else context.filesDir
        } catch (_: Exception) {
            context.filesDir
        }
    }
}
