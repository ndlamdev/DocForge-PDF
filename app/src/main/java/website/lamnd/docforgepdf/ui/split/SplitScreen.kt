package website.lamnd.docforgepdf.ui.split

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.core.ui.theme.gridColumnsForFontScale
import website.lamnd.docforgepdf.core.ui.theme.isLargeFontScale
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.component.LazyPdfPageImage
import website.lamnd.docforgepdf.ui.common.dialog.AppExportingProgressDialog
import website.lamnd.docforgepdf.ui.common.dialog.DialogActionFlow
import website.lamnd.docforgepdf.ui.help.InputNameFileDialog
import website.lamnd.docforgepdf.ui.merge.formatFileSize
import website.lamnd.docforgepdf.ui.merge.openFolder
import website.lamnd.docforgepdf.ui.share.ProjectShareViewModel
import website.lamnd.docforgepdf.ui.share.ShareProjectProgressDialog
import website.lamnd.docforgepdf.ui.share.ShareUiEvent
import website.lamnd.docforgepdf.ui.share.ShareUiState

private val partColors = listOf(
    Color(0xFF3F51B5), // Indigo
    Color(0xFF009688), // Teal
    Color(0xFFFF9800), // Orange
    Color(0xFFE91E63), // Pink
    Color(0xFF9C27B0), // Purple
    Color(0xFF4CAF50), // Green
    Color(0xFF00BCD4), // Cyan
    Color(0xFFFF5722)  // Deep Orange
)

@Composable
fun SplitScreen(
    shareViewModel: ProjectShareViewModel = viewModel(),
    splitViewModel: SplitViewModel = viewModel(),
    onBack: () -> Unit = {},
    onOpenDrawer: () -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by splitViewModel.uiState.collectAsStateWithLifecycle()
    val exportState by splitViewModel.exportState.collectAsStateWithLifecycle()

    val scrollState = rememberScrollState()
    var showNameDialog by remember { mutableStateOf(false) }

    val shareState by shareViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        shareViewModel.events.collect { event ->
            when (event) {
                is ShareUiEvent.ShowToast -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            splitViewModel.load(context, it)
        }
    }

    InputNameFileDialog(
        show = showNameDialog && uiState is SplitUiState.FileLoaded,
        title = "Tách PDF",
        initName = (uiState as? SplitUiState.FileLoaded)?.originalFileName ?: "",
        textConfirmButton = "Bắt đầu tách",
        onConfirm = { outputName ->
            showNameDialog = false
            splitViewModel.exportPdf(outputName)
        },
        onClose = { showNameDialog = false }
    )

    AppExportingProgressDialog(
        show = exportState is SplitExportState.Split,
        title = "Đang tách PDF...",
        message = "Đang chia tách tài liệu PDF. Vui lòng đợi..."
    )

    // Share Project Progress Dialog
    (shareState as? ShareUiState.Compressing)?.let { compressingState ->
        ShareProjectProgressDialog(
            progress = compressingState.progress,
            currentFileName = compressingState.currentFileName,
            onCancel = {
                shareViewModel.cancelCompression(context)
            }
        )
    }

    (exportState as? SplitExportState.ExportSuccess)?.let { state ->
        AlertDialog(
            onDismissRequest = { splitViewModel.clear() },
            title = {
                Text(
                    "Quá trình chia tách đã hoàn tất thành công! 🎉",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("Thư mục đích:")
                    Text(
                        text = state.folderOutput.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "Các phần đã tách được tạo ra (${state.files.size} tệp):",
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    state.files.forEach { file ->
                        Text(
                            text = "• ${file.name} (${formatFileSize(file.length())})",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                DialogActionFlow {
                    OutlinedButton(onClick = { splitViewModel.clear() }) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Hoàn thành", maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = {
                            shareViewModel.shareFolder(context, state.folderOutput.name)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Chia sẻ", maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = {
                            openFolder(context, state.folderOutput)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Mở phần", maxLines = 1, softWrap = false)
                    }
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                        Text(
                            text = "Tách tài liệu PDF",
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
                    (uiState as? SplitUiState.FileLoaded)?.let {
                        IconButton(onClick = { filePicker.launch("application/pdf") }) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = "Change PDF"
                            )
                        }
                    }
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Menu"
                        )
                    }
                }
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val state = uiState) {
                is SplitUiState.Idle -> {
                    AppEmptyState(
                        icon = Icons.AutoMirrored.Rounded.CallSplit,
                        title = "Chọn một file PDF để tách",
                        description = "Chọn một tệp PDF để xem tất cả các trang dưới dạng lưới và trực quan thiết lập các điểm tách chia trang.",
                        buttonText = "Mở tệp PDF",
                        onButtonClick = { filePicker.launch("application/pdf") },
                        containerColor = FeatureTheme.Split.containerColor(),
                        onContainerColor = FeatureTheme.Split.onContainerColor(),
                        buttonColor = FeatureTheme.Split.primary
                    )
                }

                is SplitUiState.LoadingFile -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Tạo hình thu nhỏ của trang...")
                        }
                    }
                }

                is SplitUiState.FileLoaded -> {
                    val largeFont = isLargeFontScale()
                    val gridColumns = gridColumnsForFontScale(LocalDensity.current.fontScale)
                    // Header bar showing file info and execute split button
                    Surface(
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            if (largeFont) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = state.originalFileName.ifBlank {
                                            state.selectedFile.name ?: "Tài liệu PDF"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${state.totalPages} trang • ${state.cutAfterPages.size + 1} phần đầu ra",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { showNameDialog = true },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCut,
                                            contentDescription = null
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Tách (${state.cutAfterPages.size + 1})",
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.originalFileName.ifBlank {
                                                state.selectedFile.name ?: "Tài liệu PDF"
                                            },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${state.totalPages} trang • ${state.cutAfterPages.size + 1} phần đầu ra",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Button(
                                        onClick = {
                                            showNameDialog = true
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCut,
                                            contentDescription = null
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Tách (${state.cutAfterPages.size + 1})",
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Preset Cut Chips
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(scrollState),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = state.cutMode == CutMode.NOT_CUT,
                                    onClick = { splitViewModel.clearSettingCut() },
                                    label = { Text("Không tách", maxLines = 1, softWrap = false) }
                                )
                                FilterChip(
                                    selected = state.cutMode == CutMode.CUT_EVERY_PAGE,
                                    onClick = {
                                        // Cut every page
                                        splitViewModel.settingCutEveryPage()
                                    },
                                    label = { Text("Tách từng trang", maxLines = 1, softWrap = false) }
                                )
                                FilterChip(
                                    selected = state.cutMode == CutMode.CUT_EVERY_TWO_PAGE,
                                    onClick = {
                                        // Cut every 2 pages
                                        splitViewModel.settingCutEveryTwoPage()
                                    },
                                    label = { Text("Mỗi 2 trang", maxLines = 1, softWrap = false) }
                                )
                                if (state.totalPages >= 2) {
                                    FilterChip(
                                        selected = state.cutMode == CutMode.CUT_HALF,
                                        onClick = {
                                            // Cut in half
                                            splitViewModel.settingCutHalf()
                                        },
                                        label = { Text("Chia làm đôi", maxLines = 1, softWrap = false) }
                                    )
                                }
                            }
                        }
                    }

                    // Grid View of PDF Pages with Cut Points
                    val pagePartMapping = remember(state.cutAfterPages, state.totalPages) {
                        calculatePartMapping(state.totalPages, state.cutAfterPages)
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(count = state.totalPages, key = { it }) { pageIndex ->
                            val partIndex = pagePartMapping[pageIndex] ?: 0
                            val color = partColors[partIndex % partColors.size]
                            val isCutAfter = state.cutAfterPages.contains(pageIndex)

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // Page Thumbnail Card
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(2.dp, color),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        // Part badge header
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = color,
                                                    contentColor = Color.White
                                                ) {
                                                    Text(
                                                        text = "Phần ${partIndex + 1}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.padding(
                                                            horizontal = 8.dp,
                                                            vertical = 2.dp
                                                        )
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(4.dp))

                                            Text(
                                                text = "Trang ${pageIndex + 1}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(6.dp))

                                        // Thumbnail display
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(140.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.White),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            LazyPdfPageImage(
                                                sessionId = state.sessionId,
                                                pageIndex = pageIndex,
                                                targetWidthPx = 300,
                                                contentDescription = "Trang ${pageIndex + 1}",
                                                getCachedBitmap = splitViewModel::getCachedThumbnail,
                                                loadBitmap = splitViewModel::loadThumbnail,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }

                                // Cut-Point Divider Button between this page and the next page
                                if (pageIndex < state.totalPages - 1) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = if (isCutAfter) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isCutAfter) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (isCutAfter) {
                                                    splitViewModel.removeCutAfter(pageIndex)
                                                } else {
                                                    splitViewModel.settingCutAfter(pageIndex)
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(
                                                vertical = 6.dp,
                                                horizontal = 12.dp
                                            ),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCut,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = if (isCutAfter) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                                Text(
                                                    text = if (isCutAfter) "ĐIỂM TÁCH\n(Phần ${partIndex + 1} | Phần ${partIndex + 2})" else "+ Thêm điểm tách",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (isCutAfter) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is SplitUiState.Error -> {
                    LaunchedEffect(state) {
                        Toast.makeText(context, state.message, Toast.LENGTH_LONG).show()
                    }
                }
            }

        }
    }
}

private fun calculatePartMapping(totalPages: Int, cutAfterPages: Set<Int>): Map<Int, Int> {
    val mapping = mutableMapOf<Int, Int>()
    var currentPart = 0
    for (page in 0 until totalPages) {
        mapping[page] = currentPart
        if (cutAfterPages.contains(page)) {
            currentPart++
        }
    }
    return mapping
}
