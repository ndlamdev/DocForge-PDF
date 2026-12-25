package website.lamnd.docforgepdf.core.pdf

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import website.lamnd.docforgepdf.utils.helper.FileHelper
import java.io.File
import java.util.UUID

data class PageItem(
    val id: String = UUID.randomUUID().toString(),
    val originalPageIndex: Int,
    val rotationDegrees: Float = 0f
)

object PdfOrganizerEngine {

    fun saveOrganizedPdf(
        sourceFile: File,
        pages: List<PageItem>,
        originalFileName: String
    ): File? {
        return try {
            val appDir = FileHelper.getDocForgeOutputDir()
            val baseName = originalFileName.substringBeforeLast(".").ifBlank { "organized" }
            val outputFile = File(appDir, "DocForgePdf_$baseName.pdf")

            PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly()).use { srcDoc ->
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
