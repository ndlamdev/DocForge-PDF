package website.lamnd.docforgepdf.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.utils.helper.FileHelper

data class PageItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val originalPageIndex: Int,
    val rotationDegrees: Float = 0f,
    val thumbnailBitmap: Bitmap? = null
)

object PdfOrganizerEngine {

    suspend fun loadPages(
        pdfFile: File
    ): List<PageItem> = withContext(Dispatchers.IO) {

        val pages = mutableListOf<PageItem>()

        try {
            ParcelFileDescriptor.open(
                pdfFile,
                ParcelFileDescriptor.MODE_READ_ONLY
            ).use { pfd ->

                PdfRenderer(pfd).use { renderer ->

                    for (i in 0 until renderer.pageCount) {

                        coroutineContext.ensureActive()

                        renderer.openPage(i).use { page ->

                            val width = (page.width / 2).coerceAtLeast(1)
                            val height = (page.height / 2).coerceAtLeast(1)

                            val bitmap = createBitmap(width, height)

                            page.render(
                                bitmap,
                                null,
                                null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )

                            pages.add(
                                PageItem(
                                    originalPageIndex = i,
                                    thumbnailBitmap = bitmap
                                )
                            )
                        }
                    }
                }
            }

            pages

        } catch (e: CancellationException) {
            pages.forEach { it.thumbnailBitmap?.recycle() }
            throw e
        } catch (e: Exception) {
            pages.forEach { it.thumbnailBitmap?.recycle() }
            throw e
        }
    }

    fun saveOrganizedPdf(
        sourceFile: File,
        pages: List<PageItem>,
        originalFileName: String
    ): File? {
        return try {
            val appDir = FileHelper.getDocForgeOutputDir()
            val outputFile = File(appDir, "DocForgePdf_${originalFileName.substring(0, originalFileName.lastIndexOf("."))}.pdf")

            PDDocument.load(sourceFile).use { srcDoc ->
                PDDocument().use { newDoc ->
                    pages.forEach { item ->
                        val srcPage = srcDoc.getPage(item.originalPageIndex)
                        val importedPage = newDoc.importPage(srcPage)
                        if (item.rotationDegrees != 0f) {
                            val currentRot = importedPage.rotation
                            importedPage.rotation =
                                ((currentRot + item.rotationDegrees.toInt()) % 360)
                        }
                    }

                    outputFile.parentFile?.mkdirs()
                    newDoc.save(outputFile)
                }
                outputFile
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
