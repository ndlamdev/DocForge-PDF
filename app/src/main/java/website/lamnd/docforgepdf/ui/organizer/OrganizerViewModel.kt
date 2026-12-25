package website.lamnd.docforgepdf.ui.organizer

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
import website.lamnd.docforgepdf.core.pdf.PageItem
import website.lamnd.docforgepdf.core.pdf.PdfDocumentSession
import website.lamnd.docforgepdf.core.pdf.PdfLoadException
import website.lamnd.docforgepdf.core.pdf.PdfOrganizerEngine
import website.lamnd.docforgepdf.core.pdf.PdfSessionConfig
import website.lamnd.docforgepdf.core.pdf.toVietnameseMessage
import java.io.File

sealed interface OrganizerUiState {
    object Idle : OrganizerUiState

    object PdfLoading : OrganizerUiState

    data class PdfLoaded(
        val pages: List<PageItem>,
        val selectedFile: File,
        val originalFileName: String,
        val sessionId: Long
    ) : OrganizerUiState

    data class Error(val message: String) : OrganizerUiState
}

sealed interface OrganizerExportState {
    object Idle : OrganizerExportState

    data class ExportSuccess(
        val pdfFile: File,
        val fileName: String,
        val pageCount: Int,
        val fileSize: Long,
    ) : OrganizerExportState

    object PdfExporting : OrganizerExportState

    data class Error(val message: String) : OrganizerExportState
}

class OrganizerViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<OrganizerUiState>(OrganizerUiState.Idle)
    val uiState: StateFlow<OrganizerUiState> = _uiState.asStateFlow()

    private val _exportState = MutableStateFlow<OrganizerExportState>(OrganizerExportState.Idle)
    val exportState: StateFlow<OrganizerExportState> = _exportState.asStateFlow()

    private var session: PdfDocumentSession? = null
    private var loadJob: Job? = null

    fun loadFile(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { OrganizerUiState.PdfLoading }
            try {
                val resolved = SafUriManager(appContext)
                    .resolveReadableFile(uri, "organizer_")
                    .getOrElse { err ->
                        _uiState.update {
                            OrganizerUiState.Error(err.message ?: "Lỗi trong quá trình load file!")
                        }
                        return@launch
                    }

                val newSession = PdfDocumentSession.openFromFile(
                    file = resolved.file,
                    config = PdfSessionConfig.thumbnailPreset(),
                    deleteFileOnClose = resolved.isOwnedTempFile
                ).getOrElse { err ->
                    val message = if (err is PdfLoadException) {
                        err.code.toVietnameseMessage()
                    } else {
                        err.message ?: "Lỗi trong quá trình load file!"
                    }
                    _uiState.update { OrganizerUiState.Error(message) }
                    return@launch
                }

                val oldSession = session
                session = newSession
                oldSession?.close()

                _uiState.update {
                    OrganizerUiState.PdfLoaded(
                        pages = List(newSession.pageCount) { PageItem(originalPageIndex = it) },
                        selectedFile = resolved.file,
                        originalFileName = resolved.displayName,
                        sessionId = newSession.sessionId
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    OrganizerUiState.Error(e.message ?: "Lỗi trong quá trình load file!")
                }
            }
        }
    }

    fun getCachedThumbnail(originalPageIndex: Int, targetWidthPx: Int): Bitmap? =
        session?.getCachedPage(originalPageIndex, targetWidthPx)

    suspend fun loadThumbnail(originalPageIndex: Int, targetWidthPx: Int): Bitmap? =
        session?.renderThumbnail(originalPageIndex, targetWidthPx)

    fun rotationDegrees(index: Int) {
        if (uiState.value !is OrganizerUiState.PdfLoaded) return
        val state = uiState.value as OrganizerUiState.PdfLoaded
        val pages = state.pages.toMutableList()
        val current = pages[index]
        pages[index] = current.copy(rotationDegrees = (current.rotationDegrees + 90f) % 360f)
        _uiState.update { state.copy(pages = pages) }
    }

    fun removePage(index: Int) {
        if (uiState.value !is OrganizerUiState.PdfLoaded) return
        val state = uiState.value as OrganizerUiState.PdfLoaded
        val pages = state.pages.toMutableList()
        pages.removeAt(index)
        _uiState.update { state.copy(pages = pages) }
    }

    fun clear() {
        loadJob?.cancel()
        session?.close()
        session = null
        _uiState.update { OrganizerUiState.Idle }
        _exportState.update { OrganizerExportState.Idle }
    }

    fun save(outputName: String = "") {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (uiState.value !is OrganizerUiState.PdfLoaded) return@withContext
                val state = uiState.value as OrganizerUiState.PdfLoaded
                _exportState.update { OrganizerExportState.PdfExporting }

                val file = PdfOrganizerEngine.saveOrganizedPdf(
                    state.selectedFile, state.pages, state.originalFileName
                )

                if (file != null) {
                    _exportState.update {
                        OrganizerExportState.ExportSuccess(
                            file,
                            outputName,
                            state.pages.size,
                            file.length(),
                        )
                    }
                } else {
                    _exportState.update {
                        OrganizerExportState.Error("Có lỗi trong quá trình xuất file")
                    }
                }
            }
        }
    }

    fun clearExport() {
        _exportState.update {
            OrganizerExportState.Idle
        }
    }

    override fun onCleared() {
        super.onCleared()
        loadJob?.cancel()
        session?.close()
        session = null
    }
}
