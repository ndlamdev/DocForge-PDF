package website.lamnd.docforgepdf.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

enum class PdfPageSize(val displayName: String, val widthPoints: Float, val heightPoints: Float) {
    A4("A4 (595 × 842 pt)", 595f, 842f),
    LETTER("Letter (612 × 792 pt)", 612f, 792f),
    FIT_IMAGE("Fit Image Size", 0f, 0f)
}

enum class PdfOrientation(val displayName: String) {
    AUTO("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PdfMargin(val displayName: String, val marginPoints: Float) {
    NONE("No Margin", 0f),
    SMALL("Small Margin (18 pt)", 18f),
    MEDIUM("Medium Margin (36 pt)", 36f)
}

data class PdfExportOptions(
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val orientation: PdfOrientation = PdfOrientation.AUTO,
    val margin: PdfMargin = PdfMargin.NONE,
    val compressionQuality: Int = 90
)

data class PdfGenerationResult(
    val file: File,
    val fileSize: Long,
    val pageCount: Int,
    val thumbnailPath: String?
)

object ImageToPdfEngine {

    fun generatePdf(
        context: Context,
        bitmaps: List<Bitmap>,
        outputFile: File,
        options: PdfExportOptions = PdfExportOptions()
    ): PdfGenerationResult {
        require(bitmaps.isNotEmpty()) { "Bitmaps list cannot be empty" }

        val pdfDocument = PdfDocument()

        try {
            bitmaps.forEachIndexed { index, bitmap ->
                val margin = options.margin.marginPoints

                val isBitmapLandscape = bitmap.width > bitmap.height
                val isLandscape = when (options.orientation) {
                    PdfOrientation.AUTO -> isBitmapLandscape
                    PdfOrientation.PORTRAIT -> false
                    PdfOrientation.LANDSCAPE -> true
                }

                val (pageWidth, pageHeight) = if (options.pageSize == PdfPageSize.FIT_IMAGE) {
                    Pair(bitmap.width.toFloat(), bitmap.height.toFloat())
                } else {
                    val baseW = if (isLandscape) options.pageSize.heightPoints else options.pageSize.widthPoints
                    val baseH = if (isLandscape) options.pageSize.widthPoints else options.pageSize.heightPoints
                    Pair(baseW, baseH)
                }

                val pageInfo = PdfDocument.PageInfo.Builder(
                    pageWidth.toInt(),
                    pageHeight.toInt(),
                    index + 1
                ).create()

                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas

                val availableWidth = max(1f, pageWidth - (margin * 2))
                val availableHeight = max(1f, pageHeight - (margin * 2))

                val srcRect = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
                val dstRect = RectF(
                    margin,
                    margin,
                    margin + availableWidth,
                    margin + availableHeight
                )

                val matrix = Matrix()
                matrix.setRectToRect(srcRect, dstRect, Matrix.ScaleToFit.CENTER)

                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(bitmap, matrix, paint)

                pdfDocument.finishPage(page)
            }

            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { out ->
                pdfDocument.writeTo(out)
            }

        } finally {
            pdfDocument.close()
        }

        val thumbnailPath = generateThumbnail(context, outputFile)

        return PdfGenerationResult(
            file = outputFile,
            fileSize = outputFile.length(),
            pageCount = bitmaps.size,
            thumbnailPath = thumbnailPath
        )
    }

    private fun generateThumbnail(context: Context, pdfFile: File): String? {
        return try {
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            if (renderer.pageCount > 0) {
                val page = renderer.openPage(0)
                val bitmap = Bitmap.createBitmap(
                    page.width / 2,
                    page.height / 2,
                    Bitmap.Config.ARGB_8888
                )
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                renderer.close()
                pfd.close()

                val thumbFile = File(context.cacheDir, "thumb_${pdfFile.nameWithoutExtension}.jpg")
                FileOutputStream(thumbFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                }
                thumbFile.absolutePath
            } else {
                renderer.close()
                pfd.close()
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
