package website.lamnd.docforgepdf.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Rectangle
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import website.lamnd.docforgepdf.core.pdf.editor.EditorTool
import website.lamnd.docforgepdf.core.pdf.editor.EraserMode
import website.lamnd.docforgepdf.core.pdf.editor.PdfAnnotation
import website.lamnd.docforgepdf.core.pdf.editor.ShapeType
import website.lamnd.docforgepdf.core.pdf.editor.StrokeStyle
import website.lamnd.docforgepdf.core.pdf.editor.TextAlignMode
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.core.ui.theme.isLargeFontScale
import kotlin.math.roundToInt

val EditorColorPalette = listOf(
    0xFFE11D48.toInt(), // Rose Red
    0xFF2563EB.toInt(), // Royal Blue
    0xFF16A34A.toInt(), // Green
    0xFFFACC15.toInt(), // Highlighter Yellow
    0xFF0F172A.toInt(), // Near Black
    0xFFEA580C.toInt(), // Orange
    0xFF7C3AED.toInt(), // Purple
    0xFF06B6D4.toInt(), // Cyan
    0xFFEC4899.toInt(), // Pink
    0xFFFFFFFF.toInt()  // White
)

private data class ToolDockItem(
    val tool: EditorTool,
    val label: String,
    val icon: ImageVector
)

private val toolDockItems = listOf(
    ToolDockItem(EditorTool.SELECT, "Chọn", Icons.Rounded.NearMe),
    ToolDockItem(EditorTool.PEN, "Bút", Icons.Rounded.Brush),
    ToolDockItem(EditorTool.HIGHLIGHTER, "Dạ quang", Icons.Rounded.Highlight),
    ToolDockItem(EditorTool.SHAPE, "Hình", Icons.Rounded.CropSquare),
    ToolDockItem(EditorTool.TEXT, "Chữ", Icons.Rounded.TextFields),
    ToolDockItem(EditorTool.ERASER, "Tẩy", Icons.Rounded.AutoFixHigh),
    ToolDockItem(EditorTool.REDACTION, "Che mật", Icons.Rounded.VisibilityOff),
    ToolDockItem(EditorTool.SIGNATURE, "Chữ ký", Icons.Rounded.Draw),
    ToolDockItem(EditorTool.STAMP, "Dấu mộc", Icons.Rounded.Approval),
    ToolDockItem(EditorTool.IMAGE, "Ảnh", Icons.Rounded.AddPhotoAlternate)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorToolDock(
    uiState: EditorUiState,
    onSelectTool: (EditorTool) -> Unit,
    onSelectShape: (ShapeType) -> Unit,
    onColorChange: (Int) -> Unit,
    onFillColorChange: (Int?) -> Unit,
    onStrokeWidthChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onStrokeStyleChange: (StrokeStyle) -> Unit,
    onToggleHighlighterStraight: () -> Unit,
    onEraserModeChange: (EraserMode) -> Unit,
    onEraserRadiusChange: (Float) -> Unit,
    onRequestClearPage: () -> Unit,
    onToggleRedactionWhiteout: () -> Unit,
    onTextOptionsChange: (
        fontSizeRatio: Float?,
        bgColorArgb: Int?,
        updateBgColor: Boolean,
        isBold: Boolean?,
        isItalic: Boolean?,
        align: TextAlignMode?
    ) -> Unit,
    onOpenSignaturePad: () -> Unit,
    onOpenStampPicker: () -> Unit,
    onOpenImagePicker: () -> Unit
) {
    var propertiesExpanded by remember { mutableStateOf(true) }
    var showColorPickerDialog by remember { mutableStateOf(false) }
    var pickingFillColor by remember { mutableStateOf(false) }

    val selectedAnn = uiState.selectedAnnotation
    val effectiveTool = when (selectedAnn) {
        is PdfAnnotation.Freehand -> if (selectedAnn.isHighlighter) EditorTool.HIGHLIGHTER else EditorTool.PEN
        is PdfAnnotation.Shape -> EditorTool.SHAPE
        is PdfAnnotation.Text -> EditorTool.TEXT
        is PdfAnnotation.Signature -> EditorTool.SIGNATURE
        is PdfAnnotation.Stamp -> EditorTool.STAMP
        is PdfAnnotation.ImageOverlay -> EditorTool.IMAGE
        is PdfAnnotation.Redaction -> EditorTool.REDACTION
        null -> uiState.activeTool
    }

    val activeColor = when (selectedAnn) {
        is PdfAnnotation.Freehand -> selectedAnn.colorArgb
        is PdfAnnotation.Shape -> selectedAnn.strokeColorArgb
        is PdfAnnotation.Text -> selectedAnn.colorArgb
        is PdfAnnotation.Signature -> selectedAnn.colorArgb
        is PdfAnnotation.Stamp -> selectedAnn.colorArgb
        else -> uiState.strokeColorArgb
    }

    val activeWidth = when (selectedAnn) {
        is PdfAnnotation.Freehand -> selectedAnn.strokeWidthRatio
        is PdfAnnotation.Shape -> selectedAnn.strokeWidthRatio
        is PdfAnnotation.Signature -> selectedAnn.strokeWidthRatio
        else -> uiState.strokeWidthRatio
    }

    val activeOpacity = selectedAnn?.opacity ?: uiState.opacity
    val activeStyle = when (selectedAnn) {
        is PdfAnnotation.Freehand -> selectedAnn.strokeStyle
        is PdfAnnotation.Shape -> selectedAnn.strokeStyle
        else -> uiState.strokeStyle
    }

    val largeFont = isLargeFontScale()

    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Collapse toggle handle for property bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { propertiesExpanded = !propertiesExpanded }
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        selectedAnn != null -> "Thuộc tính đối tượng đang chọn"
                        else -> toolLabel(uiState.activeTool)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (propertiesExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    contentDescription = if (propertiesExpanded) "Thu gọn" else "Mở rộng",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = propertiesExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Shape selector row
                    if (effectiveTool == EditorTool.SHAPE && selectedAnn !is PdfAnnotation.Shape) {
                        ShapePickerRow(
                            selected = uiState.activeShapeType,
                            onSelect = onSelectShape
                        )
                    }

                    // Eraser controls
                    if (effectiveTool == EditorTool.ERASER) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = uiState.eraserMode == EraserMode.PARTIAL,
                                onClick = { onEraserModeChange(EraserMode.PARTIAL) },
                                label = { Text("Cắt đoạn", maxLines = 1, softWrap = false) }
                            )
                            FilterChip(
                                selected = uiState.eraserMode == EraserMode.OBJECT,
                                onClick = { onEraserModeChange(EraserMode.OBJECT) },
                                label = { Text("Nguyên nét", maxLines = 1, softWrap = false) }
                            )
                            TextButton(onClick = onRequestClearPage) {
                                Icon(
                                    Icons.Rounded.DeleteSweep,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Xóa trang",
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                Text(
                                    "Cỡ tẩy",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.widthIn(min = 52.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            val eraserSliderState = rememberSliderState(
                                value = uiState.eraserRadiusRatio,
                                trackRange = 0.014f..0.08f
                            )
                            eraserSliderState.value = uiState.eraserRadiusRatio
                            Slider(
                                state = eraserSliderState,
                                onValueChange = onEraserRadiusChange,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                Text(
                                    "${(uiState.eraserRadiusRatio * 1000).roundToInt()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.widthIn(min = 36.dp),
                                    textAlign = TextAlign.Right
                                )
                            }
                        }
                    } else if (effectiveTool == EditorTool.REDACTION) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !uiState.redactionIsWhiteout,
                                onClick = { if (uiState.redactionIsWhiteout) onToggleRedactionWhiteout() },
                                label = { Text("Che đen bảo mật", maxLines = 1, softWrap = false) }
                            )
                            FilterChip(
                                selected = uiState.redactionIsWhiteout,
                                onClick = { if (!uiState.redactionIsWhiteout) onToggleRedactionWhiteout() },
                                label = { Text("Xóa trắng", maxLines = 1, softWrap = false) }
                            )
                        }
                    } else {
                        // Color palette row
                        if (effectiveTool != EditorTool.IMAGE) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                EditorColorPalette.forEach { argb ->
                                    val isSelected = activeColor == argb
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (isSelected) 3.dp else 1.dp,
                                                color = if (isSelected) FeatureTheme.Editor.primary else Color.Gray.copy(
                                                    alpha = 0.6f
                                                ),
                                                shape = CircleShape
                                            )
                                            .clickable { onColorChange(argb) }
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        pickingFillColor = false
                                        showColorPickerDialog = true
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Palette,
                                        contentDescription = "Chọn màu khác",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                if (effectiveTool == EditorTool.SHAPE) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    FilterChip(
                                        selected = (selectedAnn as? PdfAnnotation.Shape)?.fillColorArgb != null || uiState.fillColorArgb != null,
                                        onClick = {
                                            val currentFill =
                                                (selectedAnn as? PdfAnnotation.Shape)?.fillColorArgb
                                                    ?: uiState.fillColorArgb
                                            if (currentFill != null) {
                                                onFillColorChange(null)
                                            } else {
                                                pickingFillColor = true
                                                showColorPickerDialog = true
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.FormatColorFill,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = {
                                            val hasFill =
                                                (selectedAnn as? PdfAnnotation.Shape)?.fillColorArgb != null || uiState.fillColorArgb != null
                                            Text(if (hasFill) "Bỏ tô" else "Tô nền")
                                        }
                                    )
                                }

                                if (effectiveTool == EditorTool.HIGHLIGHTER && selectedAnn == null) {
                                    FilterChip(
                                        selected = uiState.highlighterStraightLine,
                                        onClick = onToggleHighlighterStraight,
                                        label = { Text("Tô thẳng") }
                                    )
                                }
                            }
                        }

                        // Stroke thickness & style for drawing tools
                        if (effectiveTool in listOf(
                                EditorTool.PEN,
                                EditorTool.HIGHLIGHTER,
                                EditorTool.SHAPE,
                                EditorTool.SIGNATURE
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size((activeWidth * 500f).coerceIn(4f, 20f).dp)
                                            .clip(CircleShape)
                                            .background(Color(activeColor))
                                    )
                                }
                                val strokeWidthSliderState = rememberSliderState(
                                    value = activeWidth,
                                    trackRange = 0.002f..0.025f
                                )
                                strokeWidthSliderState.value = activeWidth
                                Slider(
                                    state = strokeWidthSliderState,
                                    onValueChange = onStrokeWidthChange,
                                    modifier = Modifier.weight(1f)
                                )
                                if (effectiveTool == EditorTool.PEN || effectiveTool == EditorTool.SHAPE) {
                                    if (!largeFont) {
                                        listOf(
                                            StrokeStyle.SOLID to "Liền",
                                            StrokeStyle.DASHED to "Đứt",
                                            StrokeStyle.DOTTED to "Chấm"
                                        ).forEach { [style, label] ->
                                            FilterChip(
                                                selected = activeStyle == style,
                                                onClick = { onStrokeStyleChange(style) },
                                                label = {
                                                    Text(
                                                        label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            if ((effectiveTool == EditorTool.PEN || effectiveTool == EditorTool.SHAPE) && largeFont) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        StrokeStyle.SOLID to "Liền",
                                        StrokeStyle.DASHED to "Đứt",
                                        StrokeStyle.DOTTED to "Chấm"
                                    ).forEach { [style, label] ->
                                        FilterChip(
                                            selected = activeStyle == style,
                                            onClick = { onStrokeStyleChange(style) },
                                            label = {
                                                Text(
                                                    label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Text quick properties
                        if (effectiveTool == EditorTool.TEXT) {
                            val txt = selectedAnn as? PdfAnnotation.Text
                            val bold = txt?.isBold ?: uiState.textBold
                            val italic = txt?.isItalic ?: uiState.textItalic
                            val align = txt?.align ?: uiState.textAlign
                            val size = txt?.fontSizeRatio ?: uiState.textFontSizeRatio
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                FilterChip(
                                    selected = bold,
                                    onClick = {
                                        onTextOptionsChange(
                                            null,
                                            null,
                                            false,
                                            !bold,
                                            null,
                                            null
                                        )
                                    },
                                    label = {
                                        Icon(
                                            Icons.Rounded.FormatBold,
                                            contentDescription = "Đậm",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                                FilterChip(
                                    selected = italic,
                                    onClick = {
                                        onTextOptionsChange(
                                            null,
                                            null,
                                            false,
                                            null,
                                            !italic,
                                            null
                                        )
                                    },
                                    label = {
                                        Icon(
                                            Icons.Rounded.FormatItalic,
                                            contentDescription = "Nghiêng",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                                FilterChip(
                                    selected = align == TextAlignMode.LEFT,
                                    onClick = {
                                        onTextOptionsChange(
                                            null,
                                            null,
                                            false,
                                            null,
                                            null,
                                            TextAlignMode.LEFT
                                        )
                                    },
                                    label = {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.FormatAlignLeft,
                                            contentDescription = "Trái",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                                FilterChip(
                                    selected = align == TextAlignMode.CENTER,
                                    onClick = {
                                        onTextOptionsChange(
                                            null,
                                            null,
                                            false,
                                            null,
                                            null,
                                            TextAlignMode.CENTER
                                        )
                                    },
                                    label = {
                                        Icon(
                                            Icons.Rounded.FormatAlignCenter,
                                            contentDescription = "Giữa",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                                FilterChip(
                                    selected = align == TextAlignMode.RIGHT,
                                    onClick = {
                                        onTextOptionsChange(
                                            null,
                                            null,
                                            false,
                                            null,
                                            null,
                                            TextAlignMode.RIGHT
                                        )
                                    },
                                    label = {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.FormatAlignRight,
                                            contentDescription = "Phải",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                    Text(
                                        "Cỡ chữ",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.widthIn(min = 50.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                val textSizeSliderState = rememberSliderState(
                                    value = size,
                                    trackRange = 0.016f..0.09f
                                )
                                textSizeSliderState.value = size
                                Slider(
                                    state = textSizeSliderState,
                                    onValueChange = {
                                        onTextOptionsChange(
                                            it,
                                            null,
                                            false,
                                            null,
                                            null,
                                            null,
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                    Text(
                                        "${(textSizeSliderState.value * 595).roundToInt()} pt",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.widthIn(min = 42.dp),
                                        textAlign = TextAlign.Right
                                    )
                                }
                            }
                        }

                        // Opacity row for tools that support it
                        if (effectiveTool in listOf(
                                EditorTool.PEN,
                                EditorTool.HIGHLIGHTER,
                                EditorTool.SHAPE,
                                EditorTool.TEXT,
                                EditorTool.IMAGE,
                                EditorTool.STAMP
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                    Text(
                                        "Độ mờ",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.widthIn(min = 50.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                val opacitySliderState = rememberSliderState(
                                    value = activeOpacity,
                                    trackRange = 0.15f..1f
                                )
                                opacitySliderState.value = activeOpacity
                                Slider(
                                    state = opacitySliderState,
                                    onValueChange = onOpacityChange,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                    Text(
                                        "${(activeOpacity * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.widthIn(min = 42.dp),
                                        textAlign = TextAlign.Right
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Scrollable 10-tool bottom dock
            LazyRow(
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(toolDockItems) { item ->
                    val isActive = uiState.activeTool == item.tool && item.tool !in listOf(
                        EditorTool.SIGNATURE,
                        EditorTool.STAMP,
                        EditorTool.IMAGE
                    )
                    val bg =
                        if (isActive) FeatureTheme.Editor.containerColor() else Color.Transparent
                    val fg =
                        if (isActive) FeatureTheme.Editor.onContainerColor() else MaterialTheme.colorScheme.onSurfaceVariant

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .clickable {
                                when (item.tool) {
                                    EditorTool.SIGNATURE -> onOpenSignaturePad()
                                    EditorTool.STAMP -> onOpenStampPicker()
                                    EditorTool.IMAGE -> onOpenImagePicker()
                                    else -> onSelectTool(item.tool)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = fg,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = fg,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }

    if (showColorPickerDialog) {
        SimpleHsvColorDialog(
            title = if (pickingFillColor) "Chọn màu tô nền" else "Chọn màu tùy chỉnh",
            initialColor = Color(
                if (pickingFillColor) (uiState.fillColorArgb ?: 0x44FACC15) else activeColor
            ),
            onDismiss = { showColorPickerDialog = false },
            onConfirm = { picked ->
                if (pickingFillColor) {
                    onFillColorChange(picked.copy(alpha = 0.35f).toArgb())
                } else {
                    onColorChange(picked.toArgb())
                }
                showColorPickerDialog = false
            }
        )
    }
}

@Composable
private fun ShapePickerRow(
    selected: ShapeType,
    onSelect: (ShapeType) -> Unit
) {
    val items = listOf(
        Triple(ShapeType.ARROW, "Mũi tên", Icons.AutoMirrored.Rounded.ArrowForward),
        Triple(ShapeType.DOUBLE_ARROW, "2 chiều", Icons.Rounded.SyncAlt),
        Triple(ShapeType.LINE, "Đường", Icons.Rounded.HorizontalRule),
        Triple(ShapeType.RECTANGLE, "Vuông", Icons.Rounded.Rectangle),
        Triple(ShapeType.ROUNDED_RECT, "Bo góc", Icons.Rounded.RoundedCorner),
        Triple(ShapeType.OVAL, "Tròn", Icons.Rounded.RadioButtonUnchecked),
        Triple(ShapeType.TRIANGLE, "Tam giác", Icons.Rounded.ChangeHistory),
        Triple(ShapeType.CHECK, "Tích", Icons.Rounded.Check),
        Triple(ShapeType.CROSS, "X", Icons.Rounded.Close)
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(items) { [type, label, icon] ->
            FilterChip(
                selected = selected == type,
                onClick = { onSelect(type) },
                leadingIcon = {
                    Icon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            )
        }
    }
}

@Composable
private fun SimpleHsvColorDialog(
    title: String,
    initialColor: Color,
    onDismiss: () -> Unit,
    onConfirm: (Color) -> Unit
) {
    val initHsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor.toArgb(), it) }
    }
    val hueState = rememberSliderState(value = initHsv[0], trackRange = 0f..360f)
    val satState = rememberSliderState(value = initHsv[1].coerceAtLeast(0.15f), trackRange = 0f..1f)
    val valueState =
        rememberSliderState(value = initHsv[2].coerceAtLeast(0.25f), trackRange = 0f..1f)
    val preview = remember(hueState.value, satState.value, valueState.value) {
        Color(
            android.graphics.Color.HSVToColor(
                floatArrayOf(
                    hueState.value,
                    satState.value,
                    valueState.value
                )
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(preview)
                        .border(1.dp, Color.Gray, RoundedCornerShape(10.dp))
                )
                Text(
                    "Sắc độ (Hue): ${hueState.value.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall
                )
                Slider(state = hueState, onValueChange = { hueState.value = it })
                Text(
                    "Độ bão hòa: ${(satState.value * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall
                )
                Slider(state = satState, onValueChange = { satState.value = it })
                Text(
                    "Độ sáng: ${(valueState.value * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall
                )
                Slider(state = valueState, onValueChange = { valueState.value = it })
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(preview) }) { Text("Chọn") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}

private fun toolLabel(tool: EditorTool): String = when (tool) {
    EditorTool.SELECT -> "Chọn để kéo, thu phóng hoặc xoay đối tượng"
    EditorTool.PEN -> "Bút vẽ tự do"
    EditorTool.HIGHLIGHTER -> "Bút dạ quang (hòa trộn Multiply)"
    EditorTool.SHAPE -> "Hình khối & Mũi tên"
    EditorTool.TEXT -> "Chạm vào trang để thêm/sửa chữ"
    EditorTool.ERASER -> "Tẩy thông minh (chỉ xóa nét đã vẽ)"
    EditorTool.REDACTION -> "Che thông tin mật / Xóa trắng"
    EditorTool.SIGNATURE -> "Chữ ký điện tử"
    EditorTool.STAMP -> "Dấu mộc"
    EditorTool.IMAGE -> "Chèn ảnh"
}
