package website.lamnd.docforgepdf.ui.split

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PdfSplitMergeEngine
import java.io.File

sealed interface SplitUiState {

    object Idle : SplitUiState
    object LoadingFile : SplitUiState
    data class FileLoaded(
        val selectedFile: File,
        val originalFileName: String,
        val thumbnails: List<Bitmap?>,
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

    fun load(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { SplitUiState.LoadingFile }
            val safManager = SafUriManager(context)
            var originalFileName = safManager.getDisplayName(uri)
            val dotIndex = originalFileName.lastIndexOf(".")
            originalFileName =
                if (dotIndex <= 0) originalFileName else originalFileName.substring(0, dotIndex)
            val tempFile = safManager.copyUriToTempFile(uri, "split_")
            if (tempFile != null) {
                val thumbnails = PdfSplitMergeEngine.loadPageThumbnails(tempFile)
                _uiState.update {
                    SplitUiState.FileLoaded(
                        tempFile,
                        originalFileName,
                        thumbnails,
                        emptySet()
                    )
                }
            } else {
                _uiState.update {
                    SplitUiState.Error("Lỗi trong quá trình tải tệp")
                }
            }

        }
    }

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
        val cutAfterPages = (0 until state.thumbnails.size - 1).toSet()

        _uiState.update {
            state.copy(cutAfterPages = cutAfterPages, cutMode = CutMode.CUT_EVERY_PAGE)
        }
    }

    fun settingCutEveryTwoPage() {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded
        val cutAfterPages = (0 until state.thumbnails.size - 1 step 2).toSet()

        _uiState.update {
            state.copy(cutAfterPages = cutAfterPages, cutMode = CutMode.CUT_EVERY_TWO_PAGE)
        }
    }

    fun settingCutHalf() {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded

        val mid = (state.thumbnails.size / 2) - 1
        val cutAfterPages = setOf(mid)

        _uiState.update {
            state.copy(cutAfterPages = cutAfterPages, cutMode = CutMode.CUT_HALF)
        }
    }

    fun settingCutAfter(afterPage: Int) {
        if (uiState.value !is SplitUiState.FileLoaded) return

        val state = uiState.value as SplitUiState.FileLoaded

        val cutAfterPages = state.cutAfterPages + afterPage

        val mid = (state.thumbnails.size / 2) - 1

        val cutMode = if (afterPage == mid && cutAfterPages.size == 1) CutMode.CUT_HALF
        else if (cutAfterPages.size == state.thumbnails.size - 1) CutMode.CUT_EVERY_PAGE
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

        val mid = (state.thumbnails.size / 2) - 1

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
        _exportState.update { SplitExportState.Idle }
        _uiState.update { SplitUiState.Idle }
    }


}