package website.lamnd.docforgepdf.ui.splitmerge

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.PdfSplitMergeEngine
import java.io.File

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitScreen(
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFile by remember { mutableStateOf<File?>(null) }
    var originalFileName by remember { mutableStateOf("") }
    var thumbnails by remember { mutableStateOf<List<Bitmap?>>(emptyList()) }
    var cutAfterPages by remember { mutableStateOf<Set<Int>>(emptySet()) } // 0-based index of page after which cut is made
    var isLoadingThumbnails by remember { mutableStateOf(false) }
    var isSplitting by remember { mutableStateOf(false) }
    var splitResultFolder by remember { mutableStateOf<File?>(null) }
    var splitResultFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    val scrollState = rememberScrollState()

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                isLoadingThumbnails = true
                val safManager = SafUriManager(context)
                originalFileName = safManager.getDisplayName(it)
                val tempFile = safManager.copyUriToTempFile(it, "split_")
                if (tempFile != null) {
                    selectedFile = tempFile
                    thumbnails = PdfSplitMergeEngine.loadPageThumbnails(context, tempFile)
                    cutAfterPages = emptySet()
                }
                isLoadingThumbnails = false
            }
        }
    }

    Column() {
        TopAppBar(
            title = { Text("Split PDF Document", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            },
            actions = {
                if (selectedFile != null) {
                    IconButton(onClick = { filePicker.launch("application/pdf") }) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Change PDF"
                        )
                    }
                }
            }
        )

        Column(modifier = Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
            ) {
                if (selectedFile == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.CallSplit,
                                contentDescription = null,
                                modifier = Modifier.size(72.dp),
                                tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Select a PDF to Split",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Choose a PDF file to view all pages in a grid and visually set split cut points.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Button(onClick = { filePicker.launch("application/pdf") }) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open PDF File")
                            }
                        }
                    }
                } else if (isLoadingThumbnails) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Rendering page thumbnails...")
                        }
                    }
                } else {
                    // Header bar showing file info and execute split button
                    Surface(
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = originalFileName.ifBlank {
                                            selectedFile?.name ?: "PDF Document"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${thumbnails.size} pages • ${cutAfterPages.size + 1} output parts",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Button(
                                    onClick = {
                                        scope.launch {
                                            isSplitting = true
                                            val outputBaseDir = getDocForgeOutputDir(context)
                                            val (folder, files) = PdfSplitMergeEngine.splitPdfByCutPoints(
                                                selectedFile!!,
                                                cutAfterPages,
                                                outputBaseDir,
                                                originalFileName
                                            )
                                            isSplitting = false
                                            if (files.isNotEmpty()) {
                                                splitResultFolder = folder
                                                splitResultFiles = files
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "Failed to split PDF",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCut,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Execute Split (${cutAfterPages.size + 1})")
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
                                    selected = cutAfterPages.isEmpty(),
                                    onClick = { cutAfterPages = emptySet() },
                                    label = { Text("No Cuts") }
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        // Cut every page
                                        cutAfterPages = (0 until thumbnails.size - 1).toSet()
                                    },
                                    label = { Text("Cut Every Page") }
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        // Cut every 2 pages
                                        cutAfterPages = (1 until thumbnails.size - 1 step 2).toSet()
                                    },
                                    label = { Text("Every 2 Pages") }
                                )
                                if (thumbnails.size >= 2) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            // Cut in half
                                            val mid = (thumbnails.size / 2) - 1
                                            cutAfterPages = setOf(mid)
                                        },
                                        label = { Text("Split in Half") }
                                    )
                                }
                            }
                        }
                    }

                    // Grid View of PDF Pages with Cut Points
                    val pagePartMapping = remember(cutAfterPages, thumbnails.size) {
                        calculatePartMapping(thumbnails.size, cutAfterPages)
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(thumbnails) { pageIndex, bitmap ->
                            val partIndex = pagePartMapping[pageIndex] ?: 0
                            val color = partColors[partIndex % partColors.size]
                            val isCutAfter = cutAfterPages.contains(pageIndex)

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // Page Thumbnail Card
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(2.dp, color),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        // Part badge header
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = color,
                                                contentColor = Color.White
                                            ) {
                                                Text(
                                                    text = "Part ${partIndex + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(
                                                        horizontal = 8.dp,
                                                        vertical = 2.dp
                                                    )
                                                )
                                            }

                                            Text(
                                                text = "Page ${pageIndex + 1}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                            if (bitmap != null) {
                                                Image(
                                                    bitmap = bitmap.asImageBitmap(),
                                                    contentDescription = null,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Fit
                                                )
                                            } else {
                                                Text("Page ${pageIndex + 1}")
                                            }
                                        }
                                    }
                                }

                                // Cut-Point Divider Button between this page and the next page
                                if (pageIndex < thumbnails.size - 1) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = if (isCutAfter) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            if (isCutAfter) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                cutAfterPages = if (isCutAfter) {
                                                    cutAfterPages - pageIndex
                                                } else {
                                                    cutAfterPages + pageIndex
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
                                            Text(
                                                text = if (isCutAfter) "✂ CUT POINT (Part ${partIndex + 1} | Part ${partIndex + 2})" else "+ Add Cut Point",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isCutAfter) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Split Loading Progress Dialog
                if (isSplitting) {
                    AlertDialog(
                        onDismissRequest = {},
                        confirmButton = {},
                        title = { Text("Splitting PDF Document...") },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.width(16.dp))
                                Text("Creating ${cutAfterPages.size + 1} split parts. Please wait...")
                            }
                        }
                    )
                }

                // Split Success Summary Dialog
                splitResultFolder?.let { folder ->
                    AlertDialog(
                        onDismissRequest = { splitResultFolder = null },
                        title = {
                            Text(
                                "Split Completed Successfully! 🎉",
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Column {
                                Text("Target Folder:")
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = folder.absolutePath,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    "Generated Split Parts (${splitResultFiles.size} files):",
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                splitResultFiles.forEachIndexed { idx, file ->
                                    Text(
                                        text = "• ${file.name} (${formatFileSize(file.length())})",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                if (splitResultFiles.isNotEmpty()) {
                                    Button(onClick = {
                                        openPdfFile(
                                            context,
                                            splitResultFiles.first()
                                        )
                                    }) {
                                        Icon(
                                            imageVector = Icons.Rounded.OpenInNew,
                                            contentDescription = null
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Part")
                                    }
                                }
                                OutlinedButton(onClick = {
                                    sharePdfFile(
                                        context,
                                        splitResultFiles.first()
                                    )
                                }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share")
                                }
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { splitResultFolder = null }) {
                                Text("Done")
                            }
                        }
                    )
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
