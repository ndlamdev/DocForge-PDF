package website.lamnd.docforgepdf.ui.scanner

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.core.data.local.db.DocForgeDatabase
import website.lamnd.docforgepdf.core.data.local.db.entity.RecentFileEntity
import website.lamnd.docforgepdf.core.detector.DetectionResult
import website.lamnd.docforgepdf.core.detector.DetectorFactory
import website.lamnd.docforgepdf.core.detector.RectangleDetector
import website.lamnd.docforgepdf.core.image.EnhancementOptions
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
import kotlin.math.max
import kotlin.math.roundToInt

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val originalBitmap: Bitmap,
    val quadPoints: QuadPoints = QuadPoints.default(),
    val filterType: ImageFilterType = ImageFilterType.AUTO_SCAN,
    val enhancementOptions: EnhancementOptions = EnhancementOptions.DEFAULT,
    val rotationDegrees: Float = 0f
) {
    /**
     * Chỉ gọi từ tầng ViewModel trên background thread (Dispatchers.Default).
     * KHÔNG gọi trực tiếp trong Compose.
     */
    fun getProcessedBitmap(): Bitmap {
        val rotated = PerspectiveTransformHelper.rotateBitmap(originalBitmap, rotationDegrees)
        val cropped = PerspectiveTransformHelper.cropPerspective(rotated, quadPoints)
        val filtered = ImageFilterHelper.applyFilter(cropped, filterType, enhancementOptions)
        if (cropped !== rotated && cropped !== originalBitmap && cropped !== filtered) {
            cropped.recycle()
        }
        if (rotated !== originalBitmap && rotated !== filtered) {
            rotated.recycle()
        }
        return filtered
    }
}

sealed interface ScannerUiState {
    data class CameraView(
        val capturedPagesCount: Int = 0,
        val lastCapturedThumbnail: Bitmap? = null
    ) : ScannerUiState

    data class EditPages(
        val pages: List<ScannedPage>,
        val selectedPageIndex: Int = 0,
        val previewBitmap: Bitmap? = null,
        val thumbnails: Map<String, Bitmap> = emptyMap(),
        val isProcessingPreview: Boolean = false,
        val isDetectingQuad: Boolean = false,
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

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<ScannerUiState>(ScannerUiState.CameraView())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()
    private val _exportState = MutableStateFlow<ScannerExportState>(ScannerExportState.Idle)
    val exportState: StateFlow<ScannerExportState> = _exportState.asStateFlow()

    private val capturedPages = mutableListOf<ScannedPage>()
    private val thumbnailCache = LinkedHashMap<String, Bitmap>()

    private var previewJob: Job? = null
    private var detectJob: Job? = null
    private var detector: RectangleDetector? = null
    private val detectorLock = Any()

    private fun getOrCreateDetector(): RectangleDetector {
        detector?.let { return it }
        synchronized(detectorLock) {
            detector?.let { return it }
            return DetectorFactory.create(getApplication()).also { detector = it }
        }
    }

    private fun cameraViewState() = ScannerUiState.CameraView(
        capturedPagesCount = capturedPages.size,
        lastCapturedThumbnail = capturedPages.lastOrNull()?.let { thumbnailCache[it.id] ?: it.originalBitmap }
    )

    fun addPage(bitmap: Bitmap, quadPoints: QuadPoints? = null) {
        val newPage = ScannedPage(
            originalBitmap = bitmap,
            quadPoints = quadPoints ?: QuadPoints.default()
        )
        capturedPages.add(newPage)
        val newIndex = capturedPages.size - 1
        _uiState.value = ScannerUiState.EditPages(
            pages = capturedPages.toList(),
            selectedPageIndex = newIndex,
            thumbnails = thumbnailCache.toMap(),
            isProcessingPreview = true
        )
        refreshPreviewAndThumbnail(newIndex, alsoRefreshThumbnail = true)
    }

    fun addPages(bitmaps: List<Bitmap>) {
        addPagesWithQuads(bitmaps.map { it to null })
    }

    fun addPagesWithQuads(items: List<Pair<Bitmap, QuadPoints?>>) {
        if (items.isEmpty()) return
        val newPages = items.map { (bitmap, quad) ->
            ScannedPage(
                originalBitmap = bitmap,
                quadPoints = quad ?: QuadPoints.default()
            )
        }
        capturedPages.addAll(newPages)
        val selectedIndex = capturedPages.size - 1
        _uiState.value = ScannerUiState.EditPages(
            pages = capturedPages.toList(),
            selectedPageIndex = selectedIndex,
            thumbnails = thumbnailCache.toMap(),
            isProcessingPreview = true
        )
        refreshPreviewAndThumbnail(selectedIndex, alsoRefreshThumbnail = true)
        generateMissingThumbnails(newPages.filter { it.id != capturedPages[selectedIndex].id })
    }

    fun updateQuadPoints(pageIndex: Int, newQuad: QuadPoints) {
        if (pageIndex !in capturedPages.indices) return
        capturedPages[pageIndex] = capturedPages[pageIndex].copy(quadPoints = newQuad)
        updateEditStateAndRefresh(pageIndex, alsoRefreshThumbnail = true)
    }

    fun updateFilter(pageIndex: Int, filterType: ImageFilterType) {
        if (pageIndex !in capturedPages.indices) return
        capturedPages[pageIndex] = capturedPages[pageIndex].copy(filterType = filterType)
        updateEditStateAndRefresh(pageIndex, alsoRefreshThumbnail = true)
    }

    fun updateEnhancementOptions(pageIndex: Int, options: EnhancementOptions) {
        if (pageIndex !in capturedPages.indices) return
        val clamped = options.clamped()
        capturedPages[pageIndex] = capturedPages[pageIndex].copy(enhancementOptions = clamped)
        val currentState = _uiState.value
        if (currentState is ScannerUiState.EditPages) {
            _uiState.value = currentState.copy(
                pages = capturedPages.toList(),
                isProcessingPreview = currentState.selectedPageIndex == pageIndex || currentState.isProcessingPreview
            )
            if (currentState.selectedPageIndex == pageIndex) {
                refreshPreviewAndThumbnail(pageIndex, alsoRefreshThumbnail = true, debounceMs = ADJUST_DEBOUNCE_MS)
            }
        }
    }

    fun applyFilterToAllPages(filterType: ImageFilterType, options: EnhancementOptions) {
        if (capturedPages.isEmpty()) return
        val clamped = options.clamped()
        for (i in capturedPages.indices) {
            capturedPages[i] = capturedPages[i].copy(
                filterType = filterType,
                enhancementOptions = clamped
            )
        }
        thumbnailCache.clear()
        val currentState = _uiState.value
        if (currentState is ScannerUiState.EditPages) {
            val selected = currentState.selectedPageIndex.coerceIn(capturedPages.indices)
            _uiState.value = currentState.copy(
                pages = capturedPages.toList(),
                thumbnails = emptyMap(),
                isProcessingPreview = true
            )
            refreshPreviewAndThumbnail(selected, alsoRefreshThumbnail = true)
            generateMissingThumbnails(capturedPages.filterIndexed { idx, _ -> idx != selected })
        }
    }

    fun rotatePage(pageIndex: Int) {
        if (pageIndex !in capturedPages.indices) return
        val currentRot = capturedPages[pageIndex].rotationDegrees
        capturedPages[pageIndex] = capturedPages[pageIndex].copy(
            rotationDegrees = (currentRot + 90f) % 360f
        )
        updateEditStateAndRefresh(pageIndex, alsoRefreshThumbnail = true)
    }

    fun reDetectCurrentPage() {
        val currentState = _uiState.value as? ScannerUiState.EditPages ?: return
        val pageIndex = currentState.selectedPageIndex
        if (pageIndex !in capturedPages.indices) return
        val targetPage = capturedPages[pageIndex]

        detectJob?.cancel()
        _uiState.update { state ->
            if (state is ScannerUiState.EditPages) state.copy(isDetectingQuad = true) else state
        }

        detectJob = viewModelScope.launch {
            val foundQuad = withContext(Dispatchers.Default) {
                var scaled: Bitmap? = null
                var oriented: Bitmap? = null
                try {
                    val src = createScaledCopy(targetPage.originalBitmap, DETECT_MAX_DIM).also {
                        if (it !== targetPage.originalBitmap) scaled = it
                    }
                    val rot = PerspectiveTransformHelper.rotateBitmap(src, targetPage.rotationDegrees).also {
                        if (it !== src && it !== targetPage.originalBitmap) oriented = it
                    }
                    val result = getOrCreateDetector().detect(rot)
                    (result as? DetectionResult.Found)?.quad
                } catch (_: Throwable) {
                    null
                } finally {
                    oriented?.recycle()
                    scaled?.recycle()
                }
            }

            if (foundQuad != null) {
                val idx = capturedPages.indexOfFirst { it.id == targetPage.id }
                if (idx in capturedPages.indices) {
                    capturedPages[idx] = capturedPages[idx].copy(quadPoints = foundQuad)
                    _uiState.update { state ->
                        if (state is ScannerUiState.EditPages) {
                            state.copy(
                                pages = capturedPages.toList(),
                                isDetectingQuad = false,
                                isProcessingPreview = true
                            )
                        } else {
                            state
                        }
                    }
                    refreshPreviewAndThumbnail(idx, alsoRefreshThumbnail = true)
                    return@launch
                }
            }

            _uiState.update { state ->
                if (state is ScannerUiState.EditPages) state.copy(isDetectingQuad = false) else state
            }
        }
    }

    fun deletePage(pageIndex: Int) {
        if (pageIndex !in capturedPages.indices) return
        previewJob?.cancel()
        detectJob?.cancel()
        val removed = capturedPages.removeAt(pageIndex)
        thumbnailCache.remove(removed.id)

        if (capturedPages.isEmpty()) {
            _uiState.value = cameraViewState()
        } else {
            val newSelected = pageIndex.coerceAtMost(capturedPages.size - 1)
            _uiState.value = ScannerUiState.EditPages(
                pages = capturedPages.toList(),
                selectedPageIndex = newSelected,
                thumbnails = thumbnailCache.toMap(),
                isProcessingPreview = true
            )
            refreshPreviewAndThumbnail(newSelected, alsoRefreshThumbnail = false)
        }
    }

    fun selectPage(index: Int) {
        val currentState = _uiState.value
        if (currentState is ScannerUiState.EditPages && index in capturedPages.indices) {
            _uiState.value = currentState.copy(
                selectedPageIndex = index,
                isProcessingPreview = true
            )
            refreshPreviewAndThumbnail(index, alsoRefreshThumbnail = !thumbnailCache.containsKey(capturedPages[index].id))
        }
    }

    fun switchToCamera() {
        previewJob?.cancel()
        detectJob?.cancel()
        _uiState.value = cameraViewState()
    }

    fun switchToEdit() {
        if (capturedPages.isEmpty()) return
        _uiState.value = ScannerUiState.EditPages(
            pages = capturedPages.toList(),
            selectedPageIndex = 0,
            thumbnails = thumbnailCache.toMap(),
            isProcessingPreview = true
        )
        refreshPreviewAndThumbnail(0, alsoRefreshThumbnail = !thumbnailCache.containsKey(capturedPages[0].id))
        generateMissingThumbnails(capturedPages.drop(1))
    }

    fun resetToCamera() {
        previewJob?.cancel()
        detectJob?.cancel()
        capturedPages.clear()
        thumbnailCache.clear()
        _uiState.value = cameraViewState()
    }

    private fun updateEditStateAndRefresh(pageIndex: Int, alsoRefreshThumbnail: Boolean) {
        val currentState = _uiState.value
        if (currentState is ScannerUiState.EditPages) {
            _uiState.value = currentState.copy(
                pages = capturedPages.toList(),
                isProcessingPreview = currentState.selectedPageIndex == pageIndex || currentState.isProcessingPreview
            )
            if (currentState.selectedPageIndex == pageIndex) {
                refreshPreviewAndThumbnail(pageIndex, alsoRefreshThumbnail)
            } else if (alsoRefreshThumbnail) {
                generateMissingThumbnails(listOf(capturedPages[pageIndex]))
            }
        }
    }

    private fun refreshPreviewAndThumbnail(
        pageIndex: Int,
        alsoRefreshThumbnail: Boolean,
        debounceMs: Long = 0L
    ) {
        if (pageIndex !in capturedPages.indices) return
        val snapshot = capturedPages[pageIndex]

        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val (preview, thumb) = withContext(Dispatchers.Default) {
                val p = processPageForMaxDim(snapshot, PREVIEW_MAX_DIM)
                val t = if (alsoRefreshThumbnail || !thumbnailCache.containsKey(snapshot.id)) {
                    processPageForMaxDim(snapshot, THUMBNAIL_MAX_DIM)
                } else {
                    null
                }
                p to t
            }

            if (thumb != null && capturedPages.any { it.id == snapshot.id }) {
                thumbnailCache[snapshot.id] = thumb
            }

            _uiState.update { state ->
                if (state is ScannerUiState.EditPages) {
                    val currentPageId = capturedPages.getOrNull(state.selectedPageIndex)?.id
                    state.copy(
                        previewBitmap = if (currentPageId == snapshot.id) preview else state.previewBitmap,
                        thumbnails = thumbnailCache.toMap(),
                        isProcessingPreview = if (currentPageId == snapshot.id) false else state.isProcessingPreview
                    )
                } else {
                    state
                }
            }
        }
    }

    private fun generateMissingThumbnails(pages: List<ScannedPage>) {
        if (pages.isEmpty()) return
        viewModelScope.launch {
            for (page in pages) {
                val thumb = withContext(Dispatchers.Default) {
                    processPageForMaxDim(page, THUMBNAIL_MAX_DIM)
                }
                if (capturedPages.any { it.id == page.id }) {
                    thumbnailCache[page.id] = thumb
                    _uiState.update { state ->
                        if (state is ScannerUiState.EditPages) {
                            state.copy(thumbnails = thumbnailCache.toMap())
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    private fun processPageForMaxDim(page: ScannedPage, maxDim: Int): Bitmap {
        val scaled = createScaledCopy(page.originalBitmap, maxDim)
        val rotated = PerspectiveTransformHelper.rotateBitmap(scaled, page.rotationDegrees)
        val cropped = PerspectiveTransformHelper.cropPerspective(rotated, page.quadPoints)
        val filtered = ImageFilterHelper.applyFilter(cropped, page.filterType, page.enhancementOptions)
        if (cropped !== rotated && cropped !== scaled && cropped !== page.originalBitmap && cropped !== filtered) {
            cropped.recycle()
        }
        if (rotated !== scaled && rotated !== page.originalBitmap && rotated !== filtered) {
            rotated.recycle()
        }
        if (scaled !== page.originalBitmap && scaled !== filtered) {
            scaled.recycle()
        }
        return filtered
    }

    private fun createScaledCopy(source: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(source.width, source.height)
        if (maxSide <= maxDim || maxSide <= 0) return source
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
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

        val pagesSnapshot = capturedPages.toList()
        viewModelScope.launch {
            try {
                val processedBitmaps = withContext(Dispatchers.Default) {
                    pagesSnapshot.map { page ->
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

                _uiState.update { state ->
                    if (state is ScannerUiState.EditPages) {
                        state.copy(isExporting = true, exportMessage = "Generating PDF file...")
                    } else {
                        state
                    }
                }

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
            } finally {
                _uiState.update { state ->
                    if (state is ScannerUiState.EditPages) {
                        state.copy(isExporting = false, exportMessage = null)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun clear() {
        previewJob?.cancel()
        detectJob?.cancel()
        capturedPages.clear()
        thumbnailCache.clear()
        _uiState.value = cameraViewState()
        _exportState.value = ScannerExportState.Idle
    }

    fun clearExport() {
        _exportState.value = ScannerExportState.Idle
    }

    override fun onCleared() {
        previewJob?.cancel()
        detectJob?.cancel()
        synchronized(detectorLock) {
            detector?.close()
            detector = null
        }
    }

    companion object {
        private const val PREVIEW_MAX_DIM = 1440
        private const val THUMBNAIL_MAX_DIM = 240
        private const val DETECT_MAX_DIM = 1024
        private const val ADJUST_DEBOUNCE_MS = 80L
    }
}
