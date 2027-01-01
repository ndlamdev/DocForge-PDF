package website.lamnd.docforgepdf.ui.scanner.edit

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import website.lamnd.docforgepdf.core.image.EnhancementOptions
import website.lamnd.docforgepdf.core.image.ImageFilterType
import website.lamnd.docforgepdf.core.image.QuadPoints
import website.lamnd.docforgepdf.core.pdf.PdfExportOptions
import website.lamnd.docforgepdf.core.pdf.PdfMargin
import website.lamnd.docforgepdf.core.pdf.PdfOrientation
import website.lamnd.docforgepdf.core.pdf.PdfPageSize
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.ui.common.dialog.AppExportingProgressDialog
import website.lamnd.docforgepdf.ui.scanner.ScannedPage
import website.lamnd.docforgepdf.ui.scanner.crop.QuadCropView

@Composable
fun ScannerEditView(
    pages: List<ScannedPage>,
    selectedPageIndex: Int,
    previewBitmap: Bitmap?,
    thumbnails: Map<String, Bitmap>,
    isProcessingPreview: Boolean,
    isDetectingQuad: Boolean,
    isExporting: Boolean,
    exportMessage: String?,
    onSelectPage: (Int) -> Unit,
    onUpdateQuad: (Int, QuadPoints) -> Unit,
    onUpdateFilter: (Int, ImageFilterType) -> Unit,
    onUpdateEnhancementOptions: (Int, EnhancementOptions) -> Unit,
    onApplyFilterToAllPages: (ImageFilterType, EnhancementOptions) -> Unit,
    onRotatePage: (Int) -> Unit,
    onAutoDetectPage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onAddMorePages: () -> Unit,
    onBackToCamera: () -> Unit,
    onExportPdf: (String, PdfExportOptions) -> Unit
) {
    if (pages.isEmpty()) return

    val currentPage = pages[selectedPageIndex.coerceIn(pages.indices)]
    var isCropMode by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showAdjustPanel by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                        Text(
                            text = "Trang ${selectedPageIndex + 1} trên ${pages.size}",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
                    ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                        Button(
                            onClick = { showExportDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Xuất PDF", maxLines = 1, softWrap = false)
                        }
                    }
                },
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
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
                        val displayBitmap = previewBitmap ?: currentPage.originalBitmap
                        val imageBitmap = remember(displayBitmap) { displayBitmap.asImageBitmap() }
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Processed Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isProcessingPreview || isDetectingQuad) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    AppExportingProgressDialog(
                        show = isExporting,
                        title = "Đang xuất PDF...",
                        message = exportMessage ?: "Đang xuất tài liệu PDF. Vui lòng đợi..."
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                    IconButton(
                        onClick = { onAutoDetectPage(selectedPageIndex) },
                        enabled = !isDetectingQuad
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Tự nhận diện lại"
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Chế độ lọc",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (pages.size > 1) {
                                    TextButton(
                                        onClick = {
                                            onApplyFilterToAllPages(
                                                currentPage.filterType,
                                                currentPage.enhancementOptions
                                            )
                                        }
                                    ) {
                                        Text(
                                            text = "Áp dụng tất cả",
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { showAdjustPanel = !showAdjustPanel },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = "Chỉnh sáng và tương phản",
                                        tint = if (showAdjustPanel || !currentPage.enhancementOptions.isNeutral) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }

                        if (showAdjustPanel) {
                            val opts = currentPage.enhancementOptions
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Độ sáng (${(opts.brightness * 100).toInt()})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!opts.isNeutral) {
                                        TextButton(
                                            onClick = {
                                                onUpdateEnhancementOptions(
                                                    selectedPageIndex,
                                                    EnhancementOptions.DEFAULT
                                                )
                                            }
                                        ) {
                                            Text(
                                                "Đặt lại",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                                val brightnessSliderState = rememberSliderState(
                                    value = opts.brightness,
                                    trackRange = -1f..1f
                                )
                                brightnessSliderState.value = opts.brightness
                                Slider(
                                    state = brightnessSliderState,
                                    onValueChange = { value ->
                                        onUpdateEnhancementOptions(
                                            selectedPageIndex,
                                            opts.copy(brightness = value)
                                        )
                                    }
                                )
                                Text(
                                    text = "Tương phản (${(opts.contrast * 100).toInt()})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val contrastSliderState = rememberSliderState(
                                    value = opts.contrast,
                                    trackRange = -1f..1f
                                )
                                contrastSliderState.value = opts.contrast
                                Slider(
                                    state = contrastSliderState,
                                    onValueChange = { value ->
                                        onUpdateEnhancementOptions(
                                            selectedPageIndex,
                                            opts.copy(contrast = value)
                                        )
                                    }
                                )
                            }
                        }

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
                                    label = { Text(filter.displayName, maxLines = 1, softWrap = false) },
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
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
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
                                val thumbBitmap = thumbnails[page.id] ?: page.originalBitmap
                                val thumbImageBitmap =
                                    remember(thumbBitmap) { thumbBitmap.asImageBitmap() }
                                Image(
                                    bitmap = thumbImageBitmap,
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
                                    ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                                        Text(
                                            text = "${index + 1}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false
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

    if (showExportDialog) {
        ExportPdfDialog(
            pageCount = pages.size,
            onDismiss = { showExportDialog = false },
            onConfirm = { fileName, options ->
                showExportDialog = false
                onExportPdf(fileName, options)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportPdfDialog(
    pageCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (String, PdfExportOptions) -> Unit
) {
    var selectedPageSize by remember { mutableStateOf(PdfPageSize.A4) }
    var selectedOrientation by remember { mutableStateOf(PdfOrientation.AUTO) }
    val selectedMargin by remember { mutableStateOf(PdfMargin.NONE) }

    var fileName by remember {
        mutableStateOf(
            TextFieldValue(
                text = "Scanned_Document",
                selection = TextRange("Scanned_Document".length)
            )
        )
    }

    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }


    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Xuất $pageCount trang sang PDF") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Tên tệp PDF") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Kích thước trang",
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
                    text = "Hướng trang",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false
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
                        fileName.text,
                        PdfExportOptions(
                            pageSize = selectedPageSize,
                            orientation = selectedOrientation,
                            margin = selectedMargin
                        )
                    )
                },
                enabled = fileName.text.isNotEmpty()
            ) {
                Text("Xuất PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy bỏ")
            }
        }
    )
}
