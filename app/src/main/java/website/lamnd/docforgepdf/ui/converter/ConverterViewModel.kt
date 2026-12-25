package website.lamnd.docforgepdf.ui.converter

import android.content.Context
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
import website.lamnd.docforgepdf.core.data.local.db.DocForgeDatabase
import website.lamnd.docforgepdf.core.data.local.db.entity.RecentFileEntity
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PdfMargin
import website.lamnd.docforgepdf.core.pdf.PdfOrientation
import website.lamnd.docforgepdf.core.pdf.PdfPageSize
import website.lamnd.docforgepdf.core.pdf.converter.ConversionIssue
import website.lamnd.docforgepdf.core.pdf.converter.ConversionIssueCode
import website.lamnd.docforgepdf.core.pdf.converter.ConversionOptions
import website.lamnd.docforgepdf.core.pdf.converter.ConversionProgress
import website.lamnd.docforgepdf.core.pdf.converter.ConversionReport
import website.lamnd.docforgepdf.core.pdf.converter.ConversionResult
import website.lamnd.docforgepdf.core.pdf.converter.ConverterSourceFile
import website.lamnd.docforgepdf.core.pdf.converter.FidelityExpectation
import website.lamnd.docforgepdf.core.pdf.converter.FileFormatInspector
import website.lamnd.docforgepdf.core.pdf.converter.IssueSeverity
import website.lamnd.docforgepdf.core.pdf.converter.PreflightResult
import website.lamnd.docforgepdf.core.pdf.converter.UniversalToPdfConverter
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.UUID

data class ConverterItem(
    val source: ConverterSourceFile,
    val sourceUri: Uri
) {
    val id: String get() = source.id
    val displayName: String get() = source.displayName
    val preflight: PreflightResult get() = source.preflight
}

data class ConverterUiState(
    val items: List<ConverterItem> = emptyList(),
    val rejectedIssues: List<ConversionIssue> = emptyList(),
    val options: ConversionOptions = ConversionOptions(),
    val isInspectingFiles: Boolean = false
) {
    val isEmpty: Boolean get() = items.isEmpty()
    val hasBestEffortItems: Boolean
        get() = items.any { it.preflight.expectation == FidelityExpectation.BEST_EFFORT_WITH_WARNINGS }
}

sealed interface ConverterExportState {
    object Idle : ConverterExportState
    data class Converting(val progress: ConversionProgress? = null) : ConverterExportState
    data class Success(val report: ConversionReport) : ConverterExportState
    data class Error(
        val code: ConversionIssueCode? = null,
        val message: String,
        val issues: List<ConversionIssue> = emptyList()
    ) : ConverterExportState
}

class ConverterViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(ConverterUiState())
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()

    private val _exportState = MutableStateFlow<ConverterExportState>(ConverterExportState.Idle)
    val exportState: StateFlow<ConverterExportState> = _exportState.asStateFlow()

    private val stagedFiles = Collections.synchronizedSet(mutableSetOf<File>())
    private var conversionJob: Job? = null

    fun addFiles(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        val maxSizeBytes = _uiState.value.options.maxInputFileSizeBytes

        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingFiles = true) }
            try {
                val (accepted, rejected) = withContext(Dispatchers.IO) {
                    val safManager = SafUriManager(appContext)
                    val stagingDir = File(appContext.cacheDir, "converter_staging").apply { mkdirs() }
                    val newItems = mutableListOf<ConverterItem>()
                    val newErrors = mutableListOf<ConversionIssue>()

                    for (uri in uris) {
                        val displayName = safManager.getDisplayName(uri)
                        val mimeHint = runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
                        val ext = displayName.substringAfterLast('.', "").takeIf { it.isNotBlank() }
                        val tempFile = File(stagingDir, "conv_${UUID.randomUUID()}" + (ext?.let { ".$it" } ?: ".bin"))

                        val copied = try {
                            appContext.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(tempFile).use { output ->
                                    input.copyTo(output)
                                }
                            } != null
                        } catch (_: Exception) {
                            false
                        }

                        if (!copied) {
                            tempFile.delete()
                            newErrors.add(
                                ConversionIssue(
                                    code = ConversionIssueCode.CORRUPTED_OR_UNREADABLE,
                                    severity = IssueSeverity.ERROR,
                                    title = "Không thể đọc tệp",
                                    detail = "Ứng dụng không mở được luồng dữ liệu cho tệp này.",
                                    sourceFileName = displayName
                                )
                            )
                            continue
                        }

                        val preflight = FileFormatInspector.inspect(
                            file = tempFile,
                            displayName = displayName,
                            mimeHint = mimeHint,
                            maxSizeBytes = maxSizeBytes
                        )
                        val rejection = preflight.rejectionError
                        if (rejection != null) {
                            tempFile.delete()
                            newErrors.add(rejection)
                        } else {
                            stagedFiles.add(tempFile)
                            newItems.add(
                                ConverterItem(
                                    source = ConverterSourceFile(
                                        id = UUID.randomUUID().toString(),
                                        file = tempFile,
                                        displayName = displayName,
                                        mimeType = mimeHint ?: preflight.detectedMime,
                                        preflight = preflight
                                    ),
                                    sourceUri = uri
                                )
                            )
                        }
                    }
                    newItems to newErrors
                }

                _uiState.update { state ->
                    state.copy(
                        items = state.items + accepted,
                        rejectedIssues = state.rejectedIssues + rejected
                    )
                }
            } finally {
                _uiState.update { it.copy(isInspectingFiles = false) }
            }
        }
    }

    fun removeItem(id: String) {
        val removed = _uiState.value.items.firstOrNull { it.id == id } ?: return
        deleteStagedFile(removed.source.file)
        _uiState.update { state ->
            state.copy(items = state.items.filterNot { it.id == id })
        }
    }

    fun moveUp(index: Int) {
        _uiState.update { state ->
            if (index !in 1..state.items.lastIndex) return@update state
            val list = state.items.toMutableList()
            val item = list[index]
            list[index] = list[index - 1]
            list[index - 1] = item
            state.copy(items = list)
        }
    }

    fun moveDown(index: Int) {
        _uiState.update { state ->
            if (index !in 0 until state.items.lastIndex) return@update state
            val list = state.items.toMutableList()
            val item = list[index]
            list[index] = list[index + 1]
            list[index + 1] = item
            state.copy(items = list)
        }
    }

    fun clearAll() {
        val toDelete = _uiState.value.items.map { it.source.file }
        _uiState.update { it.copy(items = emptyList(), rejectedIssues = emptyList()) }
        toDelete.forEach(::deleteStagedFile)
    }

    fun dismissRejectedIssues() {
        _uiState.update { it.copy(rejectedIssues = emptyList()) }
    }

    fun updatePageSize(pageSize: PdfPageSize) {
        _uiState.update { it.copy(options = it.options.copy(pageSize = pageSize)) }
    }

    fun updateOrientation(orientation: PdfOrientation) {
        _uiState.update { it.copy(options = it.options.copy(orientation = orientation)) }
    }

    fun updateMargin(margin: PdfMargin) {
        _uiState.update { it.copy(options = it.options.copy(margin = margin)) }
    }

    fun convertToPdf(context: Context, customName: String = "") {
        val currentState = _uiState.value
        if (currentState.items.isEmpty()) return

        val appContext = context.applicationContext
        val sources = currentState.items.map { it.source }
        val options = currentState.options

        conversionJob?.cancel()
        conversionJob = viewModelScope.launch {
            _exportState.value = ConverterExportState.Converting(progress = null)
            try {
                val result = UniversalToPdfConverter.convert(
                    context = appContext,
                    sources = sources,
                    outputFileName = customName,
                    options = options,
                    onProgress = { progress ->
                        _exportState.value = ConverterExportState.Converting(progress)
                    }
                )
                when (result) {
                    is ConversionResult.Success -> {
                        val report = result.report
                        withContext(Dispatchers.IO) {
                            runCatching {
                                DocForgeDatabase.getInstance(appContext).recentFileDao()
                                    .insertRecentFile(
                                        RecentFileEntity(
                                            fileUri = report.outputFile.absolutePath,
                                            fileName = report.fileName,
                                            fileSize = report.fileSizeBytes,
                                            pageCount = report.totalPages,
                                            lastOpenedTimestamp = System.currentTimeMillis(),
                                            thumbnailPath = report.thumbnailPath
                                        )
                                    )
                            }
                        }
                        _exportState.value = ConverterExportState.Success(report)
                    }
                    is ConversionResult.Failure -> {
                        _exportState.value = ConverterExportState.Error(
                            code = result.code,
                            message = result.message,
                            issues = result.issues
                        )
                    }
                }
            } catch (_: CancellationException) {
                _exportState.value = ConverterExportState.Idle
            } catch (e: Exception) {
                _exportState.value = ConverterExportState.Error(
                    code = ConversionIssueCode.INTERNAL_ERROR,
                    message = e.localizedMessage ?: "Lỗi chuyển đổi không xác định."
                )
            }
        }
    }

    fun cancelConversion() {
        conversionJob?.cancel()
        conversionJob = null
        _exportState.value = ConverterExportState.Idle
    }

    fun clearExportState() {
        _exportState.value = ConverterExportState.Idle
    }

    private fun deleteStagedFile(file: File) {
        stagedFiles.remove(file)
        runCatching { file.delete() }
    }

    override fun onCleared() {
        conversionJob?.cancel()
        val files = synchronized(stagedFiles) {
            val copy = stagedFiles.toList()
            stagedFiles.clear()
            copy
        }
        files.forEach { runCatching { it.delete() } }
        super.onCleared()
    }
}
