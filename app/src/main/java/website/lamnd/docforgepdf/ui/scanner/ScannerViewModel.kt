package website.lamnd.docforgepdf.ui.scanner

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.core.data.local.db.DocForgeDatabase
import website.lamnd.docforgepdf.core.data.local.db.entity.RecentFileEntity
import website.lamnd.docforgepdf.core.image.ImageFilterHelper
import website.lamnd.docforgepdf.core.image.ImageFilterType
import website.lamnd.docforgepdf.core.image.PerspectiveTransformHelper
import website.lamnd.docforgepdf.core.image.QuadPoints
import website.lamnd.docforgepdf.core.pdf.ImageToPdfEngine
import website.lamnd.docforgepdf.core.pdf.PdfExportOptions
import website.lamnd.docforgepdf.utils.helper.FileHelper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val originalBitmap: Bitmap,
    val quadPoints: QuadPoints = QuadPoints.default(),
    val filterType: ImageFilterType = ImageFilterType.BW_HIGH_CONTRAST,
    val rotationDegrees: Float = 0f
) {
    fun getProcessedBitmap(): Bitmap {
        val rotated = PerspectiveTransformHelper.rotateBitmap(originalBitmap, rotationDegrees)
        val cropped = PerspectiveTransformHelper.cropPerspective(rotated, quadPoints)
        return ImageFilterHelper.applyFilter(cropped, filterType)
    }
}

sealed interface ScannerUiState {
    object CameraView : ScannerUiState
    data class EditPages(
        val pages: List<ScannedPage>,
        val selectedPageIndex: Int = 0,
        val isExporting: Boolean = false,
        val exportMessage: String? = null
    ) : ScannerUiState

    data class Error(val message: String) : ScannerUiState
}

sealed interface ScannerExportState {
    object Idle : ScannerExportState
    object Exporting : ScannerExportState

    data class ExportSuccess(
        val pdfFile: File,
        val fileName: String,
        val pageCount: Int,
        val fileSize: Long,
        val thumbnailPath: String?
    ) : ScannerExportState

    data class Error(val message: String) : ScannerExportState
}

class ScannerViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<ScannerUiState>(ScannerUiState.CameraView)
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()
    private val _exportState = MutableStateFlow<ScannerExportState>(ScannerExportState.Idle)
    val exportState: StateFlow<ScannerExportState> = _exportState.asStateFlow()

    private val capturedPages = mutableListOf<ScannedPage>()

    fun addPage(bitmap: Bitmap) {
        val newPage = ScannedPage(originalBitmap = bitmap)
        capturedPages.add(newPage)
        val newIndex = capturedPages.size - 1
        _uiState.value = ScannerUiState.EditPages(
            pages = capturedPages.toList(),
            selectedPageIndex = newIndex
        )
    }

    fun addPages(bitmaps: List<Bitmap>) {
        bitmaps.forEach { bitmap ->
            capturedPages.add(ScannedPage(originalBitmap = bitmap))
        }
        if (capturedPages.isNotEmpty()) {
            _uiState.value = ScannerUiState.EditPages(
                pages = capturedPages.toList(),
                selectedPageIndex = capturedPages.size - 1
            )
        }
    }

    fun updateQuadPoints(pageIndex: Int, newQuad: QuadPoints) {
        if (pageIndex in capturedPages.indices) {
            capturedPages[pageIndex] = capturedPages[pageIndex].copy(quadPoints = newQuad)
            val currentState = _uiState.value
            if (currentState is ScannerUiState.EditPages) {
                _uiState.value = currentState.copy(pages = capturedPages.toList())
            }
        }
    }

    fun updateFilter(pageIndex: Int, filterType: ImageFilterType) {
        if (pageIndex in capturedPages.indices) {
            capturedPages[pageIndex] = capturedPages[pageIndex].copy(filterType = filterType)
            val currentState = _uiState.value
            if (currentState is ScannerUiState.EditPages) {
                _uiState.value = currentState.copy(pages = capturedPages.toList())
            }
        }
    }

    fun rotatePage(pageIndex: Int) {
        if (pageIndex in capturedPages.indices) {
            val currentRot = capturedPages[pageIndex].rotationDegrees
            capturedPages[pageIndex] = capturedPages[pageIndex].copy(
                rotationDegrees = (currentRot + 90f) % 360f
            )
            val currentState = _uiState.value
            if (currentState is ScannerUiState.EditPages) {
                _uiState.value = currentState.copy(pages = capturedPages.toList())
            }
        }
    }

    fun deletePage(pageIndex: Int) {
        if (pageIndex in capturedPages.indices) {
            capturedPages.removeAt(pageIndex)
            if (capturedPages.isEmpty()) {
                _uiState.value = ScannerUiState.CameraView
            } else {
                val newSelected = pageIndex.coerceAtMost(capturedPages.size - 1)
                _uiState.value = ScannerUiState.EditPages(
                    pages = capturedPages.toList(),
                    selectedPageIndex = newSelected
                )
            }
        }
    }

    fun selectPage(index: Int) {
        val currentState = _uiState.value
        if (currentState is ScannerUiState.EditPages && index in capturedPages.indices) {
            _uiState.value = currentState.copy(selectedPageIndex = index)
        }
    }

    fun switchToCamera() {
        _uiState.value = ScannerUiState.CameraView
    }

    fun switchToEdit() {
        if (capturedPages.isNotEmpty()) {
            _uiState.value = ScannerUiState.EditPages(
                pages = capturedPages.toList(),
                selectedPageIndex = 0
            )
        }
    }

    fun resetToCamera() {
        capturedPages.clear()
        _uiState.value = ScannerUiState.CameraView
    }

    fun exportToPdf(
        context: Context,
        fileNameInput: String,
        exportOptions: PdfExportOptions = PdfExportOptions()
    ) {
        val currentState = _uiState.value
        if (currentState !is ScannerUiState.EditPages || capturedPages.isEmpty()) return

        _uiState.value = currentState.copy(
            isExporting = true,
            exportMessage = "Processing scanned pages..."
        )

        viewModelScope.launch {
            try {
                val processedBitmaps = withContext(Dispatchers.Default) {
                    capturedPages.map { page ->
                        page.getProcessedBitmap()
                    }
                }

                val timestamp =
                    SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val finalFileName = if (fileNameInput.isBlank()) {
                    "Scanned_Doc_$timestamp.pdf"
                } else if (!fileNameInput.endsWith(".pdf", ignoreCase = true)) {
                    "$fileNameInput.pdf"
                } else {
                    fileNameInput
                }

                val appFolder = FileHelper.getDocForgeOutputDir()

                val outputFile = File(appFolder, finalFileName)

                _uiState.value = currentState.copy(
                    isExporting = true,
                    exportMessage = "Generating PDF file..."
                )

                val result = withContext(Dispatchers.IO) {
                    ImageToPdfEngine.generatePdf(
                        context = context,
                        bitmaps = processedBitmaps,
                        outputFile = outputFile,
                        options = exportOptions
                    )
                }

                withContext(Dispatchers.IO) {
                    val dao = DocForgeDatabase.getInstance(context).recentFileDao()
                    dao.insertRecentFile(
                        RecentFileEntity(
                            fileUri = result.file.absolutePath,
                            fileName = finalFileName,
                            fileSize = result.fileSize,
                            pageCount = result.pageCount,
                            lastOpenedTimestamp = System.currentTimeMillis(),
                            thumbnailPath = result.thumbnailPath
                        )
                    )
                }

                _exportState.value = ScannerExportState.ExportSuccess(
                    pdfFile = result.file,
                    fileName = finalFileName,
                    pageCount = result.pageCount,
                    fileSize = result.fileSize,
                    thumbnailPath = result.thumbnailPath
                )

            } catch (e: Exception) {
                e.printStackTrace()
                _exportState.value =
                    ScannerExportState.Error("Failed to export PDF: ${e.localizedMessage}")
            }
        }
    }

    fun clear() {
        _uiState.value = ScannerUiState.CameraView
        _exportState.value = ScannerExportState.Idle
        capturedPages.clear()
    }

    fun clearExport() {
        _exportState.value = ScannerExportState.Idle
    }
}
