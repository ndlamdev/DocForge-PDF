package website.lamnd.docforgepdf.ui.share

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.share.ProjectShareEngine

sealed interface ShareUiState {
    data object Idle : ShareUiState
    data class Compressing(val progress: Float, val currentFileName: String) : ShareUiState
    data class Error(val message: String) : ShareUiState
}

sealed interface ShareUiEvent {
    data class ShowToast(val message: String) : ShareUiEvent
}

class ProjectShareViewModel: ViewModel() {

    private val _uiState = MutableStateFlow<ShareUiState>(ShareUiState.Idle)
    val uiState: StateFlow<ShareUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ShareUiEvent>()
    val events: SharedFlow<ShareUiEvent> = _events.asSharedFlow()

    private var zipJob: Job? = null

    fun shareFolder(context: Context, folderName: String) {
        if (_uiState.value is ShareUiState.Compressing) return

        zipJob?.cancel()
        zipJob = viewModelScope.launch {
            _uiState.update { ShareUiState.Compressing(0f, "Đang chuẩn bị...") }

            val result = ProjectShareEngine.compressFolder(
                context = context,
                folderName,
                onProgress = { progress, fileName ->
                    if (zipJob == null) return@compressFolder
                    _uiState.update { ShareUiState.Compressing(progress, fileName) }
                }
            )

            result.fold(
                onSuccess = { zipFile ->
                    _uiState.update { ShareUiState.Idle }
                    val launched = ProjectShareEngine.launchShareIntent(context, zipFile)
                    if (!launched) {
                        _events.emit(
                            ShareUiEvent.ShowToast("Không tìm thấy ứng dụng nào để nhận file ZIP.")
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { ShareUiState.Idle }
                    val errorMessage = error.message ?: "Có lỗi xảy ra khi nén dự án."
                    _events.emit(ShareUiEvent.ShowToast(errorMessage))
                }
            )
        }
    }

    fun cancelCompression(context: Context) {
        zipJob?.cancel()
        zipJob = null
        _uiState.update { ShareUiState.Idle }
        ProjectShareEngine.cleanupTempShareFiles(context)
    }

    fun clearError() {
        _uiState.update { ShareUiState.Idle }
    }
}
