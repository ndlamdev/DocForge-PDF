package website.lamnd.docforgepdf.ui.scanner

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import website.lamnd.docforgepdf.ui.scanner.camera.CameraXScannerView
import website.lamnd.docforgepdf.ui.scanner.edit.ScannerEditView

@Composable
fun ScannerScreen(
    viewModel: ScannerViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    when (val state = uiState) {
        is ScannerUiState.CameraView -> {
            CameraXScannerView(
                capturedPagesCount = 0,
                lastCapturedThumbnail = null,
                onPageCaptured = { bitmap ->
                    viewModel.addPage(bitmap)
                },
                onPagesImported = { bitmaps ->
                    viewModel.addPages(bitmaps)
                },
                onProceedToEdit = {
                    viewModel.switchToEdit()
                }
            )
        }

        is ScannerUiState.EditPages -> {
            ScannerEditView(
                pages = state.pages,
                selectedPageIndex = state.selectedPageIndex,
                isExporting = state.isExporting,
                exportMessage = state.exportMessage,
                onSelectPage = { index -> viewModel.selectPage(index) },
                onUpdateQuad = { index, quad -> viewModel.updateQuadPoints(index, quad) },
                onUpdateFilter = { index, filter -> viewModel.updateFilter(index, filter) },
                onRotatePage = { index -> viewModel.rotatePage(index) },
                onDeletePage = { index -> viewModel.deletePage(index) },
                onAddMorePages = { viewModel.switchToCamera() },
                onBackToCamera = { viewModel.switchToCamera() },
                onExportPdf = { name, options ->
                    viewModel.exportToPdf(context, name, options)
                }
            )
        }

        is ScannerUiState.ExportSuccess -> {
            AlertDialog(
                onDismissRequest = { viewModel.resetToCamera() },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("PDF Created Successfully!") },
                text = {
                    Column {
                        Text(text = "File Name: ${state.fileName}")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = "Total Pages: ${state.pageCount}")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = "File Size: ${state.fileSize / 1024} KB")
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "Saved to: ${state.pdfFile.absolutePath}")
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        Toast.makeText(context, "Saved to ${state.fileName}", Toast.LENGTH_SHORT).show()
                        viewModel.resetToCamera()
                    }) {
                        Text("Done")
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = { viewModel.resetToCamera() }) {
                        Text("Scan New Doc")
                    }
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
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = "Error",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = state.message)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { viewModel.switchToCamera() }) {
                        Text("Back to Camera")
                    }
                }
            }
        }
    }
}
