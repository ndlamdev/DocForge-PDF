package website.lamnd.docforgepdf.ui.editor

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import website.lamnd.docforgepdf.core.pdf.editor.NormalizedPoint
import website.lamnd.docforgepdf.core.pdf.editor.PdfAnnotation
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.dialog.AppConfirmDeleteDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppErrorDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportSuccessDialog
import website.lamnd.docforgepdf.ui.merge.openPdfFile

@Composable
fun EditorScreen(
    initialUri: Uri? = null,
    onBack: (() -> Unit)? = null,
    onOpenDrawer: () -> Unit = {},
    onOpenReader: ((Uri) -> Unit)? = null,
    viewModel: EditorViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showPageStrip by remember { mutableStateOf(false) }
    var showSignaturePad by remember { mutableStateOf(false) }
    var showStampPicker by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showClearPageConfirm by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }

    var showTextSheet by remember { mutableStateOf(false) }
    var editingTextAnnotation by remember { mutableStateOf<PdfAnnotation.Text?>(null) }
    var pendingTextAnchor by remember { mutableStateOf(NormalizedPoint(0.2f, 0.2f)) }

    var lastLoadedUri by remember { mutableStateOf<Uri?>(null) }
    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastLoadedUri) {
            lastLoadedUri = initialUri
            viewModel.loadPdf(initialUri)
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.loadPdf(it) }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.insertImageFromUri(it) }
    }

    val requestBack: () -> Unit = {
        if (uiState.hasUnsavedChanges) {
            showExitConfirm = true
        } else {
            onBack?.invoke()
        }
    }

    BackHandler(enabled = uiState.hasUnsavedChanges && onBack != null) {
        showExitConfirm = true
    }

    // Keep ExportPdfDialog open while exporting, then switch to house AppExportSuccessDialog.
    LaunchedEffect(exportState) {
        if (exportState is EditorExportState.Success) {
            showExportDialog = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                        if (uiState.sourceFile != null) {
                            Column {
                                Text(
                                    text = uiState.originalFileName.ifBlank { "Chỉnh sửa PDF" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = FeatureTheme.Editor.containerColor(),
                                    modifier = Modifier.clickable { showPageStrip = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Trang ${uiState.currentPageIndex + 1} / ${uiState.totalPages}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = FeatureTheme.Editor.onContainerColor(),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Chọn trang",
                                            modifier = Modifier.size(14.dp),
                                            tint = FeatureTheme.Editor.onContainerColor()
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Chỉnh sửa PDF",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = requestBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                        }
                    }
                },
                actions = {
                    if (uiState.sourceFile != null) {
                        IconButton(enabled = uiState.canUndo, onClick = viewModel::undo) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Hoàn tác")
                        }
                        IconButton(enabled = uiState.canRedo, onClick = viewModel::redo) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Làm lại")
                        }
                        IconButton(onClick = { showExportDialog = true }) {
                            Icon(
                                Icons.Rounded.Save,
                                contentDescription = "Xuất PDF",
                                tint = FeatureTheme.Editor.primary
                            )
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Thêm tùy chọn")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Mở tệp PDF khác") },
                                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        pdfPicker.launch("application/pdf")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Xóa sạch trang này") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.DeleteSweep,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        showClearPageConfirm = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Menu chính") },
                                    leadingIcon = { Icon(Icons.Rounded.Menu, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenDrawer()
                                    }
                                )
                            }
                        }
                    } else {
                        IconButton(onClick = { pdfPicker.launch("application/pdf") }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Mở tệp PDF")
                        }
                        IconButton(onClick = onOpenDrawer) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Menu")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isLoadingDocument -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = FeatureTheme.Editor.primary)
                        Spacer(modifier = Modifier.size(12.dp))
                        Text("Đang nạp tài liệu PDF...", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                uiState.sourceFile == null -> {
                    AppEmptyState(
                        icon = Icons.Rounded.Edit,
                        title = "Trình chỉnh sửa PDF chuyên nghiệp",
                        description = "Vẽ tự do mượt mà, tô dạ quang, thêm hình khối/mũi tên, chèn chữ tiếng Việt, tẩy thông minh, ký tên, đóng dấu mộc, che mật và xuất PDF chuẩn xác.",
                        buttonText = "Mở tệp PDF",
                        onButtonClick = { pdfPicker.launch("application/pdf") },
                        containerColor = FeatureTheme.Editor.containerColor(),
                        onContainerColor = FeatureTheme.Editor.onContainerColor(),
                        buttonColor = FeatureTheme.Editor.primary
                    )
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        EditorCanvasViewport(
                            uiState = uiState,
                            onAddAnnotation = { viewModel.addAnnotation(it) },
                            onRequestNewText = { anchor ->
                                editingTextAnnotation = null
                                pendingTextAnchor = anchor
                                showTextSheet = true
                            },
                            onRequestEditText = { existing ->
                                editingTextAnnotation = existing
                                pendingTextAnchor = existing.bounds.let { NormalizedPoint(it.left, it.top) }
                                showTextSheet = true
                            },
                            onSelectAt = viewModel::selectAnnotationAt,
                            onBeginTransform = viewModel::beginSelectionTransform,
                            onUpdateSelectedLive = viewModel::updateSelectedAnnotationLive,
                            onCommitTransform = viewModel::commitSelectionTransform,
                            onBeginEraser = viewModel::beginEraserStroke,
                            onEraseSegmentLive = viewModel::eraseSegmentLive,
                            onCommitEraser = viewModel::commitEraserStroke,
                            onCancelEraser = viewModel::cancelEraserStroke,
                            onDeleteSelected = viewModel::deleteSelectedAnnotation,
                            onDuplicateSelected = viewModel::duplicateSelectedAnnotation,
                            onBringToFront = viewModel::bringSelectedToFront,
                            onSendToBack = viewModel::sendSelectedToBack,
                            onZoomChanged = viewModel::requestZoomRender,
                            onPrevPage = viewModel::previousPage,
                            onNextPage = viewModel::nextPage,
                            modifier = Modifier.weight(1f)
                        )

                        EditorToolDock(
                            uiState = uiState,
                            onSelectTool = viewModel::selectTool,
                            onSelectShape = viewModel::selectShapeType,
                            onColorChange = viewModel::setStrokeColor,
                            onFillColorChange = viewModel::setFillColor,
                            onStrokeWidthChange = viewModel::setStrokeWidthRatio,
                            onOpacityChange = viewModel::setOpacity,
                            onStrokeStyleChange = viewModel::setStrokeStyle,
                            onToggleHighlighterStraight = viewModel::toggleHighlighterStraightLine,
                            onEraserModeChange = viewModel::setEraserMode,
                            onEraserRadiusChange = viewModel::setEraserRadiusRatio,
                            onRequestClearPage = { showClearPageConfirm = true },
                            onToggleRedactionWhiteout = viewModel::toggleRedactionWhiteout,
                            onTextOptionsChange = viewModel::setTextOptions,
                            onOpenSignaturePad = { showSignaturePad = true },
                            onOpenStampPicker = { showStampPicker = true },
                            onOpenImagePicker = { imagePicker.launch("image/*") }
                        )
                    }
                }
            }
        }
    }

    // Modal sheets & dialogs
    if (showTextSheet) {
        TextAnnotationSheet(
            editingAnnotation = editingTextAnnotation,
            anchorPoint = pendingTextAnchor,
            defaultColorArgb = uiState.strokeColorArgb,
            defaultFontSizeRatio = uiState.textFontSizeRatio,
            defaultBgColorArgb = uiState.textBgColorArgb,
            defaultBold = uiState.textBold,
            defaultItalic = uiState.textItalic,
            defaultAlign = uiState.textAlign,
            onConfirm = { ann ->
                viewModel.updateTextAnnotation(ann)
                showTextSheet = false
            },
            onDismiss = { showTextSheet = false }
        )
    }

    if (showSignaturePad) {
        SignaturePadDialog(
            savedSignatures = uiState.savedSignatures,
            onSaveAndInsert = { name, strokes, aspect, color ->
                viewModel.saveAndInsertSignature(name, strokes, aspect, color)
                showSignaturePad = false
            },
            onInsertSaved = { sig ->
                viewModel.insertSignature(sig)
                showSignaturePad = false
            },
            onDeleteSaved = viewModel::deleteSavedSignature,
            onDismiss = { showSignaturePad = false }
        )
    }

    if (showStampPicker) {
        StampPickerSheet(
            onInsertStamp = { label, subLabel, color ->
                viewModel.insertStamp(label, subLabel, color)
                showStampPicker = false
            },
            onDismiss = { showStampPicker = false }
        )
    }

    if (showPageStrip) {
        PageStripSheet(
            totalPages = uiState.totalPages,
            currentPageIndex = uiState.currentPageIndex,
            sessionId = uiState.sessionId,
            getCachedThumbnail = viewModel::getCachedThumbnail,
            loadThumbnail = viewModel::loadThumbnail,
            annotationsByPage = uiState.annotationsByPage,
            onSelectPage = { idx ->
                viewModel.goToPage(idx)
                showPageStrip = false
            },
            onDismiss = { showPageStrip = false }
        )
    }

    if (showExportDialog) {
        ExportPdfDialog(
            defaultFileName = uiState.originalFileName,
            hasRedactions = uiState.hasAnyRedactions,
            exportState = exportState,
            onExport = viewModel::exportPdf,
            onDismiss = { showExportDialog = false }
        )
    }

    AppConfirmDeleteDialog(
        show = showClearPageConfirm,
        title = "Xóa sạch trang ${uiState.currentPageIndex + 1}?",
        message = "Toàn bộ nét vẽ, hình khối và chữ trên trang này sẽ bị xóa (vẫn có thể Hoàn tác bằng Undo).",
        onConfirm = {
            viewModel.clearCurrentPageAnnotations()
            showClearPageConfirm = false
        },
        onDismiss = { showClearPageConfirm = false }
    )

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Thoát khi chưa xuất tệp?", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn có chỉnh sửa chưa lưu. Nếu thoát ngay, các thay đổi sẽ bị mất.") },
            confirmButton = {
                Button(onClick = {
                    showExitConfirm = false
                    onBack?.invoke()
                }) { Text("Thoát") }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("Tiếp tục sửa") }
            }
        )
    }

    uiState.errorMessage?.let { msg ->
        AppErrorDialog(
            show = true,
            title = "Lỗi chỉnh sửa PDF",
            description = msg,
            onClose = viewModel::clearError,
            onBackToMenu = {
                viewModel.clearError()
                onBack?.invoke()
            }
        )
    }

    when (val ex = exportState) {
        is EditorExportState.Success -> {
            AppExportSuccessDialog(
                show = true,
                pdfFile = ex.pdfFile,
                fileName = ex.fileName,
                pageCount = ex.pageCount,
                fileSize = ex.fileSize,
                onShare = {
                    try {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", ex.pdfFile)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Chia sẻ tệp PDF"))
                    } catch (e: Exception) {
                        Toast.makeText(context, "Không thể chia sẻ: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                },
                openFile = {
                    val uri = runCatching {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", ex.pdfFile)
                    }.getOrNull()
                    if (uri != null && onOpenReader != null) {
                        viewModel.resetExportState()
                        onOpenReader(uri)
                    } else {
                        openPdfFile(context, ex.pdfFile)
                    }
                },
                onDone = viewModel::resetExportState,
                onDismiss = viewModel::resetExportState
            )
        }

        is EditorExportState.Error -> {
            AppErrorDialog(
                show = true,
                title = "Lỗi xuất PDF",
                description = ex.message,
                onClose = viewModel::resetExportState,
                onBackToMenu = {
                    viewModel.resetExportState()
                    onBack?.invoke()
                }
            )
        }

        else -> {}
    }
}
