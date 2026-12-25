package website.lamnd.docforgepdf.ui.merge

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
import website.lamnd.docforgepdf.core.pdf.MergeFileInfo
import website.lamnd.docforgepdf.core.pdf.PdfSplitMergeEngine
import website.lamnd.docforgepdf.utils.helper.FileHelper
import java.io.File

sealed interface MergeUiState {
    object Idle : MergeUiState
    object LoadingFiles : MergeUiState
    data class FilesLoaded(
        val files: List<MergeFileInfo>,
        val viewMode: ViewMode = ViewMode.LIST
    ) : MergeUiState
}

sealed interface MergeExportState {
    object Idle : MergeExportState
    object Merging : MergeExportState
    data class ExportSuccess(
        val pdfFile: File,
        val fileName: String,
        val pageCount: Int,
        val fileSize: Long
    ) : MergeExportState

    data class Error(val message: String) : MergeExportState
}

class MergeViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<MergeUiState>(MergeUiState.Idle)
    val uiState: StateFlow<MergeUiState> = _uiState.asStateFlow()

    private val _exportState = MutableStateFlow<MergeExportState>(MergeExportState.Idle)
    val exportState: StateFlow<MergeExportState> = _exportState.asStateFlow()

    private var currentViewMode = ViewMode.LIST
    private val ownedTempFiles = mutableSetOf<File>()

    fun addFiles(context: Context, uris: List<Uri>) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (uris.isEmpty()) return@withContext

                val existingFiles = when (val state = _uiState.value) {
                    is MergeUiState.FilesLoaded -> state.files
                    else -> emptyList()
                }

                _uiState.update { MergeUiState.LoadingFiles }

                val safManager = SafUriManager(appContext)
                val newItems = mutableListOf<MergeFileInfo>()
                uris.forEach { uri ->
                    val resolved = safManager.resolveReadableFile(uri, "merge_").getOrNull()
                    if (resolved != null) {
                        if (resolved.isOwnedTempFile) {
                            synchronized(ownedTempFiles) { ownedTempFiles.add(resolved.file) }
                        }
                        val info = PdfSplitMergeEngine.getMergeFileInfo(resolved.file)
                        newItems.add(info.copy(displayName = resolved.displayName))
                    }
                }

                val updatedFiles = existingFiles + newItems
                if (updatedFiles.isEmpty()) {
                    _uiState.update { MergeUiState.Idle }
                } else {
                    _uiState.update { MergeUiState.FilesLoaded(updatedFiles, currentViewMode) }
                }
            }
        }
    }

    fun removeFile(index: Int) {
        if (_uiState.value !is MergeUiState.FilesLoaded) return
        val files = (_uiState.value as MergeUiState.FilesLoaded).files.toMutableList()
        if (index in files.indices) {
            val removed = files.removeAt(index)
            deleteIfOwned(removed.file)
            if (files.isEmpty()) {
                _uiState.update { MergeUiState.Idle }
            } else {
                _uiState.update { MergeUiState.FilesLoaded(files, currentViewMode) }
            }
        }
    }

    fun moveUp(index: Int) {
        if (index <= 0 || _uiState.value !is MergeUiState.FilesLoaded) return
        val files = (_uiState.value as MergeUiState.FilesLoaded).files.toMutableList()
        val temp = files[index]
        files[index] = files[index - 1]
        files[index - 1] = temp
        _uiState.update { MergeUiState.FilesLoaded(files, currentViewMode) }
    }

    fun moveDown(index: Int) {
        if (_uiState.value !is MergeUiState.FilesLoaded) return
        val files = (_uiState.value as MergeUiState.FilesLoaded).files.toMutableList()
        if (index >= files.size - 1) return
        val temp = files[index]
        files[index] = files[index + 1]
        files[index + 1] = temp
        _uiState.update { MergeUiState.FilesLoaded(files, currentViewMode) }
    }

    fun clear() {
        deleteAllOwnedTempFiles()
        _uiState.update { MergeUiState.Idle }
        clearExportState()
    }

    private fun deleteIfOwned(file: File) {
        val shouldDelete = synchronized(ownedTempFiles) { ownedTempFiles.remove(file) }
        if (shouldDelete) {
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun deleteAllOwnedTempFiles() {
        val toDelete = synchronized(ownedTempFiles) {
            ownedTempFiles.toList().also { ownedTempFiles.clear() }
        }
        toDelete.forEach { file ->
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        deleteAllOwnedTempFiles()
    }

    fun toggleViewMode() {
        currentViewMode = if (currentViewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        if (_uiState.value is MergeUiState.FilesLoaded) {
            val files = (_uiState.value as MergeUiState.FilesLoaded).files
            _uiState.update { MergeUiState.FilesLoaded(files, currentViewMode) }
        }
    }

    fun sortFiles(option: SortOption) {
        if (_uiState.value !is MergeUiState.FilesLoaded) return
        val files = (_uiState.value as MergeUiState.FilesLoaded).files.toMutableList()
        when (option) {
            SortOption.NAME_ASC -> files.sortBy { it.displayName.lowercase() }
            SortOption.NAME_DESC -> files.sortByDescending { it.displayName.lowercase() }
            SortOption.DATE_DESC -> files.sortByDescending { it.file.lastModified() }
            SortOption.DATE_ASC -> files.sortBy { it.file.lastModified() }
            SortOption.SIZE_DESC -> files.sortByDescending { it.file.length() }
            SortOption.SIZE_ASC -> files.sortBy { it.file.length() }
        }
        _uiState.update { MergeUiState.FilesLoaded(files, currentViewMode) }
    }

    fun clearExportState() {
        _exportState.update { MergeExportState.Idle }
    }

    fun mergePdfs(outputName: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val state = _uiState.value
                if (state !is MergeUiState.FilesLoaded || state.files.isEmpty()) return@withContext

                _exportState.update { MergeExportState.Merging }

                val fileName =
                    if (outputName.endsWith(
                            ".pdf",
                            ignoreCase = true
                        )
                    ) outputName else "$outputName.pdf"
                val docForgeDir = FileHelper.getDocForgeOutputDir()
                val outputFile = File(docForgeDir, fileName)

                val success = PdfSplitMergeEngine.mergePdfs(state.files.map { it.file }, outputFile)

                if (success) {
                    val totalPages = state.files.sumOf { it.pageCount }
                    _exportState.update {
                        MergeExportState.ExportSuccess(
                            pdfFile = outputFile,
                            fileName = outputFile.name,
                            pageCount = totalPages,
                            fileSize = outputFile.length()
                        )
                    }
                } else {
                    _exportState.update {
                        MergeExportState.Error("Không thể hợp nhất các tệp PDF")
                    }
                }
            }
        }
    }
}
