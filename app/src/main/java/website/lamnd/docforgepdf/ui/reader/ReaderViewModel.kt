package website.lamnd.docforgepdf.ui.reader

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PdfReaderEngine

class ReaderViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    fun loadFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val safManager = SafUriManager(context)
                val displayName = safManager.getDisplayName(uri)
                val tempFile = safManager.copyUriToTempFile(uri, "reader_")

                if (tempFile == null || !tempFile.exists()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Không thể mở tệp PDF đã chọn!"
                        )
                    }
                    return@launch
                }

                val pdfPages = PdfReaderEngine.loadPdfPages(tempFile)

                _uiState.update {
                    it.copy(
                        selectedUri = uri,
                        fileName = displayName,
                        pages = pdfPages,
                        currentPage = 1,
                        totalPages = pdfPages.size,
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
}
