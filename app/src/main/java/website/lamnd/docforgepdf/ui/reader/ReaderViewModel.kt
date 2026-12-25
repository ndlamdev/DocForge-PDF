package website.lamnd.docforgepdf.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PdfDocumentSession
import website.lamnd.docforgepdf.core.pdf.PdfLoadException
import website.lamnd.docforgepdf.core.pdf.PdfNormalizedRect
import website.lamnd.docforgepdf.core.pdf.toVietnameseMessage
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

class ReaderViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val navTokenGenerator = AtomicLong(0L)
    private val zoomTokenGenerator = AtomicLong(0L)

    private var session: PdfDocumentSession? = null
    private var loadJob: Job? = null

    fun loadFile(context: Context, uri: Uri, forceReload: Boolean = false) {
        val currentSession = session
        if (!forceReload &&
            _uiState.value.selectedUri == uri &&
            currentSession != null &&
            !currentSession.isClosed
        ) {
            return
        }

        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val displayName = withContext(Dispatchers.IO) {
                    SafUriManager(appContext).getDisplayName(uri)
                }
                val openResult = PdfDocumentSession.openFromUri(appContext, uri)
                val newSession = openResult.getOrElse { err ->
                    val message = if (err is PdfLoadException) {
                        err.code.toVietnameseMessage()
                    } else {
                        err.message ?: "Không thể mở tệp PDF đã chọn!"
                    }
                    _uiState.update { it.copy(isLoading = false, errorMessage = message) }
                    return@launch
                }

                val oldSession = session
                session = newSession
                oldSession?.close()

                val defaultFitMode = defaultFitModeFor(_uiState.value.transitionMode)
                _uiState.update {
                    it.copy(
                        selectedUri = uri,
                        fileName = displayName,
                        sessionId = newSession.sessionId,
                        defaultPageAspectRatio = newSession.defaultAspectRatio,
                        pageAspectRatios = mapOf(0 to newSession.defaultAspectRatio),
                        currentPage = 1,
                        totalPages = newSession.pageCount,
                        scale = ReaderViewportMath.MIN_SCALE,
                        fitMode = defaultFitMode,
                        rotationDegrees = 0,
                        navigationRequest = null,
                        zoomCommand = null,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Lỗi khi nạp tài liệu PDF!"
                    )
                }
            }
        }
    }

    fun getCachedPage(
        pageIndex: Int,
        targetWidthPx: Int,
        rotationDegrees: Int = _uiState.value.rotationDegrees
    ): Bitmap? = session?.getCachedPage(
        pageIndex = pageIndex,
        targetWidthPx = targetWidthPx,
        allowLowerResFallback = true,
        rotationDegrees = rotationDegrees
    )

    suspend fun loadPageBitmap(
        pageIndex: Int,
        targetWidthPx: Int,
        rotationDegrees: Int = _uiState.value.rotationDegrees
    ): Bitmap? {
        val currentSession = session ?: return null
        val bitmap = currentSession.renderPage(pageIndex, targetWidthPx, rotationDegrees)
        currentSession.getCachedDimension(pageIndex)?.aspectRatio?.let { ratio ->
            updatePageAspectRatioIfChanged(pageIndex, ratio)
        }
        return bitmap
    }

    suspend fun loadPageRegion(
        pageIndex: Int,
        region: PdfNormalizedRect,
        outputWidthPx: Int,
        outputHeightPx: Int,
        rotationDegrees: Int = _uiState.value.rotationDegrees
    ): Bitmap? = session?.renderPageRegion(
        pageIndex = pageIndex,
        region = region,
        outputWidthPx = outputWidthPx,
        outputHeightPx = outputHeightPx,
        rotationDegrees = rotationDegrees
    )

    suspend fun ensurePageDimension(pageIndex: Int): Float {
        val currentSession = session ?: return _uiState.value.defaultPageAspectRatio
        val cached = _uiState.value.pageAspectRatios[pageIndex]
        if (cached != null) return cached
        val dim =
            currentSession.getPageDimension(pageIndex) ?: return currentSession.defaultAspectRatio
        updatePageAspectRatioIfChanged(pageIndex, dim.aspectRatio)
        return dim.aspectRatio
    }

    fun getEffectivePageAspectRatio(
        pageIndex: Int,
        state: ReaderUiState = _uiState.value
    ): Float {
        val rawRatio = state.pageAspectRatios[pageIndex]
            ?: session?.getCachedDimension(pageIndex)?.aspectRatio
            ?: state.defaultPageAspectRatio
        return PdfDocumentSession.effectiveAspectRatio(rawRatio, state.rotationDegrees)
    }

    fun prefetchAround(
        pageIndex0Based: Int,
        targetWidthPx: Int,
        rotationDegrees: Int = _uiState.value.rotationDegrees
    ) {
        session?.prefetchPages(
            scope = viewModelScope,
            centerPage = pageIndex0Based,
            radius = 2,
            targetWidthPx = targetWidthPx,
            rotationDegrees = rotationDegrees
        )
    }

    fun onVisiblePageChanged(page1Based: Int) {
        _uiState.update { state ->
            val maxPage = state.totalPages.coerceAtLeast(1)
            val clamped = page1Based.coerceIn(1, maxPage)
            if (state.currentPage == clamped) state else state.copy(currentPage = clamped)
        }
    }

    fun jumpToPage(targetPage: Int, smooth: Boolean = true) {
        _uiState.update { state ->
            val maxPage = state.totalPages.coerceAtLeast(1)
            val clamped = targetPage.coerceIn(1, maxPage)
            state.copy(
                currentPage = clamped,
                navigationRequest = PageNavigationRequest(
                    targetPage = clamped,
                    smooth = smooth,
                    token = navTokenGenerator.incrementAndGet()
                )
            )
        }
    }

    fun goToPreviousPage() {
        val target = (_uiState.value.currentPage - 1).coerceAtLeast(1)
        jumpToPage(target, smooth = true)
    }

    fun goToNextPage() {
        val maxPage = _uiState.value.totalPages.coerceAtLeast(1)
        val target = (_uiState.value.currentPage + 1).coerceAtMost(maxPage)
        jumpToPage(target, smooth = true)
    }

    fun onGestureScaleChanged(liveScale: Float) {
        val clamped = liveScale.coerceIn(ReaderViewportMath.MIN_SCALE, ReaderViewportMath.MAX_SCALE)
        _uiState.update { state ->
            if (abs(state.scale - clamped) < 0.005f) state else state.copy(scale = clamped)
        }
    }

    fun zoomIn() {
        emitZoomCommand(
            (_uiState.value.scale + 0.5f).coerceAtMost(ReaderViewportMath.MAX_SCALE),
            animate = true
        )
    }

    fun zoomOut() {
        emitZoomCommand(
            (_uiState.value.scale - 0.5f).coerceAtLeast(ReaderViewportMath.MIN_SCALE),
            animate = true
        )
    }

    fun setZoomFromSlider(targetScale: Float) {
        emitZoomCommand(
            targetScale.coerceIn(
                ReaderViewportMath.MIN_SCALE,
                ReaderViewportMath.MAX_SCALE
            ), animate = false
        )
    }

    fun resetZoom() {
        emitZoomCommand(ReaderViewportMath.MIN_SCALE, animate = true)
    }

    fun setTransitionMode(mode: PageTransitionMode) {
        _uiState.update { state ->
            state.copy(
                transitionMode = mode,
                fitMode = defaultFitModeFor(mode),
                scale = ReaderViewportMath.MIN_SCALE,
                zoomCommand = ZoomCommand(
                    targetScale = ReaderViewportMath.MIN_SCALE,
                    animate = false,
                    token = zoomTokenGenerator.incrementAndGet()
                )
            )
        }
    }

    fun toggleFitMode() {
        val next = if (_uiState.value.fitMode == ReaderFitMode.FIT_PAGE) {
            ReaderFitMode.FIT_WIDTH
        } else {
            ReaderFitMode.FIT_PAGE
        }
        setFitMode(next)
    }

    fun setFitMode(mode: ReaderFitMode) {
        _uiState.update { state ->
            if (state.fitMode == mode) state else state.copy(fitMode = mode)
        }
    }

    fun rotateClockwise() {
        setRotationDegrees(_uiState.value.rotationDegrees + 90)
    }

    fun setRotationDegrees(degrees: Int) {
        val normalized = PdfDocumentSession.normalizeRotation(degrees)
        _uiState.update { state ->
            if (state.rotationDegrees == normalized) {
                state
            } else {
                state.copy(
                    rotationDegrees = normalized,
                    scale = ReaderViewportMath.MIN_SCALE,
                    zoomCommand = ZoomCommand(
                        targetScale = ReaderViewportMath.MIN_SCALE,
                        animate = false,
                        token = zoomTokenGenerator.incrementAndGet()
                    )
                )
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        loadJob?.cancel()
        session?.close()
        session = null
    }

    private fun emitZoomCommand(targetScale: Float, animate: Boolean) {
        val clamped =
            targetScale.coerceIn(ReaderViewportMath.MIN_SCALE, ReaderViewportMath.MAX_SCALE)
        _uiState.update { state ->
            state.copy(
                scale = clamped,
                zoomCommand = ZoomCommand(
                    targetScale = clamped,
                    animate = animate,
                    token = zoomTokenGenerator.incrementAndGet()
                )
            )
        }
    }

    private fun updatePageAspectRatioIfChanged(pageIndex: Int, ratio: Float) {
        if (!ratio.isFinite() || ratio <= 0f) return
        _uiState.update { state ->
            val existing = state.pageAspectRatios[pageIndex]
            if (existing != null && abs(existing - ratio) <= 0.002f) {
                state
            } else {
                val updated = state.pageAspectRatios.toMutableMap().apply {
                    put(pageIndex, ratio)
                }
                state.copy(pageAspectRatios = updated)
            }
        }
    }

    private fun defaultFitModeFor(mode: PageTransitionMode): ReaderFitMode = when (mode) {
        PageTransitionMode.VERTICAL_SCROLL -> ReaderFitMode.FIT_WIDTH
        PageTransitionMode.HORIZONTAL_PAGER,
        PageTransitionMode.BUTTON_NAV -> ReaderFitMode.FIT_PAGE
    }

    fun clear() {
        _uiState.update { ReaderUiState() }
        clearError()
        loadJob?.cancel()
        session?.close()
        session = null
    }
}
