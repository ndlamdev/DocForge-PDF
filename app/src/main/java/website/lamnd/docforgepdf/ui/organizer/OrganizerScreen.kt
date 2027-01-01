package website.lamnd.docforgepdf.ui.organizer

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells.Adaptive
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import website.lamnd.docforgepdf.core.share.ProjectShareEngine
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.component.LazyPdfPageImage
import website.lamnd.docforgepdf.ui.common.dialog.AppErrorDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportSuccessDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportingProgressDialog
import website.lamnd.docforgepdf.ui.help.InputNameFileDialog

@Composable
fun OrganizerScreen(
    organizerViewModel: OrganizerViewModel = viewModel(),
    onBack: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onOpenReader: (Uri) -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by organizerViewModel.uiState.collectAsStateWithLifecycle()
    val exportPdfState by organizerViewModel.exportState.collectAsStateWithLifecycle()
    var showNameDialog by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            organizerViewModel.loadFile(context, it)
        }
    }

    InputNameFileDialog(
        show = showNameDialog,
        title = "Xuất tệp PDF",
        onConfirm = { outputName ->
            showNameDialog = false
            organizerViewModel.save(outputName)
        },
        onClose = { showNameDialog = false }
    )

    when (val state = exportPdfState) {
        is OrganizerExportState.Idle -> {}
        is OrganizerExportState.ExportSuccess -> {
            AppExportSuccessDialog(
                show = true,
                pdfFile = state.pdfFile,
                fileName = state.fileName,
                pageCount = state.pageCount,
                fileSize = state.fileSize,
                onShare = { ProjectShareEngine.sharePdfFile(context, state.pdfFile) },
                openFile = {
                    val fileUri = Uri.fromFile(state.pdfFile)
                    organizerViewModel.clear()
                    onOpenReader(fileUri)
                },
                onDone = { organizerViewModel.clear() },
                onDismiss = { organizerViewModel.clear() }
            )
        }

        is OrganizerExportState.PdfExporting -> {
            AppExportingProgressDialog(
                show = true,
                title = "Đang xuất tệp PDF...",
                message = "Đang xuất tài liệu PDF. Vui lòng đợi..."
            )
        }

        is OrganizerExportState.Error -> {
            AppErrorDialog(
                show = true,
                title = "Lỗi xuất tệp!",
                description = state.message,
                onBackToMenu = onBack,
                onClose = { organizerViewModel.clearExport() }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                        Text(
                            text = "Q/L trang PDF",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { filePicker.launch("application/pdf") }) {
                        Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = "Mở PDF")
                    }
                    (uiState as? OrganizerUiState.PdfLoaded)?.let {
                        IconButton(onClick = {
                            showNameDialog = true
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = "Lưu PDF",
                                tint = FeatureTheme.Organizer.primary
                            )
                        }
                    }
                    IconButton(onClick = onOpenDrawer) {
                        Icon(imageVector = Icons.Rounded.Menu, contentDescription = "Menu")
                    }
                }
            )
        },
    ) { innerPadding ->
        when (val state = uiState) {
            is OrganizerUiState.Idle -> {
                AppEmptyState(
                    icon = Icons.Rounded.Folder,
                    title = "Chưa chọn file PDF nào",
                    description = "Chọn file PDF để xem lưới trang, xoay góc hoặc xóa bớt trang",
                    buttonText = "Chọn tệp PDF",
                    onButtonClick = { filePicker.launch("application/pdf") },
                    modifier = Modifier.padding(innerPadding)
                )
            }

            is OrganizerUiState.PdfLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(
                            "Tạo hình thu nhỏ của trang...",
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }
                }
            }

            is OrganizerUiState.PdfLoaded -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tệp: ${state.originalFileName} (${state.pages.size} trang)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = FeatureTheme.Organizer.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    LazyVerticalGrid(
                        columns = Adaptive(minSize = 130.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = state.pages,
                            key = { _, page -> page.id }
                        ) { index, page ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    LazyPdfPageImage(
                                        sessionId = state.sessionId,
                                        pageIndex = page.originalPageIndex,
                                        targetWidthPx = 300,
                                        contentDescription = "Trang ${index + 1}",
                                        getCachedBitmap = organizerViewModel::getCachedThumbnail,
                                        loadBitmap = organizerViewModel::loadThumbnail,
                                        contentScale = ContentScale.Fit,
                                        rotationDegrees = page.rotationDegrees,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                                            Text(
                                                text = "${index + 1}",
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    organizerViewModel.rotationDegrees(index)
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                                                    contentDescription = "Xoay",
                                                    tint = Color.White
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    organizerViewModel.removePage(index)
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = "Xóa",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is OrganizerUiState.Error -> {
                LaunchedEffect(state) {
                    Toast.makeText(context, state.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
