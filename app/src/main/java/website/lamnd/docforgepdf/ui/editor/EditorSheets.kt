package website.lamnd.docforgepdf.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import website.lamnd.docforgepdf.core.pdf.editor.ExportConfig
import website.lamnd.docforgepdf.core.pdf.editor.ExportMode
import website.lamnd.docforgepdf.core.pdf.editor.NormalizedPoint
import website.lamnd.docforgepdf.core.pdf.editor.NormalizedRect
import website.lamnd.docforgepdf.core.pdf.editor.PdfAnnotation
import website.lamnd.docforgepdf.core.pdf.editor.SavedSignature
import website.lamnd.docforgepdf.core.pdf.editor.StampPreset
import website.lamnd.docforgepdf.core.pdf.editor.TextAlignMode
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.ui.common.component.LazyPdfPageImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextAnnotationSheet(
    editingAnnotation: PdfAnnotation.Text?,
    anchorPoint: NormalizedPoint,
    defaultColorArgb: Int,
    defaultFontSizeRatio: Float,
    defaultBgColorArgb: Int?,
    defaultBold: Boolean,
    defaultItalic: Boolean,
    defaultAlign: TextAlignMode,
    onConfirm: (PdfAnnotation.Text) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(editingAnnotation) { mutableStateOf(editingAnnotation?.text ?: "") }
    var colorArgb by remember(editingAnnotation) {
        mutableIntStateOf(
            editingAnnotation?.colorArgb ?: defaultColorArgb
        )
    }
    val fontSizeSliderState = remember(editingAnnotation) {
        SliderState(
            value = editingAnnotation?.fontSizeRatio ?: defaultFontSizeRatio,
            trackRange = 0.016f..0.09f
        )
    }
    val fontSizeRatio = fontSizeSliderState.value
    var bgColorArgb by remember(editingAnnotation) {
        mutableStateOf(
            editingAnnotation?.backgroundColorArgb ?: defaultBgColorArgb
        )
    }
    var isBold by remember(editingAnnotation) {
        mutableStateOf(
            editingAnnotation?.isBold ?: defaultBold
        )
    }
    var isItalic by remember(editingAnnotation) {
        mutableStateOf(
            editingAnnotation?.isItalic ?: defaultItalic
        )
    }
    var align by remember(editingAnnotation) {
        mutableStateOf(
            editingAnnotation?.align ?: defaultAlign
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (editingAnnotation == null) "Thêm chú thích văn bản" else "Chỉnh sửa văn bản",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Nội dung (hỗ trợ đa dòng & tiếng Việt)") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )

            // Format row
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = isBold,
                    onClick = { isBold = !isBold },
                    label = { Icon(Icons.Rounded.FormatBold, contentDescription = "Đậm") }
                )
                FilterChip(
                    selected = isItalic,
                    onClick = { isItalic = !isItalic },
                    label = { Icon(Icons.Rounded.FormatItalic, contentDescription = "Nghiêng") }
                )
                FilterChip(
                    selected = align == TextAlignMode.LEFT,
                    onClick = { align = TextAlignMode.LEFT },
                    label = {
                        Icon(
                            Icons.AutoMirrored.Rounded.FormatAlignLeft,
                            contentDescription = "Trái"
                        )
                    }
                )
                FilterChip(
                    selected = align == TextAlignMode.CENTER,
                    onClick = { align = TextAlignMode.CENTER },
                    label = { Icon(Icons.Rounded.FormatAlignCenter, contentDescription = "Giữa") }
                )
                FilterChip(
                    selected = align == TextAlignMode.RIGHT,
                    onClick = { align = TextAlignMode.RIGHT },
                    label = {
                        Icon(
                            Icons.AutoMirrored.Rounded.FormatAlignRight,
                            contentDescription = "Phải"
                        )
                    }
                )
            }

            // Text color row
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EditorColorPalette.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (colorArgb == argb) 3.dp else 1.dp,
                                color = if (colorArgb == argb) FeatureTheme.Editor.primary else Color.Gray,
                                shape = CircleShape
                            )
                            .clickable { colorArgb = argb }
                    )
                }
            }

            // Background box options
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    null to "Không nền",
                    0xFFFFFFFF.toInt() to "Nền trắng",
                    0xFFFFF59D.toInt() to "Ghi chú vàng"
                ).forEach { [bg, label] ->
                    FilterChip(
                        selected = bgColorArgb == bg,
                        onClick = { bgColorArgb = bg },
                        label = { Text(label, maxLines = 1, softWrap = false) }
                    )
                }
            }

            // Font size slider
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                    Text(
                        "Cỡ chữ",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.widthIn(min = 52.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Slider(
                    state = fontSizeSliderState,
                    onValueChange = { fontSizeSliderState.value = it },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                    Text(
                        "${(fontSizeRatio * 595).roundToInt()} pt",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.widthIn(min = 40.dp),
                        textAlign = TextAlign.Right
                    )
                }
            }

            // Live preview box
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = bgColorArgb?.let { Color(it) }
                    ?: MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(8.dp)
                    )
            ) {
                Text(
                    text = text.ifBlank { "Xem trước văn bản..." },
                    color = Color(colorArgb),
                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                    fontSize = (fontSizeRatio * 520f).coerceIn(12f, 28f).sp,
                    textAlign = when (align) {
                        TextAlignMode.LEFT -> TextAlign.Start
                        TextAlignMode.CENTER -> TextAlign.Center
                        TextAlignMode.RIGHT -> TextAlign.End
                    },
                    modifier = Modifier.padding(10.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text("Hủy") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = text.isNotBlank(),
                    onClick = {
                        val lineCount = text.lines().size.coerceAtLeast(1)
                        val longest = text.lines().maxOfOrNull { it.length } ?: 10
                        val estW = (longest * fontSizeRatio * 0.62f + 0.04f).coerceIn(0.18f, 0.78f)
                        val estH =
                            (lineCount * fontSizeRatio * 1.48f + 0.025f).coerceIn(0.055f, 0.55f)
                        val bounds = editingAnnotation?.bounds ?: NormalizedRect(
                            left = anchorPoint.x.coerceIn(0.02f, 1f - estW),
                            top = anchorPoint.y.coerceIn(0.02f, 1f - estH),
                            right = (anchorPoint.x.coerceIn(0.02f, 1f - estW) + estW).coerceAtMost(
                                0.98f
                            ),
                            bottom = (anchorPoint.y.coerceIn(0.02f, 1f - estH) + estH).coerceAtMost(
                                0.98f
                            )
                        )
                        val result = editingAnnotation?.copy(
                            text = text.trimEnd(),
                            colorArgb = colorArgb,
                            fontSizeRatio = fontSizeRatio,
                            backgroundColorArgb = bgColorArgb,
                            isBold = isBold,
                            isItalic = isItalic,
                            align = align
                        ) ?: PdfAnnotation.Text(
                            text = text.trimEnd(),
                            bounds = bounds,
                            fontSizeRatio = fontSizeRatio,
                            colorArgb = colorArgb,
                            backgroundColorArgb = bgColorArgb,
                            isBold = isBold,
                            isItalic = isItalic,
                            align = align
                        )
                        onConfirm(result)
                    }
                ) {
                    Text(if (editingAnnotation == null) "Chèn chữ" else "Cập nhật")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SignaturePadDialog(
    savedSignatures: List<SavedSignature>,
    onSaveAndInsert: (name: String, strokes: List<List<NormalizedPoint>>, aspectRatio: Float, colorArgb: Int) -> Unit,
    onInsertSaved: (SavedSignature) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val inkColors = listOf(0xFF111827.toInt(), 0xFF1D4ED8.toInt(), 0xFFDC2626.toInt())
    var selectedInk by remember { mutableIntStateOf(inkColors[1]) }
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chữ ký điện tử", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (savedSignatures.isNotEmpty()) {
                    Text(
                        "Chữ ký đã lưu (chạm để chèn):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(savedSignatures, key = { it.id }) { sig ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(56.dp)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onInsertSaved(sig) }
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(6.dp)
                                    ) {
                                        for (s in sig.strokes) {
                                            if (s.size > 1) {
                                                val p = Path().apply {
                                                    moveTo(
                                                        s[0].x * size.width,
                                                        s[0].y * size.height
                                                    )
                                                    for (i in 1 until s.size) lineTo(
                                                        s[i].x * size.width,
                                                        s[i].y * size.height
                                                    )
                                                }
                                                drawPath(
                                                    p,
                                                    Color(sig.defaultColorArgb),
                                                    style = Stroke(
                                                        3f,
                                                        cap = StrokeCap.Round,
                                                        join = StrokeJoin.Round
                                                    )
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteSaved(sig.id) },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(22.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Xóa mẫu",
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Màu mực:", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        inkColors.forEach { argb ->
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        if (selectedInk == argb) 3.dp else 1.dp,
                                        if (selectedInk == argb) FeatureTheme.Editor.primary else Color.Gray,
                                        CircleShape
                                    )
                                    .clickable { selectedInk = argb }
                            )
                        }
                    }
                    TextButton(onClick = { strokes = emptyList(); activeStroke = emptyList() }) {
                        Icon(
                            Icons.Rounded.Clear,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Ký lại", maxLines = 1, softWrap = false)
                    }
                }

                // Drawing pad
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(
                            1.5.dp,
                            MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(12.dp)
                        )
                        .onSizeChanged { padSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos -> activeStroke = listOf(pos) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activeStroke = activeStroke + change.position
                                },
                                onDragEnd = {
                                    if (activeStroke.isNotEmpty()) {
                                        strokes = strokes + listOf(activeStroke)
                                        activeStroke = emptyList()
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Subtle baseline guide
                        drawLine(
                            color = Color.LightGray,
                            start = Offset(24f, size.height * 0.78f),
                            end = Offset(size.width - 24f, size.height * 0.78f),
                            strokeWidth = 2f
                        )
                        val all =
                            if (activeStroke.isNotEmpty()) strokes + listOf(activeStroke) else strokes
                        for (s in all) {
                            if (s.size == 1) {
                                drawCircle(Color(selectedInk), radius = 3.5f, center = s[0])
                            } else if (s.size > 1) {
                                val p = Path().apply {
                                    moveTo(s[0].x, s[0].y)
                                    for (i in 1 until s.size) lineTo(s[i].x, s[i].y)
                                }
                                drawPath(
                                    p,
                                    Color(selectedInk),
                                    style = Stroke(
                                        width = 6f,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }
                    }
                    if (strokes.isEmpty() && activeStroke.isEmpty()) {
                        Text(
                            "Ký tên tại đây",
                            color = Color.Gray,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = strokes.isNotEmpty() && padSize.width > 0 && padSize.height > 0,
                onClick = {
                    val allPts = strokes.flatten()
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE
                    for (p in allPts) {
                        minX = min(minX, p.x); minY = min(minY, p.y)
                        maxX = max(maxX, p.x); maxY = max(maxY, p.y)
                    }
                    val bw = max(12f, maxX - minX)
                    val bh = max(12f, maxY - minY)
                    val normalized = strokes.map { s ->
                        s.map { p ->
                            NormalizedPoint(
                                ((p.x - minX) / bw).coerceIn(0f, 1f),
                                ((p.y - minY) / bh).coerceIn(0f, 1f)
                            )
                        }
                    }
                    onSaveAndInsert(
                        "Chữ ký ${savedSignatures.size + 1}",
                        normalized,
                        bw / bh,
                        selectedInk
                    )
                }
            ) {
                Text("Lưu & Chèn")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Đóng") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StampPickerSheet(
    onInsertStamp: (label: String, subLabel: String?, colorArgb: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPreset by remember { mutableStateOf(StampPreset.APPROVED) }
    var customLabel by remember { mutableStateOf("") }
    var includeDate by remember { mutableStateOf(true) }
    var stampColor by remember { mutableIntStateOf(StampPreset.APPROVED.defaultColorArgb) }
    val today = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date()) }
    val displayLabel = if (selectedPreset == StampPreset.CUSTOM) customLabel.ifBlank { "TÙY CHỈNH" }
        .uppercase() else selectedPreset.defaultLabel

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Chèn dấu mộc",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .border(3.dp, Color(stampColor), RoundedCornerShape(8.dp))
                        .padding(4.dp)
                        .border(1.5.dp, Color(stampColor), RoundedCornerShape(5.dp))
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            displayLabel,
                            color = Color(stampColor),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp
                        )
                        if (includeDate) {
                            Text(
                                today,
                                color = Color(stampColor),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(StampPreset.entries) { preset ->
                    FilterChip(
                        selected = selectedPreset == preset,
                        onClick = {
                            selectedPreset = preset
                            stampColor = preset.defaultColorArgb
                        },
                        label = { Text(preset.defaultLabel) }
                    )
                }
            }

            if (selectedPreset == StampPreset.CUSTOM) {
                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { customLabel = it },
                    label = { Text("Nội dung dấu mộc") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Kèm ngày hiện tại ($today)",
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(checked = includeDate, onCheckedChange = { includeDate = it })
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    0xFF16A34A,
                    0xFFDC2626,
                    0xFF2563EB,
                    0xFFEA580C,
                    0xFF7C3AED,
                    0xFF475569
                ).forEach { c ->
                    val argb = c.toInt()
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                if (stampColor == argb) 3.dp else 1.dp,
                                if (stampColor == argb) MaterialTheme.colorScheme.onSurface else Color.Gray,
                                CircleShape
                            )
                            .clickable { stampColor = argb }
                    )
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onInsertStamp(displayLabel, if (includeDate) today else null, stampColor)
                }
            ) {
                Text("Chèn dấu mộc lên trang")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageStripSheet(
    totalPages: Int,
    currentPageIndex: Int,
    sessionId: Long,
    getCachedThumbnail: (Int, Int) -> android.graphics.Bitmap?,
    loadThumbnail: suspend (Int, Int) -> android.graphics.Bitmap?,
    annotationsByPage: Map<Int, List<PdfAnnotation>>,
    onSelectPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Chọn trang ($totalPages trang)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 92.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.height(320.dp)
            ) {
                items(count = totalPages, key = { it }) { idx ->
                    val isCurrent = idx == currentPageIndex
                    val hasEdits = annotationsByPage[idx]?.isNotEmpty() == true

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                width = if (isCurrent) 2.5.dp else 1.dp,
                                color = if (isCurrent) FeatureTheme.Editor.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectPage(idx) }
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.72f)
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            LazyPdfPageImage(
                                sessionId = sessionId,
                                pageIndex = idx,
                                targetWidthPx = 200,
                                contentDescription = "Trang ${idx + 1}",
                                getCachedBitmap = getCachedThumbnail,
                                loadBitmap = loadThumbnail,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (hasEdits) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(FeatureTheme.Editor.primary)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) FeatureTheme.Editor.primary else MaterialTheme.colorScheme.onSurface,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportPdfDialog(
    defaultFileName: String,
    hasRedactions: Boolean,
    exportState: EditorExportState,
    onExport: (ExportConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val cleanDefault = remember(defaultFileName) {
        defaultFileName.removeSuffix(".pdf").ifBlank { "DocForge_Edited" } + "_edited"
    }
    var fileName by remember(cleanDefault) { mutableStateOf(cleanDefault) }
    var mode by remember(hasRedactions) {
        mutableStateOf(if (hasRedactions) ExportMode.FLATTENED_SECURE else ExportMode.VECTOR_OVERLAY)
    }
    var flattenDpi by remember { mutableIntStateOf(200) }

    val isExporting = exportState is EditorExportState.Exporting

    AlertDialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        title = { Text("Xuất tệp PDF", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isExporting) {
                    Text("Đang xuất trang ${exportState.currentPage} / ${exportState.totalPages}...")
                    val progress =
                        if (exportState.totalPages > 0) exportState.currentPage.toFloat() / exportState.totalPages else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("Tên tệp đầu ra") },
                        suffix = { Text(".pdf") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (hasRedactions) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = Color(0xFFEA580C),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    "Tài liệu có vùng Che mật. Khuyến nghị chọn Phẳng hóa bảo mật để không thể đọc trộm dữ liệu bên dưới.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF9A3412)
                                )
                            }
                        }
                    }

                    ModeOptionRow(
                        selected = mode == ExportMode.VECTOR_OVERLAY,
                        title = "Chuẩn Vector (Khuyến nghị)",
                        subtitle = "Giữ chữ gốc tìm kiếm/copy được, nét vẽ sắc nét vô hạn, file nhẹ.",
                        onClick = { mode = ExportMode.VECTOR_OVERLAY }
                    )

                    ModeOptionRow(
                        selected = mode == ExportMode.FLATTENED_SECURE,
                        title = "Phẳng hóa bảo mật",
                        subtitle = "Gộp toàn bộ thành ảnh chất lượng cao, chống bóc tách lớp che mật và chữ ký.",
                        onClick = { mode = ExportMode.FLATTENED_SECURE }
                    )

                    if (mode == ExportMode.FLATTENED_SECURE) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Chất lượng:",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                            FilterChip(
                                selected = flattenDpi == 200,
                                onClick = { flattenDpi = 200 },
                                label = { Text("200 DPI", maxLines = 1, softWrap = false) })
                            FilterChip(
                                selected = flattenDpi == 300,
                                onClick = { flattenDpi = 300 },
                                label = { Text("300 DPI", maxLines = 1, softWrap = false) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!isExporting) {
                Button(
                    enabled = fileName.isNotBlank(),
                    onClick = { onExport(ExportConfig(fileName.trim(), mode, flattenDpi)) }
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Xuất PDF")
                }
            }
        },
        dismissButton = {
            if (!isExporting) {
                OutlinedButton(onClick = onDismiss) { Text("Hủy") }
            }
        }
    )
}

@Composable
private fun ModeOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) FeatureTheme.Editor.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
