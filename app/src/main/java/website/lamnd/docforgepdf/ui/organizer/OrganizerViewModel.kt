package website.lamnd.docforgepdf.ui.organizer

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PageItem
import website.lamnd.docforgepdf.core.pdf.PdfOrganizerEngine
import java.io.File

sealed interface OrganizerUiState {
    object Idle : OrganizerUiState

    object PdfLoading : OrganizerUiState

    data class PdfLoaded(
        val pages: List<PageItem>,
        val selectedFile: File,
        val originalFileName: String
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

    fun loadFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { OrganizerUiState.PdfLoading }

            val safManager = SafUriManager(context)

            val originalFileName = safManager.getDisplayName(uri)
            val tempFile = safManager.copyUriToTempFile(
                uri, "organizer_"
            )

            var selectedFile: File? = null
            var pages: List<PageItem> = listOf()

            tempFile?.let { file ->
                selectedFile = file
                pages = PdfOrganizerEngine.loadPages(file)
            }

            if (selectedFile == null) {
                _uiState.update { OrganizerUiState.Error("Lỗi trong quá trình load file!") }
            } else {
                _uiState.update {
                    OrganizerUiState.PdfLoaded(
                        pages,
                        selectedFile,
                        originalFileName
                    )
                }
            }
        }
    }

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
}
