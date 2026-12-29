package website.lamnd.docforgepdf.ui.editor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PdfDocumentSession
import website.lamnd.docforgepdf.core.pdf.PdfErrorCode
import website.lamnd.docforgepdf.core.pdf.PdfLoadException
import website.lamnd.docforgepdf.core.pdf.editor.AnnotationGeometry
import website.lamnd.docforgepdf.core.pdf.editor.EditorHistoryManager
import website.lamnd.docforgepdf.core.pdf.editor.EditorTool
import website.lamnd.docforgepdf.core.pdf.editor.EraserMode
import website.lamnd.docforgepdf.core.pdf.editor.ExportConfig
import website.lamnd.docforgepdf.core.pdf.editor.NormalizedPoint
import website.lamnd.docforgepdf.core.pdf.editor.NormalizedRect
import website.lamnd.docforgepdf.core.pdf.editor.PageMetadata
import website.lamnd.docforgepdf.core.pdf.editor.PdfAnnotation
import website.lamnd.docforgepdf.core.pdf.editor.PdfAnnotationExporter
import website.lamnd.docforgepdf.core.pdf.editor.SavedSignature
import website.lamnd.docforgepdf.core.pdf.editor.ShapeType
import website.lamnd.docforgepdf.core.pdf.editor.SignatureStore
import website.lamnd.docforgepdf.core.pdf.editor.StrokeStyle
import website.lamnd.docforgepdf.core.pdf.editor.TextAlignMode
import website.lamnd.docforgepdf.core.pdf.toVietnameseMessage
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.core.graphics.scale
import kotlin.time.Duration.Companion.milliseconds

data class EditorUiState(
    val sourceFile: File? = null,
    val originalFileName: String = "",
    val totalPages: Int = 0,
    val currentPageIndex: Int = 0,
    val sessionId: Long = 0L,
    val pageMetadata: Map<Int, PageMetadata> = emptyMap(),
    val currentPageBitmap: Bitmap? = null,
    val isLoadingDocument: Boolean = false,
    val isLoadingPage: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val errorMessage: String? = null,

    val activeTool: EditorTool = EditorTool.PEN,
    val activeShapeType: ShapeType = ShapeType.ARROW,
    val eraserMode: EraserMode = EraserMode.PARTIAL,
    val eraserRadiusRatio: Float = 0.032f,
    val strokeColorArgb: Int = 0xFFE11D48.toInt(),
    val fillColorArgb: Int? = null,
    val strokeWidthRatio: Float = 0.006f,
    val opacity: Float = 1f,
    val strokeStyle: StrokeStyle = StrokeStyle.SOLID,
    val highlighterStraightLine: Boolean = false,
    val textFontSizeRatio: Float = 0.032f,
    val textBgColorArgb: Int? = null,
    val textBold: Boolean = false,
    val textItalic: Boolean = false,
    val textAlign: TextAlignMode = TextAlignMode.LEFT,
    val redactionIsWhiteout: Boolean = false,

    val annotationsByPage: Map<Int, List<PdfAnnotation>> = emptyMap(),
    val selectedAnnotationId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val imageBitmapCache: Map<String, Bitmap> = emptyMap(),
    val savedSignatures: List<SavedSignature> = emptyList()
) {
    val currentAnnotations: List<PdfAnnotation>
        get() = annotationsByPage[currentPageIndex] ?: emptyList()

    val currentPageMetadata: PageMetadata?
        get() = pageMetadata[currentPageIndex]

    val currentPageAspectRatio: Float
        get() = currentPageMetadata?.aspectRatio
            ?: currentPageBitmap?.let {
                if (it.height > 0) it.width.toFloat() / it.height.toFloat() else 0.707f
            }
            ?: 0.707f

    val selectedAnnotation: PdfAnnotation?
        get() = selectedAnnotationId?.let { id -> currentAnnotations.find { it.id == id } }

    val hasAnyRedactions: Boolean
        get() = annotationsByPage.values.any { list -> list.any { it is PdfAnnotation.Redaction } }
}

sealed interface EditorExportState {
    data object Idle : EditorExportState
    data class Exporting(val currentPage: Int, val totalPages: Int) : EditorExportState
    data class Success(
        val pdfFile: File,
        val fileName: String,
        val pageCount: Int,
        val fileSize: Long
    ) : EditorExportState
    data class Error(val message: String) : EditorExportState
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _exportState = MutableStateFlow<EditorExportState>(EditorExportState.Idle)
    val exportState: StateFlow<EditorExportState> = _exportState.asStateFlow()

    private val history = EditorHistoryManager(maxHistoryPerPage = 60)
    private var pdfSession: PdfDocumentSession? = null
    private val tempFiles = mutableListOf<File>()
    private var loadJob: Job? = null
    private var zoomRenderJob: Job? = null
    private var pendingTransformSnapshot: List<PdfAnnotation>? = null
    private var pendingEraserSnapshot: List<PdfAnnotation>? = null

    init {
        viewModelScope.launch {
            val sigs = SignatureStore.loadAll(getApplication())
            _uiState.update { it.copy(savedSignatures = sigs) }
        }
    }

    fun loadPdf(uri: Uri) {
        loadJob?.cancel()
        zoomRenderJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDocument = true, errorMessage = null) }

            try {
                val app = getApplication<Application>()
                val resolved = SafUriManager(app)
                    .resolveReadableFile(uri, "editor_", ".pdf")
                    .getOrElse { err ->
                        _uiState.update {
                            it.copy(
                                isLoadingDocument = false,
                                errorMessage = err.message ?: "Không thể mở tệp PDF đã chọn."
                            )
                        }
                        return@launch
                    }

                val newSession = PdfDocumentSession.openFromFile(
                    file = resolved.file,
                    deleteFileOnClose = resolved.isOwnedTempFile
                ).getOrElse { err ->
                    val message = when (err) {
                        is PdfLoadException if err.code == PdfErrorCode.PASSWORD_PROTECTED ->
                            "Tệp PDF được bảo vệ bằng mật khẩu, không thể chỉnh sửa."

                        is PdfLoadException -> err.code.toVietnameseMessage()
                        else -> err.message ?: "Không thể đọc tệp PDF."
                    }
                    _uiState.update {
                        it.copy(
                            isLoadingDocument = false,
                            errorMessage = message
                        )
                    }
                    return@launch
                }

                val oldSession = pdfSession
                pdfSession = newSession
                oldSession?.close()
                history.clearAll()

                val page0Meta = newSession.getPageDimension(0)?.let { dim ->
                    PageMetadata(
                        pageIndex = 0,
                        visualWidthPt = dim.widthPt.toFloat(),
                        visualHeightPt = dim.heightPt.toFloat(),
                        rotation = 0
                    )
                }
                val firstBitmap = newSession.renderPage(0, targetWidthPx = 1800)

                _uiState.update {
                    it.copy(
                        sourceFile = resolved.file,
                        originalFileName = resolved.displayName,
                        totalPages = newSession.pageCount,
                        currentPageIndex = 0,
                        sessionId = newSession.sessionId,
                        pageMetadata = if (page0Meta != null) mapOf(0 to page0Meta) else emptyMap(),
                        currentPageBitmap = firstBitmap,
                        isLoadingDocument = false,
                        isLoadingPage = false,
                        hasUnsavedChanges = false,
                        annotationsByPage = emptyMap(),
                        selectedAnnotationId = null,
                        canUndo = false,
                        canRedo = false,
                        errorMessage = null
                    )
                }

                newSession.prefetchPages(viewModelScope, centerPage = 0, radius = 1, targetWidthPx = 1800)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingDocument = false,
                        errorMessage = e.message ?: "Đã xảy ra lỗi khi nạp tệp PDF."
                    )
                }
            }
        }
    }

    fun getCachedThumbnail(pageIndex: Int, targetWidthPx: Int): Bitmap? =
        pdfSession?.getCachedPage(pageIndex, targetWidthPx)

    suspend fun loadThumbnail(pageIndex: Int, targetWidthPx: Int): Bitmap? =
        pdfSession?.renderThumbnail(pageIndex, targetWidthPx)

    fun goToPage(index: Int) {
        val state = _uiState.value
        val session = pdfSession ?: return
        if (index !in 0 until state.totalPages || index == state.currentPageIndex) return

        viewModelScope.launch {
            zoomRenderJob?.cancel()
            _uiState.update {
                it.copy(
                    currentPageIndex = index,
                    selectedAnnotationId = null,
                    isLoadingPage = true,
                    canUndo = history.canUndo(index),
                    canRedo = history.canRedo(index)
                )
            }
            val meta = _uiState.value.pageMetadata[index] ?: session.getPageDimension(index)?.let { dim ->
                PageMetadata(
                    pageIndex = index,
                    visualWidthPt = dim.widthPt.toFloat(),
                    visualHeightPt = dim.heightPt.toFloat(),
                    rotation = 0
                )
            }
            val bmp = session.renderPage(index, targetWidthPx = 1800)
            _uiState.update { s ->
                val updatedMeta = if (meta != null) s.pageMetadata + (index to meta) else s.pageMetadata
                if (s.currentPageIndex == index) {
                    s.copy(
                        currentPageBitmap = bmp,
                        pageMetadata = updatedMeta,
                        isLoadingPage = false
                    )
                } else {
                    s.copy(pageMetadata = updatedMeta)
                }
            }
            session.prefetchPages(viewModelScope, centerPage = index, radius = 1, targetWidthPx = 1800)
        }
    }

    fun nextPage() = goToPage(_uiState.value.currentPageIndex + 1)

    fun previousPage() = goToPage(_uiState.value.currentPageIndex - 1)

    fun requestZoomRender(zoom: Float) {
        val session = pdfSession ?: return
        val pageIndex = _uiState.value.currentPageIndex
        if (zoom <= 2.1f) return
        val targetWidth = min(2800, (1800f * (zoom / 1.8f)).roundToInt())
        zoomRenderJob?.cancel()
        zoomRenderJob = viewModelScope.launch {
            delay(220.milliseconds)
            val bmp = session.renderPage(pageIndex, targetWidthPx = targetWidth) ?: return@launch
            _uiState.update { s ->
                if (s.currentPageIndex == pageIndex) s.copy(currentPageBitmap = bmp) else s
            }
        }
    }

    fun selectTool(tool: EditorTool) {
        _uiState.update {
            it.copy(
                activeTool = tool,
                selectedAnnotationId = if (tool == EditorTool.SELECT) it.selectedAnnotationId else null
            )
        }
    }

    fun selectShapeType(type: ShapeType) {
        _uiState.update { it.copy(activeShapeType = type, activeTool = EditorTool.SHAPE) }
    }

    fun setEraserMode(mode: EraserMode) {
        _uiState.update { it.copy(eraserMode = mode) }
    }

    fun setEraserRadiusRatio(ratio: Float) {
        _uiState.update { it.copy(eraserRadiusRatio = ratio.coerceIn(0.014f, 0.08f)) }
    }

    fun toggleHighlighterStraightLine() {
        _uiState.update { it.copy(highlighterStraightLine = !it.highlighterStraightLine) }
    }

    fun toggleRedactionWhiteout() {
        _uiState.update { it.copy(redactionIsWhiteout = !it.redactionIsWhiteout) }
    }

    fun setStrokeColor(colorArgb: Int) {
        _uiState.update { it.copy(strokeColorArgb = colorArgb) }
        restyleSelected { ann ->
            when (ann) {
                is PdfAnnotation.Freehand -> ann.copy(colorArgb = colorArgb)
                is PdfAnnotation.Shape -> ann.copy(strokeColorArgb = colorArgb)
                is PdfAnnotation.Text -> ann.copy(colorArgb = colorArgb)
                is PdfAnnotation.Signature -> ann.copy(colorArgb = colorArgb)
                is PdfAnnotation.Stamp -> ann.copy(colorArgb = colorArgb)
                else -> ann
            }
        }
    }

    fun setFillColor(colorArgb: Int?) {
        _uiState.update { it.copy(fillColorArgb = colorArgb) }
        restyleSelected { ann ->
            when (ann) {
                is PdfAnnotation.Shape -> ann.copy(fillColorArgb = colorArgb)
                else -> ann
            }
        }
    }

    fun setStrokeWidthRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0.002f, 0.04f)
        _uiState.update { it.copy(strokeWidthRatio = clamped) }
        restyleSelected { ann ->
            when (ann) {
                is PdfAnnotation.Freehand -> ann.copy(strokeWidthRatio = clamped)
                is PdfAnnotation.Shape -> ann.copy(strokeWidthRatio = clamped)
                is PdfAnnotation.Signature -> ann.copy(strokeWidthRatio = clamped)
                else -> ann
            }
        }
    }

    fun setOpacity(alpha: Float) {
        val clamped = alpha.coerceIn(0.15f, 1f)
        _uiState.update { it.copy(opacity = clamped) }
        restyleSelected { ann ->
            when (ann) {
                is PdfAnnotation.Freehand -> ann.copy(opacity = clamped)
                is PdfAnnotation.Shape -> ann.copy(opacity = clamped)
                is PdfAnnotation.Text -> ann.copy(opacity = clamped)
                is PdfAnnotation.Signature -> ann.copy(opacity = clamped)
                is PdfAnnotation.Stamp -> ann.copy(opacity = clamped)
                is PdfAnnotation.ImageOverlay -> ann.copy(opacity = clamped)
                is PdfAnnotation.Redaction -> ann
            }
        }
    }

    fun setStrokeStyle(style: StrokeStyle) {
        _uiState.update { it.copy(strokeStyle = style) }
        restyleSelected { ann ->
            when (ann) {
                is PdfAnnotation.Freehand -> ann.copy(strokeStyle = style)
                is PdfAnnotation.Shape -> ann.copy(strokeStyle = style)
                else -> ann
            }
        }
    }

    fun setTextOptions(
        fontSizeRatio: Float? = null,
        bgColorArgb: Int? = null,
        updateBgColor: Boolean = false,
        isBold: Boolean? = null,
        isItalic: Boolean? = null,
        align: TextAlignMode? = null
    ) {
        _uiState.update { s ->
            s.copy(
                textFontSizeRatio = fontSizeRatio ?: s.textFontSizeRatio,
                textBgColorArgb = if (updateBgColor) bgColorArgb else s.textBgColorArgb,
                textBold = isBold ?: s.textBold,
                textItalic = isItalic ?: s.textItalic,
                textAlign = align ?: s.textAlign
            )
        }
        restyleSelected { ann ->
            if (ann is PdfAnnotation.Text) {
                ann.copy(
                    fontSizeRatio = fontSizeRatio ?: ann.fontSizeRatio,
                    backgroundColorArgb = if (updateBgColor) bgColorArgb else ann.backgroundColorArgb,
                    isBold = isBold ?: ann.isBold,
                    isItalic = isItalic ?: ann.isItalic,
                    align = align ?: ann.align
                )
            } else {
                ann
            }
        }
    }

    private fun restyleSelected(transform: (PdfAnnotation) -> PdfAnnotation) {
        val state = _uiState.value
        val selectedId = state.selectedAnnotationId ?: return
        val current = state.currentAnnotations
        val updated = current.map { if (it.id == selectedId) transform(it) else it }
        if (updated == current) return
        commitPageAnnotations(state.currentPageIndex, current, updated, selectedId)
    }

    private fun commitPageAnnotations(
        pageIndex: Int,
        before: List<PdfAnnotation>,
        after: List<PdfAnnotation>,
        selectedId: String? = _uiState.value.selectedAnnotationId
    ) {
        history.pushSnapshot(pageIndex, before)
        _uiState.update { s ->
            s.copy(
                annotationsByPage = s.annotationsByPage + (pageIndex to after),
                selectedAnnotationId = selectedId,
                hasUnsavedChanges = true,
                canUndo = history.canUndo(pageIndex),
                canRedo = history.canRedo(pageIndex)
            )
        }
    }

    fun addAnnotation(annotation: PdfAnnotation, selectAfterAdd: Boolean = false) {
        val state = _uiState.value
        val current = state.currentAnnotations
        val nextSelected = if (selectAfterAdd) annotation.id else null
        val nextTool = if (selectAfterAdd) EditorTool.SELECT else state.activeTool
        history.pushSnapshot(state.currentPageIndex, current)
        _uiState.update { s ->
            s.copy(
                annotationsByPage = s.annotationsByPage + (s.currentPageIndex to (current + annotation)),
                selectedAnnotationId = nextSelected,
                activeTool = nextTool,
                hasUnsavedChanges = true,
                canUndo = history.canUndo(s.currentPageIndex),
                canRedo = history.canRedo(s.currentPageIndex)
            )
        }
    }

    fun updateTextAnnotation(updated: PdfAnnotation.Text) {
        val state = _uiState.value
        val current = state.currentAnnotations
        val exists = current.any { it.id == updated.id }
        val after = if (exists) {
            current.map { if (it.id == updated.id) updated else it }
        } else {
            current + updated
        }
        val nextSelected = if (exists && state.selectedAnnotationId == updated.id) updated.id else null
        commitPageAnnotations(state.currentPageIndex, current, after, selectedId = nextSelected)
    }

    fun selectAnnotationAt(point: NormalizedPoint, pageAspectRatio: Float): PdfAnnotation? {
        val state = _uiState.value
        val hit = state.currentAnnotations.asReversed().firstOrNull {
            AnnotationGeometry.hitTest(it, point, pageAspectRatio, toleranceRatio = 0.028f)
        }
        _uiState.update { it.copy(selectedAnnotationId = hit?.id) }
        return hit
    }

    fun beginSelectionTransform() {
        pendingTransformSnapshot = _uiState.value.currentAnnotations.toList()
    }

    fun updateSelectedAnnotationLive(updated: PdfAnnotation) {
        val state = _uiState.value
        val after = state.currentAnnotations.map { if (it.id == updated.id) updated else it }
        _uiState.update { s ->
            s.copy(
                annotationsByPage = s.annotationsByPage + (s.currentPageIndex to after),
                hasUnsavedChanges = true
            )
        }
    }

    fun commitSelectionTransform() {
        val before = pendingTransformSnapshot ?: return
        pendingTransformSnapshot = null
        val state = _uiState.value
        if (before != state.currentAnnotations) {
            history.pushSnapshot(state.currentPageIndex, before)
            _uiState.update { s ->
                s.copy(
                    canUndo = history.canUndo(s.currentPageIndex),
                    canRedo = history.canRedo(s.currentPageIndex)
                )
            }
        }
    }

    fun deleteSelectedAnnotation() {
        val state = _uiState.value
        val id = state.selectedAnnotationId ?: return
        val before = state.currentAnnotations
        val after = before.filterNot { it.id == id }
        if (after.size == before.size) return
        commitPageAnnotations(state.currentPageIndex, before, after, selectedId = null)
    }

    fun duplicateSelectedAnnotation() {
        val state = _uiState.value
        val sel = state.selectedAnnotation ?: return
        val copy = AnnotationGeometry.duplicateAnnotation(sel)
        commitPageAnnotations(state.currentPageIndex, state.currentAnnotations, state.currentAnnotations + copy, copy.id)
    }

    fun bringSelectedToFront() {
        val state = _uiState.value
        val sel = state.selectedAnnotation ?: return
        val before = state.currentAnnotations
        val after = before.filterNot { it.id == sel.id } + sel
        if (after == before) return
        commitPageAnnotations(state.currentPageIndex, before, after, sel.id)
    }

    fun sendSelectedToBack() {
        val state = _uiState.value
        val sel = state.selectedAnnotation ?: return
        val before = state.currentAnnotations
        val after = listOf(sel) + before.filterNot { it.id == sel.id }
        if (after == before) return
        commitPageAnnotations(state.currentPageIndex, before, after, sel.id)
    }

    fun clearCurrentPageAnnotations() {
        val state = _uiState.value
        val before = state.currentAnnotations
        if (before.isEmpty()) return
        commitPageAnnotations(state.currentPageIndex, before, emptyList(), selectedId = null)
    }

    fun beginEraserStroke() {
        pendingEraserSnapshot = _uiState.value.currentAnnotations.toList()
    }

    fun eraseSegmentLive(from: NormalizedPoint, to: NormalizedPoint, pageAspectRatio: Float) {
        val state = _uiState.value
        val before = state.currentAnnotations
        if (before.isEmpty()) return
        val after = AnnotationGeometry.eraseAnnotationsSegment(
            annotations = before,
            from = from,
            to = to,
            eraserRadiusRatio = state.eraserRadiusRatio,
            pageAspectRatio = pageAspectRatio,
            mode = state.eraserMode
        )
        if (after !== before && after != before) {
            _uiState.update { s ->
                s.copy(
                    annotationsByPage = s.annotationsByPage + (s.currentPageIndex to after),
                    selectedAnnotationId = null,
                    hasUnsavedChanges = true
                )
            }
        }
    }

    fun commitEraserStroke() {
        val before = pendingEraserSnapshot ?: return
        pendingEraserSnapshot = null
        val state = _uiState.value
        if (before != state.currentAnnotations) {
            history.pushSnapshot(state.currentPageIndex, before)
            _uiState.update { s ->
                s.copy(
                    canUndo = history.canUndo(s.currentPageIndex),
                    canRedo = history.canRedo(s.currentPageIndex)
                )
            }
        }
    }

    fun cancelEraserStroke() {
        val before = pendingEraserSnapshot ?: return
        pendingEraserSnapshot = null
        val state = _uiState.value
        if (before != state.currentAnnotations) {
            _uiState.update { s ->
                s.copy(
                    annotationsByPage = s.annotationsByPage + (s.currentPageIndex to before)
                )
            }
        }
    }

    fun applyEraserStroke(points: List<NormalizedPoint>, pageAspectRatio: Float) {
        if (points.isEmpty()) return
        val state = _uiState.value
        val before = state.currentAnnotations
        if (before.isEmpty()) return

        val radius = state.eraserRadiusRatio
        var working = before

        if (points.size == 1) {
            working = AnnotationGeometry.eraseAnnotationsSegment(
                working, points[0], points[0], radius, pageAspectRatio, state.eraserMode
            )
        } else {
            for (i in 0 until points.size - 1) {
                working = AnnotationGeometry.eraseAnnotationsSegment(
                    working, points[i], points[i + 1], radius, pageAspectRatio, state.eraserMode
                )
            }
        }

        if (working != before) {
            commitPageAnnotations(state.currentPageIndex, before, working, selectedId = null)
        }
    }

    fun undo() {
        val state = _uiState.value
        val prev = history.undo(state.currentPageIndex, state.currentAnnotations) ?: return
        _uiState.update { s ->
            s.copy(
                annotationsByPage = s.annotationsByPage + (s.currentPageIndex to prev),
                selectedAnnotationId = s.selectedAnnotationId?.takeIf { id -> prev.any { it.id == id } },
                canUndo = history.canUndo(s.currentPageIndex),
                canRedo = history.canRedo(s.currentPageIndex)
            )
        }
    }

    fun redo() {
        val state = _uiState.value
        val next = history.redo(state.currentPageIndex, state.currentAnnotations) ?: return
        _uiState.update { s ->
            s.copy(
                annotationsByPage = s.annotationsByPage + (s.currentPageIndex to next),
                selectedAnnotationId = s.selectedAnnotationId?.takeIf { id -> next.any { it.id == id } },
                canUndo = history.canUndo(s.currentPageIndex),
                canRedo = history.canRedo(s.currentPageIndex)
            )
        }
    }

    fun saveAndInsertSignature(
        name: String,
        strokes: List<List<NormalizedPoint>>,
        aspectRatio: Float,
        colorArgb: Int
    ) {
        if (strokes.isEmpty()) return
        val sig = SavedSignature(
            name = name.ifBlank { "Chữ ký" },
            strokes = strokes,
            aspectRatio = aspectRatio.coerceIn(0.6f, 5f),
            defaultColorArgb = colorArgb
        )
        viewModelScope.launch {
            val updated = SignatureStore.save(getApplication(), sig)
            _uiState.update { it.copy(savedSignatures = updated) }
        }
        insertSignature(sig, colorArgb)
    }

    fun deleteSavedSignature(id: String) {
        viewModelScope.launch {
            val updated = SignatureStore.delete(getApplication(), id)
            _uiState.update { it.copy(savedSignatures = updated) }
        }
    }

    fun insertSignature(sig: SavedSignature, colorArgb: Int = sig.defaultColorArgb) {
        val aspect = _uiState.value.currentPageAspectRatio
        val widthNorm = 0.36f
        val heightNorm = (widthNorm * aspect / sig.aspectRatio).coerceIn(0.06f, 0.28f)
        val cx = 0.5f
        val cy = 0.5f
        val ann = PdfAnnotation.Signature(
            strokes = sig.strokes,
            bounds = NormalizedRect(
                cx - widthNorm * 0.5f,
                cy - heightNorm * 0.5f,
                cx + widthNorm * 0.5f,
                cy + heightNorm * 0.5f
            ),
            colorArgb = colorArgb,
            strokeWidthRatio = 0.0055f
        )
        addAnnotation(ann, selectAfterAdd = true)
    }

    fun insertStamp(label: String, subLabel: String?, colorArgb: Int) {
        val cleanLabel = label.trim().uppercase()
        if (cleanLabel.isEmpty()) return
        val aspect = _uiState.value.currentPageAspectRatio
        val w = 0.34f
        val h = (if (subLabel.isNullOrBlank()) 0.11f else 0.145f) * (aspect / 0.707f).coerceIn(0.75f, 1.4f)
        val ann = PdfAnnotation.Stamp(
            label = cleanLabel,
            subLabel = subLabel?.takeIf { it.isNotBlank() },
            bounds = NormalizedRect(0.5f - w * 0.5f, 0.5f - h * 0.5f, 0.5f + w * 0.5f, 0.5f + h * 0.5f),
            colorArgb = colorArgb
        )
        addAnnotation(ann, selectAfterAdd = true)
    }

    fun insertImageFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val prepared = withContext(Dispatchers.IO) {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext null
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: return@withContext null
                    val maxDim = 1600
                    val scale = min(1f, maxDim.toFloat() / max(decoded.width, decoded.height))
                    val scaled = if (scale < 1f) {
                        decoded.scale(
                            (decoded.width * scale).roundToInt().coerceAtLeast(1),
                            (decoded.height * scale).roundToInt().coerceAtLeast(1)
                        ).also { if (it !== decoded) decoded.recycle() }
                    } else {
                        decoded
                    }
                    val outFile = File(app.cacheDir, "editor_img_${UUID.randomUUID()}.png")
                    FileOutputStream(outFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.PNG, 95, fos)
                    }
                    Triple(outFile, scaled, scaled.width.toFloat() / scaled.height.coerceAtLeast(1))
                } ?: return@launch

                val [imgFile, bmp, imgAspect] = prepared
                tempFiles.add(imgFile)
                val pageAspect = _uiState.value.currentPageAspectRatio
                val w = 0.36f
                val h = (w * pageAspect / imgAspect).coerceIn(0.08f, 0.55f)
                val ann = PdfAnnotation.ImageOverlay(
                    imagePath = imgFile.absolutePath,
                    bounds = NormalizedRect(0.5f - w * 0.5f, 0.5f - h * 0.5f, 0.5f + w * 0.5f, 0.5f + h * 0.5f),
                    aspectRatio = imgAspect
                )
                _uiState.update { s ->
                    s.copy(imageBitmapCache = s.imageBitmapCache + (imgFile.absolutePath to bmp))
                }
                addAnnotation(ann, selectAfterAdd = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Không thể chèn ảnh: ${e.message}") }
            }
        }
    }

    fun exportPdf(config: ExportConfig) {
        val state = _uiState.value
        val src = state.sourceFile ?: return
        viewModelScope.launch {
            _exportState.value = EditorExportState.Exporting(0, state.totalPages)
            val result = PdfAnnotationExporter.export(
                context = getApplication(),
                sourceFile = src,
                annotationsByPage = state.annotationsByPage,
                config = config,
                onProgress = { cur, tot ->
                    _exportState.value = EditorExportState.Exporting(cur, tot)
                }
            )
            result.onSuccess { outFile ->
                _uiState.update { it.copy(hasUnsavedChanges = false) }
                _exportState.value = EditorExportState.Success(
                    pdfFile = outFile,
                    fileName = outFile.name,
                    pageCount = state.totalPages,
                    fileSize = outFile.length()
                )
            }.onFailure { err ->
                _exportState.value = EditorExportState.Error(err.message ?: "Không thể xuất tệp PDF.")
            }
        }
    }

    fun resetExportState() {
        _exportState.value = EditorExportState.Idle
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        loadJob?.cancel()
        zoomRenderJob?.cancel()
        pdfSession?.close()
        pdfSession = null
        tempFiles.forEach { file ->
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
        }
        tempFiles.clear()
    }
}
