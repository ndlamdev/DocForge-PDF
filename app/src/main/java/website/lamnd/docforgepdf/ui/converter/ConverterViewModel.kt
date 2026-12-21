package website.lamnd.docforgepdf.ui.converter

import android.content.Context
import android.graphics.BitmapFactory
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
import website.lamnd.docforgepdf.core.pdf.ImageToPdfEngine
import website.lamnd.docforgepdf.core.pdf.PdfExportOptions
import website.lamnd.docforgepdf.core.pdf.PdfPageSize
import java.io.File

sealed interface ConverterUiState {
    object Idle : ConverterUiState
    data class ImagesSelected(val uris: List<Uri>) : ConverterUiState
}

sealed interface ConverterExportState {
    object Idle : ConverterExportState
    object Converting : ConverterExportState
    data class ExportSuccess(
        val pdfFile: File,
        val fileName: String,
        val pageCount: Int,
        val fileSize: Long
    ) : ConverterExportState
    data class Error(val message: String) : ConverterExportState
}

class ConverterViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<ConverterUiState>(ConverterUiState.Idle)
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()

    private val _exportState = MutableStateFlow<ConverterExportState>(ConverterExportState.Idle)
    val exportState: StateFlow<ConverterExportState> = _exportState.asStateFlow()

    fun addImages(newUris: List<Uri>) {
        if (newUris.isEmpty()) return
        val currentUris = when (val state = _uiState.value) {
            is ConverterUiState.ImagesSelected -> state.uris
            else -> emptyList()
        }
        _uiState.update { ConverterUiState.ImagesSelected(currentUris + newUris) }
    }

    fun removeImage(index: Int) {
        if (_uiState.value !is ConverterUiState.ImagesSelected) return
        val currentUris = (_uiState.value as ConverterUiState.ImagesSelected).uris.toMutableList()
        if (index in currentUris.indices) {
            currentUris.removeAt(index)
            if (currentUris.isEmpty()) {
                _uiState.update { ConverterUiState.Idle }
            } else {
                _uiState.update { ConverterUiState.ImagesSelected(currentUris) }
            }
        }
    }

    fun clearImages() {
        _uiState.update { ConverterUiState.Idle }
    }

    fun clearExportState() {
        _exportState.update { ConverterExportState.Idle }
    }

     fun convertImagesToPdf(context: Context, customName: String = "") {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val state = _uiState.value
                if (state !is ConverterUiState.ImagesSelected || state.uris.isEmpty()) return@withContext

                _exportState.update { ConverterExportState.Converting }

                try {
                    val bitmaps = state.uris.mapNotNull { uri ->
                        context.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it)
                        }
                    }

                    if (bitmaps.isNotEmpty()) {
                        val fileName = if (customName.isNotBlank()) {
                            if (customName.endsWith(".pdf", ignoreCase = true)) customName else "$customName.pdf"
                        } else {
                            "converted_${System.currentTimeMillis()}.pdf"
                        }

                        val output = File(context.filesDir, fileName)
                        val result = ImageToPdfEngine.generatePdf(
                            context = context,
                            bitmaps = bitmaps,
                            outputFile = output,
                            options = PdfExportOptions(pageSize = PdfPageSize.A4)
                        )

                        _exportState.update {
                            ConverterExportState.ExportSuccess(
                                pdfFile = result.file,
                                fileName = result.file.name,
                                pageCount = state.uris.size,
                                fileSize = result.file.length()
                            )
                        }
                    } else {
                        _exportState.update {
                            ConverterExportState.Error("Không thể đọc tệp hình ảnh")
                        }
                    }
                } catch (e: Exception) {
                    _exportState.update {
                        ConverterExportState.Error("Lỗi chuyển đổi: ${e.localizedMessage}")
                    }
                }
            }
        }
    }
}
