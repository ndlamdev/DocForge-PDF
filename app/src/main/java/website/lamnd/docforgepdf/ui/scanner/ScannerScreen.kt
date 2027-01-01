package website.lamnd.docforgepdf.ui.scanner

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import android.net.Uri
import website.lamnd.docforgepdf.core.share.ProjectShareEngine
import website.lamnd.docforgepdf.ui.common.dialog.AppErrorDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportSuccessDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportingProgressDialog
import website.lamnd.docforgepdf.ui.scanner.camera.CameraXScannerView
import website.lamnd.docforgepdf.ui.scanner.edit.ScannerEditView

@Composable
fun ScannerScreen(
    viewModel: ScannerViewModel = viewModel(),
    onOpenDrawer: () -> Unit = {},
    onBack: () -> Unit = {},
    onOpenReader: (Uri) -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val exportState by viewModel.exportState.collectAsState()

    when (val state = exportState) {
        is ScannerExportState.Idle -> {}
        is ScannerExportState.Exporting -> {
            AppExportingProgressDialog(
                show = true,
                title = "Đang xuất tệp PDF...",
                message = "Đang xuất tài liệu PDF. Vui lòng đợi..."
            )
        }

        is ScannerExportState.ExportSuccess -> {
            AppExportSuccessDialog(
                show = true,
                pdfFile = state.pdfFile,
                fileName = state.fileName,
                pageCount = state.pageCount,
                fileSize = state.fileSize,
                onShare = { ProjectShareEngine.sharePdfFile(context, state.pdfFile) },
                openFile = {
                    val fileUri = Uri.fromFile(state.pdfFile)
                    viewModel.clear()
                    onOpenReader(fileUri)
                },
                onDone = {
                    viewModel.clear()
                },
                onDismiss = { viewModel.clear() }
            )
        }

        is ScannerExportState.Error -> {
            AppErrorDialog(
                show = true,
                title = "Lỗi xuất tệp!",
                description = state.message,
                onBackToMenu = onBack,
                onClose = { viewModel.clearExport() }
            )
        }
    }

    when (val state = uiState) {
        is ScannerUiState.CameraView -> {
            CameraXScannerView(
                capturedPagesCount = state.capturedPagesCount,
                lastCapturedThumbnail = state.lastCapturedThumbnail,
                onPageCaptured = { bitmap, quadPoints ->
                    viewModel.addPage(bitmap, quadPoints)
                },
                onPagesImported = { items ->
                    viewModel.addPagesWithQuads(items)
                },
                onProceedToEdit = {
                    viewModel.switchToEdit()
                },
                onOpenDrawer = onOpenDrawer,
                onBack = onBack
            )
        }

        is ScannerUiState.EditPages -> {
            ScannerEditView(
                pages = state.pages,
                selectedPageIndex = state.selectedPageIndex,
                previewBitmap = state.previewBitmap,
                thumbnails = state.thumbnails,
                isProcessingPreview = state.isProcessingPreview,
                isDetectingQuad = state.isDetectingQuad,
                isExporting = state.isExporting,
                exportMessage = state.exportMessage,
                onSelectPage = { index -> viewModel.selectPage(index) },
                onUpdateQuad = { index, quad -> viewModel.updateQuadPoints(index, quad) },
                onUpdateFilter = { index, filter -> viewModel.updateFilter(index, filter) },
                onUpdateEnhancementOptions = { index, options ->
                    viewModel.updateEnhancementOptions(index, options)
                },
                onApplyFilterToAllPages = { filter, options ->
                    viewModel.applyFilterToAllPages(filter, options)
                },
                onRotatePage = { index -> viewModel.rotatePage(index) },
                onAutoDetectPage = { viewModel.reDetectCurrentPage() },
                onDeletePage = { index -> viewModel.deletePage(index) },
                onAddMorePages = { viewModel.switchToCamera() },
                onBackToCamera = { viewModel.switchToCamera() },
                onExportPdf = { name, options ->
                    viewModel.exportToPdf(context, name, options)
                }
            )
        }

        is ScannerUiState.Error -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                ) {
                    Text(
                        text = "Lỗi",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = state.message, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { viewModel.switchToCamera() }) {
                        Text("Quay lại máy ảnh", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
