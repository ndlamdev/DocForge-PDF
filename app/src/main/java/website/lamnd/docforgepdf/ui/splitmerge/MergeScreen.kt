package website.lamnd.docforgepdf.ui.splitmerge

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.MergeFileInfo
import website.lamnd.docforgepdf.core.pdf.PdfSplitMergeEngine
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var files by remember { mutableStateOf<List<MergeFileInfo>>(emptyList()) }
    var viewMode by remember { mutableStateOf(ViewMode.LIST) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedInfoFile by remember { mutableStateOf<MergeFileInfo?>(null) }
    var showNameDialog by remember { mutableStateOf(false) }
    var outputName by remember { mutableStateOf("") }
    var isMerging by remember { mutableStateOf(false) }
    var mergedResultFile by remember { mutableStateOf<File?>(null) }
    var isLoadingFiles by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isLoadingFiles = true
                val safManager = SafUriManager(context)
                val newItems = mutableListOf<MergeFileInfo>()
                uris.forEach { uri ->
                    val tempFile = safManager.copyUriToTempFile(uri, "merge_")
                    if (tempFile != null) {
                        val info = PdfSplitMergeEngine.getMergeFileInfo(context, tempFile)
                        val displayName = safManager.getDisplayName(uri)
                        newItems.add(info.copy(displayName = displayName))
                    }
                }
                files = files + newItems
                isLoadingFiles = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Merge PDFs", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewMode = if (viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST }) {
                        Icon(
                            imageVector = if (viewMode == ViewMode.LIST) Icons.Rounded.GridView else Icons.Rounded.ViewList,
                            contentDescription = "Toggle View Mode"
                        )
                    }

                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(imageVector = Icons.Rounded.Sort, contentDescription = "Sort")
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
                                        files = sortFileList(files, option)
                                    }
                                )
                            }
                        }
                    }

                    if (files.isNotEmpty()) {
                        IconButton(onClick = { files = emptyList() }) {
                            Icon(imageVector = Icons.Rounded.ClearAll, contentDescription = "Clear All")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { filePicker.launch("application/pdf") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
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
            if (isLoadingFiles) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Processing selected files...")
                    }
                }
            }

            if (files.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Merge,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No PDFs Selected",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Select 2 or more PDF documents to merge into a single file.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(onClick = { filePicker.launch("application/pdf") }) {
                            Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Select PDF Files")
                        }
                    }
                }
            } else {
                Surface(
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${files.size} files (${files.sumOf { it.pageCount }} pages total)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        Button(
                            enabled = files.size >= 2,
                            onClick = {
                                outputName = "Merged_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())}.pdf"
                                showNameDialog = true
                            }
                        ) {
                            Icon(imageVector = Icons.Rounded.Merge, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Merge (${files.size})")
                        }
                    }
                }

                if (viewMode == ViewMode.LIST) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(
                            items = files,
                            key = { _, item -> item.id }
                        ) { index, item ->
                            MergeListItemCard(
                                index = index,
                                totalCount = files.size,
                                item = item,
                                onMoveUp = {
                                    if (index > 0) {
                                        files = files.toMutableList().apply {
                                            val removed = removeAt(index)
                                            add(index - 1, removed)
                                        }
                                    }
                                },
                                onMoveDown = {
                                    if (index < files.size - 1) {
                                        files = files.toMutableList().apply {
                                            val removed = removeAt(index)
                                            add(index + 1, removed)
                                        }
                                    }
                                },
                                onDelete = {
                                    files = files.filter { it.id != item.id }
                                },
                                onInfo = {
                                    selectedInfoFile = item
                                }
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = files,
                            key = { _, item -> item.id }
                        ) { index, item ->
                            MergeGridItemCard(
                                index = index,
                                item = item,
                                onDelete = {
                                    files = files.filter { it.id != item.id }
                                },
                                onInfo = {
                                    selectedInfoFile = item
                                }
                            )
                        }
                    }
                }
            }
        }

        selectedInfoFile?.let { item ->
            ModalBottomSheet(
                onDismissRequest = { selectedInfoFile = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                FileInfoBottomSheet(item = item, onClose = { selectedInfoFile = null })
            }
        }

        if (showNameDialog) {
            AlertDialog(
                onDismissRequest = { showNameDialog = false },
                title = { Text("Merge PDFs", fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("Enter name for merged output PDF file:")
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = outputName,
                            onValueChange = { outputName = it },
                            singleLine = true,
                            label = { Text("Output Filename") }
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = outputName.isNotBlank(),
                        onClick = {
                            showNameDialog = false
                            scope.launch {
                                isMerging = true
                                val fileName = if (outputName.endsWith(".pdf", ignoreCase = true)) outputName else "$outputName.pdf"
                                val docForgeDir = getDocForgeOutputDir(context)
                                val outputFile = File(docForgeDir, fileName)
                                val success = PdfSplitMergeEngine.mergePdfs(files.map { it.file }, outputFile)
                                isMerging = false
                                if (success) {
                                    mergedResultFile = outputFile
                                } else {
                                    Toast.makeText(context, "Failed to merge PDF files", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Text("Start Merge")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showNameDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (isMerging) {
            AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                title = { Text("Merging PDFs...") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("Combining ${files.size} PDF documents. Please wait...")
                    }
                }
            )
        }

        mergedResultFile?.let { file ->
            AlertDialog(
                onDismissRequest = { mergedResultFile = null },
                title = { Text("Merge Completed Successfully! 🎉", fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("Your merged file has been saved to:")
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = file.absolutePath,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Size: ${formatFileSize(file.length())}")
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { openPdfFile(context, file) }) {
                            Icon(imageVector = Icons.Rounded.OpenInNew, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open")
                        }
                        OutlinedButton(onClick = { sharePdfFile(context, file) }) {
                            Icon(imageVector = Icons.Rounded.Share, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { mergedResultFile = null }) {
                        Text("Close")
                    }
                }
            )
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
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
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = "${index + 1}", fontWeight = FontWeight.Bold)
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
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${item.pageCount} pages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(text = "•", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = formatFileSize(item.fileSize),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column {
                if (index > 0) {
                    IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                        Icon(imageVector = Icons.Rounded.ArrowUpward, contentDescription = "Move Up")
                    }
                }
                if (index < totalCount - 1) {
                    IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
                        Icon(imageVector = Icons.Rounded.ArrowDownward, contentDescription = "Move Down")
                    }
                }
            }

            IconButton(onClick = onInfo) {
                Icon(imageVector = Icons.Rounded.Info, contentDescription = "Info")
            }

            IconButton(onClick = onDelete) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = "Delete", tint = Color.Red)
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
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
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(text = "${index + 1}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }

                Row {
                    IconButton(onClick = onInfo, modifier = Modifier.size(28.dp)) {
                        Icon(imageVector = Icons.Rounded.Info, contentDescription = "Info", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = "Delete", tint = Color.Red, modifier = Modifier.size(18.dp))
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
                text = "${item.pageCount} pages • ${formatFileSize(item.fileSize)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "File Details",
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
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Fit
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailRow(label = "Full Name", value = item.displayName)
                DetailRow(label = "Total Pages", value = "${item.pageCount} pages")
                DetailRow(label = "File Size", value = formatFileSize(item.fileSize))
                DetailRow(label = "Last Modified", value = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(item.lastModified)))
                DetailRow(label = "Local Path", value = item.file.absolutePath)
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

private fun sortFileList(list: List<MergeFileInfo>, option: SortOption): List<MergeFileInfo> {
    return when (option) {
        SortOption.NAME_ASC -> list.sortedBy { it.displayName.lowercase() }
        SortOption.NAME_DESC -> list.sortedByDescending { it.displayName.lowercase() }
        SortOption.DATE_DESC -> list.sortedByDescending { it.lastModified }
        SortOption.DATE_ASC -> list.sortedBy { it.lastModified }
        SortOption.SIZE_DESC -> list.sortedByDescending { it.fileSize }
        SortOption.SIZE_ASC -> list.sortedBy { it.fileSize }
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
    return String.format(Locale.getDefault(), "%.2f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}

fun getDocForgeOutputDir(context: Context): File {
    val externalDir = Environment.getExternalStorageDirectory()
    val appFolder = File(externalDir, "DocForgePDF")
    if (!appFolder.exists()) {
        appFolder.mkdirs()
    }
    return appFolder
}

fun openPdfFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open Merged PDF"))
    } catch (e: Exception) {
        Toast.makeText(context, "Could not open file: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

fun sharePdfFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Merged PDF"))
    } catch (e: Exception) {
        Toast.makeText(context, "Could not share file: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
