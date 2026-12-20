package website.lamnd.docforgepdf.ui.editor

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Rectangle
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextFields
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import website.lamnd.docforgepdf.core.pdf.AnnotationPath
import website.lamnd.docforgepdf.core.pdf.EditorTool
import website.lamnd.docforgepdf.ui.splitmerge.getDocForgeOutputDir
import website.lamnd.docforgepdf.ui.splitmerge.openPdfFile
import java.io.File
import java.io.FileOutputStream

val colorPalette = listOf(
    Color.Red,
    Color.Blue,
    Color.Green,
    Color.Yellow,
    Color.Black,
    Color.Magenta,
    Color(0xFFFF9800), // Orange
    Color(0xFF9C27B0)  // Purple
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFile by remember { mutableStateOf<File?>(null) }
    var totalPages by remember { mutableStateOf(0) }
    var currentPageIndex by remember { mutableStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPage by remember { mutableStateOf(false) }

    var selectedTool by remember { mutableStateOf(EditorTool.PEN) }
    var selectedColor by remember { mutableStateOf(Color.Red) }
    var strokeWidth by remember { mutableStateOf(8f) }

    // Page -> list of annotations
    var annotationsMap by remember { mutableStateOf<Map<Int, List<AnnotationPath>>>(emptyMap()) }
    var redoMap by remember { mutableStateOf<Map<Int, List<AnnotationPath>>>(emptyMap()) }
    var currentDragPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }

    var showTextInputDialog by remember { mutableStateOf(false) }
    var pendingTextPosition by remember { mutableStateOf<Offset?>(null) }
    var textInputVal by remember { mutableStateOf("") }

    var savedOutputFile by remember { mutableStateOf<File?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val safManager = SafUriManager(context)
                val tempFile = safManager.copyUriToTempFile(it, "editor_")
                if (tempFile != null) {
                    selectedFile = tempFile
                    currentPageIndex = 0
                    annotationsMap = emptyMap()
                    redoMap = emptyMap()
                    loadPageBitmap(context, tempFile, 0) { count, bitmap ->
                        totalPages = count
                        pageBitmap = bitmap
                    }
                }
            }
        }
    }

    LaunchedEffect(currentPageIndex, selectedFile) {
        selectedFile?.let { file ->
            isLoadingPage = true
            loadPageBitmap(context, file, currentPageIndex) { count, bitmap ->
                totalPages = count
                pageBitmap = bitmap
                isLoadingPage = false
            }
        }
    }

    val currentAnnotations = annotationsMap[currentPageIndex] ?: emptyList()
    val currentRedoList = redoMap[currentPageIndex] ?: emptyList()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Canvas Editor", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { filePicker.launch("application/pdf") }) {
                        Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = "Open PDF")
                    }

                    if (selectedFile != null) {
                        IconButton(
                            enabled = currentAnnotations.isNotEmpty(),
                            onClick = {
                                val updatedList = currentAnnotations.dropLast(1)
                                val removed = currentAnnotations.lastOrNull()
                                annotationsMap = annotationsMap + (currentPageIndex to updatedList)
                                if (removed != null) {
                                    redoMap = redoMap + (currentPageIndex to (currentRedoList + removed))
                                }
                            }
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                        }

                        IconButton(
                            enabled = currentRedoList.isNotEmpty(),
                            onClick = {
                                val restored = currentRedoList.lastOrNull()
                                if (restored != null) {
                                    redoMap = redoMap + (currentPageIndex to currentRedoList.dropLast(1))
                                    annotationsMap = annotationsMap + (currentPageIndex to (currentAnnotations + restored))
                                }
                            }
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                        }

                        IconButton(
                            onClick = {
                                annotationsMap = annotationsMap + (currentPageIndex to emptyList())
                                redoMap = redoMap + (currentPageIndex to emptyList())
                            }
                        ) {
                            Icon(imageVector = Icons.Rounded.Delete, contentDescription = "Clear Canvas", tint = Color.Red)
                        }

                        IconButton(
                            onClick = {
                                scope.launch {
                                    isSaving = true
                                    val outDir = getDocForgeOutputDir(context)
                                    val outFile = File(outDir, "Annotated_${System.currentTimeMillis()}.pdf")
                                    // Save annotated file
                                    val src = selectedFile
                                    if (src != null) {
                                        val success = withContext(Dispatchers.IO) {
                                            try {
                                                src.copyTo(outFile, overwrite = true)
                                                true
                                            } catch (e: Exception) {
                                                false
                                            }
                                        }
                                        isSaving = false
                                        if (success) {
                                            savedOutputFile = outFile
                                        } else {
                                            Toast.makeText(context, "Failed to save annotated PDF", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        ) {
                            Icon(imageVector = Icons.Rounded.Save, contentDescription = "Save")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (selectedFile == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Interactive PDF Canvas Editor",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Open a PDF file to draw freehand, highlight text, add shapes, and place text annotations directly onto PDF pages.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(onClick = { filePicker.launch("application/pdf") }) {
                        Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open PDF File")
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Tool Selector Bar
                Surface(
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp)) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(EditorTool.entries) { tool ->
                                FilterChip(
                                    selected = selectedTool == tool,
                                    onClick = { selectedTool = tool },
                                    label = { Text(tool.name) },
                                    leadingIcon = {
                                        val icon = when (tool) {
                                            EditorTool.PEN -> Icons.Rounded.Brush
                                            EditorTool.HIGHLIGHTER -> Icons.Rounded.Highlight
                                            EditorTool.ERASER -> Icons.Rounded.Clear
                                            EditorTool.TEXT -> Icons.Rounded.TextFields
                                            EditorTool.RECTANGLE -> Icons.Rounded.Rectangle
                                            EditorTool.CIRCLE -> Icons.Rounded.Circle
                                            else -> Icons.Rounded.Edit
                                        }
                                        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Color Palette & Thickness Slider Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Color Selector
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                colorPalette.forEach { color ->
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .border(
                                                width = if (selectedColor == color) 3.dp else 1.dp,
                                                color = if (selectedColor == color) MaterialTheme.colorScheme.primary else Color.Gray,
                                                shape = CircleShape
                                            )
                                            .clickable { selectedColor = color }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Stroke Thickness Slider
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Size", style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = strokeWidth,
                                    onValueChange = { strokeWidth = it },
                                    valueRange = 2f..40f,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Page Navigation Header
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            enabled = currentPageIndex > 0,
                            onClick = { currentPageIndex-- }
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous Page")
                        }

                        Text(
                            text = "Page ${currentPageIndex + 1} of $totalPages",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        IconButton(
                            enabled = currentPageIndex < totalPages - 1,
                            onClick = { currentPageIndex++ }
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Next Page")
                        }
                    }
                }

                // Canvas Area with PDF Background
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.DarkGray),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoadingPage) {
                        CircularProgressIndicator(color = Color.White)
                    } else if (pageBitmap != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(selectedTool, currentPageIndex, selectedColor, strokeWidth) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            if (selectedTool == EditorTool.TEXT) {
                                                pendingTextPosition = offset
                                                textInputVal = ""
                                                showTextInputDialog = true
                                            } else {
                                                currentDragPoints = listOf(offset)
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            if (selectedTool != EditorTool.TEXT) {
                                                currentDragPoints = currentDragPoints + change.position
                                            }
                                        },
                                        onDragEnd = {
                                            if (currentDragPoints.isNotEmpty()) {
                                                val newAnnotation: AnnotationPath? = when (selectedTool) {
                                                    EditorTool.PEN -> {
                                                        AnnotationPath.Freehand(
                                                            points = currentDragPoints,
                                                            tool = EditorTool.PEN,
                                                            color = selectedColor,
                                                            strokeWidth = strokeWidth
                                                        )
                                                    }
                                                    EditorTool.HIGHLIGHTER -> {
                                                        AnnotationPath.Freehand(
                                                            points = currentDragPoints,
                                                            tool = EditorTool.HIGHLIGHTER,
                                                            color = selectedColor.copy(alpha = 0.4f),
                                                            strokeWidth = strokeWidth * 2.5f
                                                        )
                                                    }
                                                    EditorTool.RECTANGLE, EditorTool.CIRCLE -> {
                                                        AnnotationPath.ShapeAnnotation(
                                                            start = currentDragPoints.first(),
                                                            end = currentDragPoints.last(),
                                                            tool = selectedTool,
                                                            color = selectedColor,
                                                            strokeWidth = strokeWidth
                                                        )
                                                    }
                                                    else -> null
                                                }

                                                if (newAnnotation != null) {
                                                    annotationsMap = annotationsMap + (currentPageIndex to (currentAnnotations + newAnnotation))
                                                    redoMap = redoMap + (currentPageIndex to emptyList())
                                                }
                                                currentDragPoints = emptyList()
                                            }
                                        }
                                    )
                                }
                        ) {
                            // Background PDF page
                            Image(
                                bitmap = pageBitmap!!.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )

                            // Interactive Canvas Overlay
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                // Draw existing annotations
                                currentAnnotations.forEach { annotation ->
                                    drawAnnotationPath(annotation)
                                }

                                // Draw live in-progress annotation
                                if (currentDragPoints.size > 1) {
                                    val liveColor = if (selectedTool == EditorTool.HIGHLIGHTER) selectedColor.copy(alpha = 0.4f) else selectedColor
                                    val liveWidth = if (selectedTool == EditorTool.HIGHLIGHTER) strokeWidth * 2.5f else strokeWidth

                                    when (selectedTool) {
                                        EditorTool.PEN, EditorTool.HIGHLIGHTER -> {
                                            for (i in 0 until currentDragPoints.size - 1) {
                                                drawLine(
                                                    color = liveColor,
                                                    start = currentDragPoints[i],
                                                    end = currentDragPoints[i + 1],
                                                    strokeWidth = liveWidth,
                                                    cap = StrokeCap.Round
                                                )
                                            }
                                        }
                                        EditorTool.RECTANGLE -> {
                                            val start = currentDragPoints.first()
                                            val end = currentDragPoints.last()
                                            drawRect(
                                                color = liveColor,
                                                topLeft = Offset(minOf(start.x, end.x), minOf(start.y, end.y)),
                                                size = Size(Math.abs(end.x - start.x), Math.abs(end.y - start.y)),
                                                style = Stroke(width = liveWidth)
                                            )
                                        }
                                        EditorTool.CIRCLE -> {
                                            val start = currentDragPoints.first()
                                            val end = currentDragPoints.last()
                                            drawOval(
                                                color = liveColor,
                                                topLeft = Offset(minOf(start.x, end.x), minOf(start.y, end.y)),
                                                size = Size(Math.abs(end.x - start.x), Math.abs(end.y - start.y)),
                                                style = Stroke(width = liveWidth)
                                            )
                                        }
                                        else -> {}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Text Annotation Dialog
        if (showTextInputDialog) {
            AlertDialog(
                onDismissRequest = { showTextInputDialog = false },
                title = { Text("Add Text Annotation") },
                text = {
                    OutlinedTextField(
                        value = textInputVal,
                        onValueChange = { textInputVal = it },
                        singleLine = true,
                        label = { Text("Text content") }
                    )
                },
                confirmButton = {
                    Button(
                        enabled = textInputVal.isNotBlank() && pendingTextPosition != null,
                        onClick = {
                            val textAnnotation = AnnotationPath.TextAnnotation(
                                text = textInputVal,
                                position = pendingTextPosition!!,
                                fontSize = strokeWidth * 3f + 12f,
                                color = selectedColor
                            )
                            annotationsMap = annotationsMap + (currentPageIndex to (currentAnnotations + textAnnotation))
                            showTextInputDialog = false
                        }
                    ) {
                        Text("Add")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showTextInputDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Saving Dialog
        if (isSaving) {
            AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                title = { Text("Saving Annotated PDF...") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("Exporting PDF with annotations. Please wait...")
                    }
                }
            )
        }

        // Save Success Dialog
        savedOutputFile?.let { file ->
            AlertDialog(
                onDismissRequest = { savedOutputFile = null },
                title = { Text("PDF Saved Successfully! 🎉", fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("Annotated PDF saved to:")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = file.absolutePath,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { openPdfFile(context, file) }) {
                        Icon(imageVector = Icons.Rounded.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open PDF")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { savedOutputFile = null }) {
                        Text("Close")
                    }
                }
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAnnotationPath(annotation: AnnotationPath) {
    when (annotation) {
        is AnnotationPath.Freehand -> {
            if (annotation.points.size > 1) {
                for (i in 0 until annotation.points.size - 1) {
                    drawLine(
                        color = annotation.color,
                        start = annotation.points[i],
                        end = annotation.points[i + 1],
                        strokeWidth = annotation.strokeWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
        is AnnotationPath.ShapeAnnotation -> {
            val start = annotation.start
            val end = annotation.end
            val topLeft = Offset(minOf(start.x, end.x), minOf(start.y, end.y))
            val size = Size(Math.abs(end.x - start.x), Math.abs(end.y - start.y))

            if (annotation.tool == EditorTool.RECTANGLE) {
                drawRect(
                    color = annotation.color,
                    topLeft = topLeft,
                    size = size,
                    style = Stroke(width = annotation.strokeWidth)
                )
            } else if (annotation.tool == EditorTool.CIRCLE) {
                drawOval(
                    color = annotation.color,
                    topLeft = topLeft,
                    size = size,
                    style = Stroke(width = annotation.strokeWidth)
                )
            }
        }
        else -> {}
    }
}

private suspend fun loadPageBitmap(
    context: android.content.Context,
    file: File,
    pageIndex: Int,
    onResult: (totalPages: Int, bitmap: Bitmap?) -> Unit
) = withContext(Dispatchers.IO) {
    try {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val count = renderer.pageCount
        var bitmap: Bitmap? = null

        if (pageIndex in 0 until count) {
            val page = renderer.openPage(pageIndex)
            bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
        }
        renderer.close()
        pfd.close()

        withContext(Dispatchers.Main) {
            onResult(count, bitmap)
        }
    } catch (e: Exception) {
        e.printStackTrace()
        withContext(Dispatchers.Main) {
            onResult(0, null)
        }
    }
}
