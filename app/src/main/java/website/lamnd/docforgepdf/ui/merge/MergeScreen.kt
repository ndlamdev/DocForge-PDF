package website.lamnd.docforgepdf.ui.merge

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import website.lamnd.docforgepdf.core.pdf.MergeFileInfo
import website.lamnd.docforgepdf.core.share.ProjectShareEngine
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.core.ui.theme.gridColumnsForFontScale
import website.lamnd.docforgepdf.core.ui.theme.isLargeFontScale
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.dialog.AppErrorDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportSuccessDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportingProgressDialog
import website.lamnd.docforgepdf.ui.help.InputNameFileDialog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

enum class ViewMode { LIST, GRID }
enum class SortOption(val label: String) {
    NAME_ASC("Name (A-Z)"),
    NAME_DESC("Name (Z-A)"),
    DATE_DESC("Date (Newest)"),
    DATE_ASC("Date (Oldest)"),
    SIZE_DESC("Size (Largest)"),
    SIZE_ASC("Size (Smallest)")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeScreen(
    viewModel: MergeViewModel = viewModel(),
    onBack: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onOpenReader: (Uri) -> Unit = {}
) {
    val context = LocalContext.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    var showSortMenu by remember { mutableStateOf(false) }
    var selectedInfoFile by remember { mutableStateOf<MergeFileInfo?>(null) }
    var showNameDialog by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.addFiles(context, uris)
        }
    }

    InputNameFileDialog(
        show = showNameDialog,
        title = "Gộp PDF",
        textConfirmButton = "Bắt đầu gộp",
        onConfirm = { outputName ->
            showNameDialog = false
            viewModel.mergePdfs(outputName)
        },
        onClose = { showNameDialog = false }
    )

    when (val state = exportState) {
        is MergeExportState.Idle -> {}
        is MergeExportState.Merging -> {
            AppExportingProgressDialog(
                show = true,
                title = "Đang hợp nhất các tệp PDF...",
                message = "Đang kết hợp các tài liệu PDF. Vui lòng đợi..."
            )
        }

        is MergeExportState.ExportSuccess -> {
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

        is MergeExportState.Error -> {
            AppErrorDialog(
                show = true,
                title = "Lỗi xuất tệp!",
                description = state.message,
                onBackToMenu = onBack,
                onClose = { viewModel.clearExportState() }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                        Text(
                            text = "Gộp PDF",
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
                    IconButton(onClick = { viewModel.toggleViewMode() }) {
                        val currentMode =
                            (uiState as? MergeUiState.FilesLoaded)?.viewMode ?: ViewMode.LIST
                        Icon(
                            imageVector = if (currentMode == ViewMode.LIST) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                            contentDescription = "Toggle View Mode"
                        )
                    }

                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Sort"
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        showSortMenu = false
                                        viewModel.sortFiles(option)
                                    }
                                )
                            }
                        }
                    }

                    if (uiState is MergeUiState.FilesLoaded) {
                        IconButton(onClick = { viewModel.clear() }) {
                            Icon(
                                imageVector = Icons.Rounded.ClearAll,
                                contentDescription = "Clear All"
                            )
                        }
                    }

                    IconButton(onClick = onOpenDrawer) {
                        Icon(imageVector = Icons.Rounded.Menu, contentDescription = "Menu")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { filePicker.launch("application/pdf") },
                containerColor = FeatureTheme.Merge.primary,
                contentColor = Color.White
            ) {
                Icon(imageVector = Icons.Rounded.Add, contentDescription = "Add Files")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val state = uiState) {
                is MergeUiState.Idle -> {
                    AppEmptyState(
                        icon = Icons.Rounded.Merge,
                        title = "Chưa chọn tệp PDF nào",
                        description = "Chọn từ 2 tài liệu PDF trở lên để hợp nhất thành một tệp duy nhất.",
                        buttonText = "Chọn các tệp PDF",
                        onButtonClick = { filePicker.launch("application/pdf") },
                        containerColor = FeatureTheme.Merge.containerColor(),
                        onContainerColor = FeatureTheme.Merge.onContainerColor(),
                        buttonColor = FeatureTheme.Merge.primary
                    )
                }

                is MergeUiState.LoadingFiles -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Đang xử lý các tệp đã chọn...")
                        }
                    }
                }

                is MergeUiState.FilesLoaded -> {
                    val largeFont = isLargeFontScale()
                    val gridColumns = gridColumnsForFontScale(LocalDensity.current.fontScale)
                    Surface(
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (largeFont) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${state.files.size} tệp (tổng cộng ${state.files.sumOf { it.pageCount }} trang)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )

                                Button(
                                    enabled = state.files.size >= 2,
                                    onClick = { showNameDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(imageVector = Icons.Rounded.Merge, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Gộp (${state.files.size})", maxLines = 1, softWrap = false)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${state.files.size} tệp (tổng cộng ${state.files.sumOf { it.pageCount }} trang)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                Button(
                                    enabled = state.files.size >= 2,
                                    onClick = { showNameDialog = true }
                                ) {
                                    Icon(imageVector = Icons.Rounded.Merge, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Gộp (${state.files.size})", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    if (state.viewMode == ViewMode.LIST) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(
                                items = state.files,
                                key = { _, item -> item.id }
                            ) { index, item ->
                                MergeListItemCard(
                                    index = index,
                                    totalCount = state.files.size,
                                    item = item,
                                    onMoveUp = { viewModel.moveUp(index) },
                                    onMoveDown = { viewModel.moveDown(index) },
                                    onDelete = { viewModel.removeFile(index) },
                                    onInfo = { selectedInfoFile = item }
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridColumns),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(
                                items = state.files,
                                key = { _, item -> item.id }
                            ) { index, item ->
                                MergeGridItemCard(
                                    index = index,
                                    item = item,
                                    onDelete = { viewModel.removeFile(index) },
                                    onInfo = { selectedInfoFile = item }
                                )
                            }
                        }
                    }
                }
            }
        }

        selectedInfoFile?.let { item ->
            ModalBottomSheet(
                onDismissRequest = { selectedInfoFile = null },
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
                )
            ) {
                FileInfoBottomSheet(item = item, onClose = { selectedInfoFile = null })
            }
        }
    }
}

@Composable
private fun MergeListItemCard(
    index: Int,
    totalCount: Int,
    item: MergeFileInfo,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.defaultMinSize(minWidth = 32.dp, minHeight = 32.dp)
            ) {
                ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                    Box(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            if (item.thumbnailBitmap != null) {
                Image(
                    bitmap = item.thumbnailBitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(8.dp)
                        ),
                    contentScale = ContentScale.Crop
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(imageVector = Icons.Rounded.Description, contentDescription = null)
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${item.pageCount} trang • ${formatFileSize(item.fileSize)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column {
                if (index > 0) {
                    IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "Move Up"
                        )
                    }
                }
                if (index < totalCount - 1) {
                    IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "Move Down"
                        )
                    }
                }
            }

            IconButton(onClick = onInfo) {
                Icon(imageVector = Icons.Rounded.Info, contentDescription = "Info")
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Delete",
                    tint = Color.Red
                )
            }
        }
    }
}

@Composable
private fun MergeGridItemCard(
    index: Int,
    item: MergeFileInfo,
    onDelete: () -> Unit,
    onInfo: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
                ) {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                        Box(
                            modifier = Modifier.padding(horizontal = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Row {
                    IconButton(onClick = onInfo, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Info",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Delete",
                            tint = Color.Red,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                if (item.thumbnailBitmap != null) {
                    Image(
                        bitmap = item.thumbnailBitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${item.pageCount} trang • ${formatFileSize(item.fileSize)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FileInfoBottomSheet(
    item: MergeFileInfo,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Thông tin chi tiết file",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (item.thumbnailBitmap != null) {
            Image(
                bitmap = item.thumbnailBitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .height(160.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(12.dp)
                    ),
                contentScale = ContentScale.Fit
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailRow(label = "Tên đầy đủ", value = item.displayName)
                DetailRow(label = "Tổng số trang", value = "${item.pageCount} trang")
                DetailRow(label = "Kích thước file", value = formatFileSize(item.fileSize))
                DetailRow(
                    label = "Thay đổi cuối",
                    value = SimpleDateFormat(
                        "dd/MM/yyyy HH:mm:ss",
                        LocalLocale.current.platformLocale
                    ).format(Date(item.lastModified))
                )
                DetailRow(label = "Vị trí file", value = item.file.absolutePath)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Close")
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt()
    return String.format(
        Locale.getDefault(),
        "%.2f %s",
        bytes / 1024.0.pow(digitGroups.toDouble()),
        units[digitGroups]
    )
}

fun openPdfFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Mở tệp PDF đã hợp nhất"))
    } catch (e: Exception) {
        Toast.makeText(context, "Không thể mở tệp: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

fun openFolder(context: Context, folder: File) {
    if (!folder.exists() || !folder.isDirectory) {
        return
    }

    val relativePath = Environment
        .getExternalStorageDirectory()
        .toURI()
        .relativize(folder.toURI())
        .path
        .trimEnd('/')

    val documentId = "primary:$relativePath"

    val uri = DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents",
        documentId
    )

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(
            uri,
            DocumentsContract.Document.MIME_TYPE_DIR
        )
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(
            context,
            "Không có ứng dụng hỗ trợ mở thư mục: ${e.message}",
            Toast.LENGTH_SHORT
        ).show()
    }
}
