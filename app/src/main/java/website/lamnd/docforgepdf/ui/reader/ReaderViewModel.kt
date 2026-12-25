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
import website.lamnd.docforgepdf.core.pdf.toVietnameseMessage

class ReaderViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var session: PdfDocumentSession? = null
    private var loadJob: Job? = null

    fun loadFile(context: Context, uri: Uri) {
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

                _uiState.update {
                    it.copy(
                        selectedUri = uri,
                        fileName = displayName,
                        sessionId = newSession.sessionId,
                        defaultPageAspectRatio = newSession.defaultAspectRatio,
                        currentPage = 1,
                        totalPages = newSession.pageCount,
                        scale = 1.0f,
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

    fun getCachedPage(pageIndex: Int, targetWidthPx: Int): Bitmap? =
        session?.getCachedPage(pageIndex, targetWidthPx, allowLowerResFallback = true)

    suspend fun loadPageBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap? =
        session?.renderPage(pageIndex, targetWidthPx)

    fun getPageAspectRatio(pageIndex: Int): Float {
        val s = session ?: return _uiState.value.defaultPageAspectRatio
        return s.getCachedDimension(pageIndex)?.aspectRatio ?: s.defaultAspectRatio
    }

    fun prefetchAround(pageIndex0Based: Int, targetWidthPx: Int) {
        session?.prefetchPages(
            scope = viewModelScope,
            centerPage = pageIndex0Based,
            radius = 2,
            targetWidthPx = targetWidthPx
        )
    }

    fun updateCurrentPage(pageIndex: Int) {
        _uiState.update { state ->
            val clamped = pageIndex.coerceIn(1, state.totalPages.coerceAtLeast(1))
            state.copy(currentPage = clamped)
        }
    }

    fun updateScale(newScale: Float) {
        _uiState.update { state ->
            val clampedScale = newScale.coerceIn(0.5f, 4.0f)
            state.copy(scale = clampedScale)
        }
    }

    fun zoomIn() {
        _uiState.update { state ->
            val newScale = (state.scale + 0.25f).coerceAtMost(4.0f)
            state.copy(scale = newScale)
        }
    }

    fun zoomOut() {
        _uiState.update { state ->
            val newScale = (state.scale - 0.25f).coerceAtLeast(0.5f)
            state.copy(scale = newScale)
        }
    }

    fun resetZoom() {
        _uiState.update { it.copy(scale = 1.0f) }
    }

    fun setTransitionMode(mode: PageTransitionMode) {
        _uiState.update { it.copy(transitionMode = mode) }
    }

    fun jumpToPage(targetPage: Int) {
        updateCurrentPage(targetPage)
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        loadJob?.cancel()
        session?.close()
        session = null
    }
}
