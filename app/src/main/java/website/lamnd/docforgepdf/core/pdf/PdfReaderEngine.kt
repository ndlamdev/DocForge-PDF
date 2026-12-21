package website.lamnd.docforgepdf.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class PdfPageData(
    val pageIndex: Int,
    val bitmap: Bitmap,
    val width: Int,
    val height: Int
)

object PdfReaderEngine {

    suspend fun loadPdfPages(
        pdfFile: File,
        targetWidth: Int = 1200
    ): List<PdfPageData> = withContext(Dispatchers.IO) {
        val pages = mutableListOf<PdfPageData>()
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null

        try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val count = renderer.pageCount

            for (i in 0 until count) {
                coroutineContext.ensureActive()
                renderer.openPage(i).use { page ->
                    val originalWidth = page.width
                    val originalHeight = page.height

                    val scale = if (originalWidth > 0) targetWidth.toFloat() / originalWidth.toFloat() else 1.0f
                    val renderWidth = (originalWidth * scale).toInt().coerceAtLeast(1)
                    val renderHeight = (originalHeight * scale).toInt().coerceAtLeast(1)

                    val bitmap = createBitmap(renderWidth, renderHeight)
                    page.render(
                        bitmap,
                        null,
                        null,
                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    )

                    pages.add(
                        PdfPageData(
                            pageIndex = i,
                            bitmap = bitmap,
                            width = originalWidth,
                            height = originalHeight
                        )
                    )
                }
            }
            pages
        } catch (e: CancellationException) {
            pages.forEach { it.bitmap.recycle() }
            throw e
        } catch (e: Exception) {
            pages.forEach { it.bitmap.recycle() }
            throw e
        } finally {
            try {
                renderer?.close()
                pfd?.close()
            } catch (_: Exception) {}
        }
    }
}
