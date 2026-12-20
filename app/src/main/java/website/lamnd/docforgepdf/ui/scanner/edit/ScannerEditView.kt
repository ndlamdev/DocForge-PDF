package website.lamnd.docforgepdf.ui.scanner.edit

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.unit.dp
import website.lamnd.docforgepdf.core.image.ImageFilterType
import website.lamnd.docforgepdf.core.image.QuadPoints
import website.lamnd.docforgepdf.core.pdf.PdfExportOptions
import website.lamnd.docforgepdf.core.pdf.PdfMargin
import website.lamnd.docforgepdf.core.pdf.PdfOrientation
import website.lamnd.docforgepdf.core.pdf.PdfPageSize
import website.lamnd.docforgepdf.ui.scanner.ScannedPage
import website.lamnd.docforgepdf.ui.scanner.crop.QuadCropView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerEditView(
    pages: List<ScannedPage>,
    selectedPageIndex: Int,
    isExporting: Boolean,
    exportMessage: String?,
    onSelectPage: (Int) -> Unit,
    onUpdateQuad: (Int, QuadPoints) -> Unit,
    onUpdateFilter: (Int, ImageFilterType) -> Unit,
    onRotatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onAddMorePages: () -> Unit,
    onBackToCamera: () -> Unit,
    onExportPdf: (String, PdfExportOptions) -> Unit
) {
    if (pages.isEmpty()) return

    val currentPage = pages[selectedPageIndex.coerceIn(pages.indices)]
    var isCropMode by remember { mutableStateOf(true) }
    var showExportDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Page ${selectedPageIndex + 1} of ${pages.size}",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackToCamera) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { isCropMode = !isCropMode }) {
                        Icon(
                            imageVector = if (isCropMode) Icons.Rounded.Visibility else Icons.Rounded.Crop,
                            contentDescription = if (isCropMode) "Preview" else "Crop"
                        )
                    }
                    Button(
                        onClick = { showExportDialog = true },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export PDF")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF121212))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (isCropMode) {
                        QuadCropView(
                            bitmap = currentPage.originalBitmap,
                            quadPoints = currentPage.quadPoints,
                            onQuadPointsChanged = { newQuad ->
                                onUpdateQuad(selectedPageIndex, newQuad)
                            }
                        )
                    } else {
                        val processedBitmap = remember(currentPage) {
                            currentPage.getProcessedBitmap()
                        }
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = processedBitmap.asImageBitmap(),
                                contentDescription = "Processed Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    if (isExporting) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.7f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = exportMessage ?: "Exporting PDF...",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        onUpdateQuad(selectedPageIndex, QuadPoints.default())
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset Crop"
                        )
                    }
                    IconButton(onClick = {
                        onUpdateQuad(
                            selectedPageIndex,
                            QuadPoints(
                                topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                                topRight = androidx.compose.ui.geometry.Offset(1f, 0f),
                                bottomRight = androidx.compose.ui.geometry.Offset(1f, 1f),
                                bottomLeft = androidx.compose.ui.geometry.Offset(0f, 1f)
                            )
                        )
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.AspectRatio,
                            contentDescription = "Full Image"
                        )
                    }
                    IconButton(onClick = { onRotatePage(selectedPageIndex) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                            contentDescription = "Rotate"
                        )
                    }
                    IconButton(onClick = onAddMorePages) {
                        Icon(
                            imageVector = Icons.Rounded.AddAPhoto,
                            contentDescription = "Add Page"
                        )
                    }
                    IconButton(onClick = { onDeletePage(selectedPageIndex) }) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete Page",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Text(
                            text = "Filter Mode",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                        )
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(ImageFilterType.entries.size) { index ->
                                val filter = ImageFilterType.entries[index]
                                val selected = currentPage.filterType == filter
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdateFilter(selectedPageIndex, filter) },
                                    label = { Text(filter.displayName) },
                                    leadingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.FilterBAndW,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(pages) { index, page ->
                            val isSelected = index == selectedPageIndex
                            Box(
                                modifier = Modifier
                                    .size(width = 54.dp, height = 72.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { onSelectPage(index) }
                            ) {
                                val thumbBitmap = remember(page) {
                                    page.getProcessedBitmap()
                                }
                                Image(
                                    bitmap = thumbBitmap.asImageBitmap(),
                                    contentDescription = "Page ${index + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(
                                                alpha = 0.6f
                                            ),
                                            RoundedCornerShape(topStart = 4.dp)
                                        )
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        ExportPdfDialog(
            defaultName = "Scanned_Document",
            pageCount = pages.size,
            onDismiss = { showExportDialog = false },
            onConfirm = { fileName, options ->
                showExportDialog = false
                onExportPdf(fileName, options)
            }
        )
    }
}

@Composable
private fun ExportPdfDialog(
    defaultName: String,
    pageCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (String, PdfExportOptions) -> Unit
) {
    var fileName by remember { mutableStateOf(defaultName) }
    var selectedPageSize by remember { mutableStateOf(PdfPageSize.A4) }
    var selectedOrientation by remember { mutableStateOf(PdfOrientation.AUTO) }
    val selectedMargin by remember { mutableStateOf(PdfMargin.NONE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export $pageCount Pages to PDF") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("PDF File Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Page Size",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                PdfPageSize.entries.forEach { size ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedPageSize = size }
                    ) {
                        RadioButton(
                            selected = (selectedPageSize == size),
                            onClick = { selectedPageSize = size }
                        )
                        Text(text = size.displayName, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Page Orientation",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    PdfOrientation.entries.forEach { orient ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { selectedOrientation = orient }
                        ) {
                            RadioButton(
                                selected = (selectedOrientation == orient),
                                onClick = { selectedOrientation = orient }
                            )
                            Text(
                                text = orient.displayName,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        fileName,
                        PdfExportOptions(
                            pageSize = selectedPageSize,
                            orientation = selectedOrientation,
                            margin = selectedMargin
                        )
                    )
                }
            ) {
                Text("Export PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
