package website.lamnd.docforgepdf.ui.split

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PdfDocumentSession
import website.lamnd.docforgepdf.core.pdf.PdfLoadException
import website.lamnd.docforgepdf.core.pdf.PdfSessionConfig
import website.lamnd.docforgepdf.core.pdf.PdfSplitMergeEngine
import website.lamnd.docforgepdf.core.pdf.toVietnameseMessage
import java.io.File

sealed interface SplitUiState {

    object Idle : SplitUiState
    object LoadingFile : SplitUiState
    data class FileLoaded(
        val selectedFile: File,
        val originalFileName: String,
        val sessionId: Long,
        val totalPages: Int,
        val cutAfterPages: Set<Int>,
        val cutMode: CutMode = CutMode.NOT_CUT
    ) : SplitUiState

    data class Error(val message: String) : SplitUiState
}

enum class CutMode {
    NOT_CUT,
    CUT_EVERY_PAGE,
    CUT_EVERY_TWO_PAGE,
    CUT_HALF,
    NONE
}

sealed interface SplitExportState {
    object Idle : SplitExportState
    object Split : SplitExportState
    data class ExportSuccess(
        val folderOutput: File,
        val files: List<File>,
    ) : SplitExportState

    data class Error(val message: String) : SplitExportState
}


class SplitViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<SplitUiState>(SplitUiState.Idle)
    val uiState: StateFlow<SplitUiState> = _uiState.asStateFlow()

    private val _exportState = MutableStateFlow<SplitExportState>(SplitExportState.Idle)
    val exportState: StateFlow<SplitExportState> = _exportState.asStateFlow()

    private var session: PdfDocumentSession? = null
    private var loadJob: Job? = null

    fun load(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { SplitUiState.LoadingFile }
            try {
                val resolved = SafUriManager(appContext)
                    .resolveReadableFile(uri, "split_")
                    .getOrElse { err ->
                        _uiState.update {
                            SplitUiState.Error(err.message ?: "Lỗi trong quá trình tải tệp")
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
                        err.message ?: "Lỗi trong quá trình tải tệp"
                    }
                    _uiState.update { SplitUiState.Error(message) }
                    return@launch
                }

                val oldSession = session
                session = newSession
                oldSession?.close()

                val baseName = resolved.displayName.substringBeforeLast(".").ifBlank { resolved.displayName }

                _uiState.update {
                    SplitUiState.FileLoaded(
                        selectedFile = resolved.file,
                        originalFileName = baseName,
                        sessionId = newSession.sessionId,
                        totalPages = newSession.pageCount,
                        cutAfterPages = emptySet()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    SplitUiState.Error(e.message ?: "Lỗi trong quá trình tải tệp")
                }
            }
        }
    }

    fun getCachedThumbnail(pageIndex: Int, targetWidthPx: Int): Bitmap? =
        session?.getCachedPage(pageIndex, targetWidthPx)

    suspend fun loadThumbnail(pageIndex: Int, targetWidthPx: Int): Bitmap? =
        session?.renderThumbnail(pageIndex, targetWidthPx)

    fun exportPdf(outputName: String) {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded

        viewModelScope.launch {
            _exportState.update { SplitExportState.Split }
            val (folder, files) = PdfSplitMergeEngine.splitPdfByCutPoints(
                state.selectedFile,
                state.cutAfterPages,
                outputName
            )
            _exportState.update { SplitExportState.ExportSuccess(folder, files) }
        }
    }

    fun clearSettingCut() {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded

        _uiState.update {
            state.copy(cutAfterPages = emptySet(), cutMode = CutMode.NOT_CUT)
        }
    }

    fun settingCutEveryPage() {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded
        if (state.totalPages <= 1) return
        val cutAfterPages = (0 until state.totalPages - 1).toSet()

        _uiState.update {
            state.copy(cutAfterPages = cutAfterPages, cutMode = CutMode.CUT_EVERY_PAGE)
        }
    }

    fun settingCutEveryTwoPage() {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded
        if (state.totalPages <= 1) return
        val cutAfterPages = (0 until state.totalPages - 1 step 2).toSet()

        _uiState.update {
            state.copy(cutAfterPages = cutAfterPages, cutMode = CutMode.CUT_EVERY_TWO_PAGE)
        }
    }

    fun settingCutHalf() {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded
        if (state.totalPages <= 1) return

        val mid = (state.totalPages / 2) - 1
        val cutAfterPages = setOf(mid)

        _uiState.update {
            state.copy(cutAfterPages = cutAfterPages, cutMode = CutMode.CUT_HALF)
        }
    }

    fun settingCutAfter(afterPage: Int) {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded
        if (afterPage !in 0 until state.totalPages - 1) return

        val cutAfterPages = state.cutAfterPages + afterPage

        val mid = (state.totalPages / 2) - 1

        val cutMode = if (afterPage == mid && cutAfterPages.size == 1) CutMode.CUT_HALF
        else if (cutAfterPages.size == state.totalPages - 1) CutMode.CUT_EVERY_PAGE
        else CutMode.NONE

        _uiState.update {
            state.copy(
                cutAfterPages = cutAfterPages,
                cutMode = cutMode
            )
        }
    }

    fun removeCutAfter(afterPage: Int) {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded

        val cutAfterPages = state.cutAfterPages - afterPage

        val mid = (state.totalPages / 2) - 1

        val cutMode = if (cutAfterPages.isEmpty()) CutMode.NOT_CUT
        else if (cutAfterPages.size == 1 && cutAfterPages.contains(mid)) CutMode.CUT_HALF
        else CutMode.NONE

        _uiState.update {
            state.copy(
                cutAfterPages = cutAfterPages,
                cutMode = cutMode
            )
        }
    }

    fun clear() {
        loadJob?.cancel()
        session?.close()
        session = null
        _exportState.update { SplitExportState.Idle }
        _uiState.update { SplitUiState.Idle }
    }

    override fun onCleared() {
        super.onCleared()
        loadJob?.cancel()
        session?.close()
        session = null
    }
}
