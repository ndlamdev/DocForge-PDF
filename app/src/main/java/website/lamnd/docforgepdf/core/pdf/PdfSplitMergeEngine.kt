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

    suspend fun getMergeFileInfo(context: Context, file: File): MergeFileInfo = withContext(Dispatchers.IO) {
        var pages = 0
        var thumbnail: Bitmap? = null

        try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pages = renderer.pageCount
            if (pages > 0) {
                val page = renderer.openPage(0)
                val width = (page.width / 2).coerceAtLeast(100)
                val height = (page.height / 2).coerceAtLeast(100)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                thumbnail = bitmap
            }
            renderer.close()
            pfd.close()
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback using PDFBox if PdfRenderer fails
            try {
                val doc = PDDocument.load(file)
                pages = doc.numberOfPages
                doc.close()
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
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

    suspend fun loadPageThumbnails(context: Context, file: File): List<Bitmap?> = withContext(Dispatchers.IO) {
        val bitmaps = mutableListOf<Bitmap?>()
        try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            for (i in 0 until renderer.pageCount) {
                try {
                    val page = renderer.openPage(i)
                    val width = (page.width / 2.5).toInt().coerceAtLeast(120)
                    val height = (page.height / 2.5).toInt().coerceAtLeast(160)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bitmaps.add(bitmap)
                } catch (e: Exception) {
                    e.printStackTrace()
                    bitmaps.add(null)
                }
            }
            renderer.close()
            pfd.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        bitmaps
    }

    suspend fun mergePdfs(sourceFiles: List<File>, outputFile: File): Boolean = withContext(Dispatchers.IO) {
        try {
            val merger = PDFMergerUtility()
            outputFile.parentFile?.mkdirs()
            merger.destinationFileName = outputFile.absolutePath
            sourceFiles.forEach { file ->
                merger.addSource(file)
            }
            merger.mergeDocuments(null)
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
        outputBaseDir: File,
        originalFileName: String? = sourceFile.nameWithoutExtension
    ): Pair<File, List<File>> = withContext(Dispatchers.IO) {
        val resultFiles = mutableListOf<File>()
        val folderName = originalFileName ?: sourceFile.nameWithoutExtension
        val targetFolder = File(outputBaseDir, folderName)
        targetFolder.mkdirs()

        try {
            val srcDoc = PDDocument.load(sourceFile)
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
                    val splitDoc = PDDocument()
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
                    splitDoc.close()
                }
            }
            srcDoc.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        Pair(targetFolder, resultFiles)
    }
}
