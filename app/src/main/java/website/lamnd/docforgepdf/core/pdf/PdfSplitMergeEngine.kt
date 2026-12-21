package website.lamnd.docforgepdf.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import androidx.core.graphics.createBitmap
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import kotlinx.coroutines.CancellationException
import website.lamnd.docforgepdf.utils.helper.FileHelper

data class MergeFileInfo(
    val id: String = UUID.randomUUID().toString(),
    val file: File,
    val displayName: String = file.name,
    val fileSize: Long = file.length(),
    val pageCount: Int = 0,
    val lastModified: Long = file.lastModified(),
    val thumbnailBitmap: Bitmap? = null
)

object PdfSplitMergeEngine {

    suspend fun getMergeFileInfo(file: File): MergeFileInfo =
        withContext(Dispatchers.IO) {
            var pages = 0
            var thumbnail: Bitmap? = null
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pages = renderer.pageCount
                        if (pages > 0) {
                            renderer.openPage(0).use { page ->
                                val width = (page.width / 2).coerceAtLeast(100)
                                val height = (page.height / 2).coerceAtLeast(100)
                                val bitmap = createBitmap(width, height)
                                page.render(
                                    bitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )
                                thumbnail = bitmap
                            }
                        }
                    }
                }

            } catch (e: Exception) {
                e.printStackTrace()
                thumbnail?.recycle()
                // Fallback using PDFBox if PdfRenderer fails
                PDDocument.load(file).use { doc -> pages = doc.numberOfPages }
            }

            MergeFileInfo(
                file = file,
                displayName = file.name,
                fileSize = file.length(),
                pageCount = pages,
                lastModified = file.lastModified(),
                thumbnailBitmap = thumbnail
            )
        }

    suspend fun loadPageThumbnails(file: File): List<Bitmap?> =
        withContext(Dispatchers.IO) {
            val bitmaps = mutableListOf<Bitmap?>()
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            try {
                                renderer.openPage(i).use { page ->
                                    val width = (page.width / 2.5).toInt().coerceAtLeast(120)
                                    val height = (page.height / 2.5).toInt().coerceAtLeast(160)
                                    val bitmap = createBitmap(width, height)
                                    page.render(
                                        bitmap,
                                        null,
                                        null,
                                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                    )
                                    bitmaps.add(bitmap)
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                                bitmaps.add(null)
                            }
                        }
                    }
                }

            } catch (e: CancellationException) {
                bitmaps.forEach { it?.recycle() }
                throw e
            } catch (e: Exception) {
                bitmaps.forEach { it?.recycle() }
                throw e
            }
            bitmaps
        }

    suspend fun mergePdfs(sourceFiles: List<File>, outputFile: File): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val merger = PDFMergerUtility()
                outputFile.parentFile?.mkdirs()
                merger.destinationFileName = outputFile.absolutePath
                sourceFiles.forEach { file ->
                    merger.addSource(file)
                }
                merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

    /**
     * Splits a PDF into multiple parts according to cutAfterPages (0-based page indices where cut lines are placed).
     * Creates a target subfolder named after sourceFile (without extension) inside outputBaseDir,
     * and names output files sequentially starting from 1: <OriginalFileName>_1.pdf, <OriginalFileName>_2.pdf, etc.
     */
    suspend fun splitPdfByCutPoints(
        sourceFile: File,
        cutAfterPages: Set<Int>, // 0-based page index after which a cut occurs
        folder: String? = sourceFile.nameWithoutExtension
    ): Pair<File, List<File>> = withContext(Dispatchers.IO) {
        val resultFiles = mutableListOf<File>()
        val folderName = folder ?: sourceFile.nameWithoutExtension
        val targetFolder = File(FileHelper.getDocForgeOutputDir(), folderName)
        targetFolder.mkdirs()

        try {
            PDDocument.load(sourceFile).use { srcDoc ->
                val totalPages = srcDoc.numberOfPages

                if (totalPages > 0) {
                    // Calculate page index ranges for each segment
                    val ranges = mutableListOf<IntRange>()
                    var startPage = 0

                    for (pageIdx in 0 until totalPages) {
                        if (cutAfterPages.contains(pageIdx) || pageIdx == totalPages - 1) {
                            ranges.add(startPage..pageIdx)
                            startPage = pageIdx + 1
                        }
                    }

                    // If no cut points were matched and startPage < totalPages, add remainder
                    if (startPage in 0 until totalPages && (ranges.isEmpty() || ranges.last().last < totalPages - 1)) {
                        ranges.add(startPage until totalPages)
                    }

                    ranges.forEachIndexed { index, range ->
                        PDDocument().use { splitDoc ->
                            for (pageIdx in range) {
                                if (pageIdx in 0 until totalPages) {
                                    splitDoc.addPage(srcDoc.getPage(pageIdx))
                                }
                            }
                            if (splitDoc.numberOfPages > 0) {
                                val partNumber = index + 1
                                val outFile = File(targetFolder, "${folderName}_$partNumber.pdf")
                                splitDoc.save(outFile)
                                resultFiles.add(outFile)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        Pair(targetFolder, resultFiles)
    }
}
