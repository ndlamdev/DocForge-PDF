package website.lamnd.docforgepdf.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

data class PageItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val originalPageIndex: Int,
    val rotationDegrees: Float = 0f,
    val thumbnailBitmap: Bitmap? = null
)

object PdfOrganizerEngine {

    fun loadPages(context: Context, pdfFile: File): List<PageItem> {
        val pages = mutableListOf<PageItem>()
        try {
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            for (i in 0 until renderer.pageCount) {
                val page = renderer.openPage(i)
                val bitmap = Bitmap.createBitmap(
                    page.width / 2,
                    page.height / 2,
                    Bitmap.Config.ARGB_8888
                )
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                pages.add(PageItem(originalPageIndex = i, thumbnailBitmap = bitmap))
            }
            renderer.close()
            pfd.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return pages
    }

    fun saveOrganizedPdf(
        sourceFile: File,
        pages: List<PageItem>,
        outputFile: File
    ): Boolean {
        return try {
            val srcDoc = PDDocument.load(sourceFile)
            val newDoc = PDDocument()

            pages.forEach { item ->
                val srcPage = srcDoc.getPage(item.originalPageIndex)
                val importedPage = newDoc.importPage(srcPage)
                if (item.rotationDegrees != 0f) {
                    val currentRot = importedPage.rotation
                    importedPage.rotation = ((currentRot + item.rotationDegrees.toInt()) % 360)
                }
            }

            outputFile.parentFile?.mkdirs()
            newDoc.save(outputFile)
            newDoc.close()
            srcDoc.close()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
