package website.lamnd.docforgepdf.ui.converter

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import website.lamnd.docforgepdf.core.pdf.PdfMargin
import website.lamnd.docforgepdf.core.pdf.PdfOrientation
import website.lamnd.docforgepdf.core.pdf.PdfPageSize
import website.lamnd.docforgepdf.core.pdf.converter.ConversionFidelityLevel
import website.lamnd.docforgepdf.core.pdf.converter.ConversionIssue
import website.lamnd.docforgepdf.core.pdf.converter.ConversionOptions
import website.lamnd.docforgepdf.core.pdf.converter.ConversionProgress
import website.lamnd.docforgepdf.core.pdf.converter.ConversionReport
import website.lamnd.docforgepdf.core.pdf.converter.ConversionStage
import website.lamnd.docforgepdf.core.pdf.converter.FidelityExpectation
import website.lamnd.docforgepdf.core.pdf.converter.IssueSeverity
import website.lamnd.docforgepdf.core.pdf.converter.SupportedFileFormat
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.ui.common.dialog.DialogActionFlow
import java.util.Locale

private val HighFidelityColor = Color(0xFF15803D)
private val DriftWarningColor = Color(0xFFB45309)
private val DegradedErrorColor = Color(0xFFB91C1C)

@Composable
fun ConverterSourceItemCard(
    item: ConverterItem,
    index: Int,
    totalCount: Int,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    val hasWarnings = item.preflight.warnings.isNotEmpty()
    val isBestEffort = item.preflight.expectation == FidelityExpectation.BEST_EFFORT_WITH_WARNINGS

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.preflight.format.isImage) {
                    AsyncImage(
                        model = item.source.file,
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                } else {
                    FormatBadgeBox(format = item.preflight.format)
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${index + 1}. ${item.preflight.format.label} · ${formatSize(item.preflight.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    PreflightChip(
                        isBestEffort = isBestEffort,
                        hasWarnings = hasWarnings,
                        expanded = expanded,
                        onClick = { if (hasWarnings) expanded = !expanded }
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row {
                        IconButton(
                            onClick = onMoveUp,
                            enabled = index > 0,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Lên",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onMoveDown,
                            enabled = index < totalCount - 1,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Xuống",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Xóa",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded && hasWarnings) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item.preflight.warnings.forEach { warning ->
                        Text(
                            text = "• ${warning.title}: ${warning.detail}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatBadgeBox(format: SupportedFileFormat) {
    val [label, tint] = when (format) {
        SupportedFileFormat.DOCX -> "DOCX" to Color(0xFF2563EB)
        SupportedFileFormat.XLSX -> "XLSX" to Color(0xFF16A34A)
        SupportedFileFormat.PPTX -> "PPTX" to Color(0xFFEA580C)
        SupportedFileFormat.MARKDOWN -> "MD" to Color(0xFF7C3AED)
        SupportedFileFormat.CSV -> "CSV" to Color(0xFF0D9488)
        SupportedFileFormat.HTML -> "HTML" to Color(0xFFDB2777)
        SupportedFileFormat.PLAIN_TEXT -> "TXT" to Color(0xFF475569)
        else -> "FILE" to Color(0xFF64748B)
    }
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
            ProvideCappedFontScale(FontScaleDefaults.MAX_FORMAT_BADGE_FONT_SCALE) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tint,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun PreflightChip(
    isBestEffort: Boolean,
    hasWarnings: Boolean,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val color = if (isBestEffort) DriftWarningColor else HighFidelityColor
    val label = if (isBestEffort) "Có thể lệch bố cục" else "Độ chính xác cao"
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.12f),
        modifier = if (hasWarnings) Modifier.clickable(onClick = onClick) else Modifier
    ) {
        ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isBestEffort) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasWarnings) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ConverterOptionsSection(
    options: ConversionOptions,
    onPageSizeChange: (PdfPageSize) -> Unit,
    onOrientationChange: (PdfOrientation) -> Unit,
    onMarginChange: (PdfMargin) -> Unit,
    modifier: Modifier = Modifier
) {
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = FeatureTheme.Converter.containerColor(),
        selectedLabelColor = FeatureTheme.Converter.onContainerColor()
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Khổ giấy",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PdfPageSize.entries.forEach { size ->
                val text = when (size) {
                    PdfPageSize.A4 -> "A4"
                    PdfPageSize.LETTER -> "Letter"
                    PdfPageSize.FIT_IMAGE -> "Vừa ảnh"
                }
                FilterChip(
                    selected = options.pageSize == size,
                    onClick = { onPageSizeChange(size) },
                    label = { Text(text, maxLines = 1, softWrap = false) },
                    colors = chipColors
                )
            }
        }

        Text(
            text = "Hướng trang & Lề",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PdfOrientation.entries.forEach { ori ->
                val text = when (ori) {
                    PdfOrientation.AUTO -> "Tự động"
                    PdfOrientation.PORTRAIT -> "Dọc"
                    PdfOrientation.LANDSCAPE -> "Ngang"
                }
                FilterChip(
                    selected = options.orientation == ori,
                    onClick = { onOrientationChange(ori) },
                    label = { Text(text, maxLines = 1, softWrap = false) },
                    colors = chipColors
                )
            }
            PdfMargin.entries.forEach { margin ->
                val text = when (margin) {
                    PdfMargin.NONE -> "Không lề"
                    PdfMargin.SMALL -> "Lề nhỏ"
                    PdfMargin.MEDIUM -> "Lề vừa"
                }
                FilterChip(
                    selected = options.margin == margin,
                    onClick = { onMarginChange(margin) },
                    label = { Text(text, maxLines = 1, softWrap = false) },
                    colors = chipColors
                )
            }
        }
    }
}

@Composable
fun RejectedFilesBanner(
    issues: List<ConversionIssue>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (issues.isEmpty()) return

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Đã bỏ qua ${issues.size} tệp không hợp lệ",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 160.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                issues.forEach { issue ->
                    val prefix = issue.sourceFileName?.let { "$it: " }.orEmpty()
                    Text(
                        text = "• $prefix${issue.title} — ${issue.detail}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
fun ConverterProgressDialog(
    progress: ConversionProgress?,
    onCancel: () -> Unit
) {
    val stageLabel = when (progress?.stage) {
        ConversionStage.PREPARING -> "Đang chuẩn bị tệp..."
        ConversionStage.PARSING -> "Đang phân tích tài liệu..."
        ConversionStage.RENDERING -> "Đang tạo trang PDF..."
        ConversionStage.FINALIZING -> "Đang lưu tệp PDF..."
        ConversionStage.VERIFYING -> "Đang kiểm tra chất lượng đầu ra..."
        null -> "Đang khởi tạo..."
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Đang chuyển đổi sang PDF", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = FeatureTheme.Converter.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = stageLabel, style = MaterialTheme.typography.bodyMedium)
                        if (progress != null && progress.totalFiles > 0) {
                            Text(
                                text = "Tệp ${progress.currentFileIndex}/${progress.totalFiles}: ${progress.currentFileName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (progress != null && progress.totalFiles > 0) {
                    LinearProgressIndicator(
                        progress = { (progress.currentFileIndex.toFloat() / progress.totalFiles.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = FeatureTheme.Converter.primary
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("Hủy")
            }
        }
    )
}

@Composable
fun ConversionReportDialog(
    report: ConversionReport,
    onPreviewPdf: () -> Unit,
    onShare: () -> Unit,
    onDone: () -> Unit,
    onDismiss: () -> Unit
) {
    val [bannerColor, bannerIcon, bannerTitle] = when (report.overallFidelity) {
        ConversionFidelityLevel.HIGH -> Triple(
            HighFidelityColor,
            Icons.Rounded.CheckCircle,
            "Tạo PDF thành công — Độ chính xác cao"
        )
        ConversionFidelityLevel.PARTIAL_LAYOUT_DRIFT -> Triple(
            DriftWarningColor,
            Icons.Rounded.WarningAmber,
            "Đã tạo PDF — Có thể sai lệch bố cục"
        )
        ConversionFidelityLevel.DEGRADED -> Triple(
            DegradedErrorColor,
            Icons.Rounded.ErrorOutline,
            "Đã tạo PDF — Cần kiểm tra lại (có cảnh báo quan trọng)"
        )
    }

    val sortedIssues = remember(report.issues) {
        report.issues.sortedBy {
            when (it.severity) {
                IssueSeverity.ERROR -> 0
                IssueSeverity.WARNING -> 1
                IssueSeverity.INFO -> 2
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Báo cáo chuyển đổi",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = bannerColor.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = bannerIcon, contentDescription = null, tint = bannerColor)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = bannerTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = bannerColor
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Tên tệp: ${report.fileName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${report.totalPages} trang · ${formatSize(report.fileSizeBytes)} · Lưu tại ${report.outputFile.parentFile?.name.orEmpty()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (report.fileSummaries.size > 1) {
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Tóm tắt theo từng tệp (${report.fileSummaries.size}):",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        report.fileSummaries.forEach { summary ->
                            val statusText = if (summary.succeeded) "${summary.pagesGenerated} trang" else "Bỏ qua"
                            Text(
                                text = "• ${summary.fileName}: $statusText",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (summary.succeeded) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (sortedIssues.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Chi tiết lưu ý (${sortedIssues.size}):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sortedIssues.forEach { issue ->
                            IssueRow(issue)
                        }
                    }
                }
            }
        },
        confirmButton = {
            DialogActionFlow {
                TextButton(onClick = onDone) {
                    Text("Hoàn thành", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = onShare) {
                    Icon(imageVector = Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Chia sẻ", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = onPreviewPdf,
                    colors = ButtonDefaults.buttonColors(containerColor = FeatureTheme.Converter.primary)
                ) {
                    Icon(imageVector = Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Xem trước PDF", maxLines = 1, softWrap = false)
                }
            }
        }
    )
}

@Composable
fun ConverterErrorDialog(
    message: String,
    issues: List<ConversionIssue>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("Không thể chuyển đổi", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = message, style = MaterialTheme.typography.bodyMedium)
                if (issues.isNotEmpty()) {
                    HorizontalDivider()
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        issues.forEach { IssueRow(it) }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Đóng", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun IssueRow(issue: ConversionIssue) {
    val [icon, tint] = when (issue.severity) {
        IssueSeverity.ERROR -> Icons.Rounded.ErrorOutline to DegradedErrorColor
        IssueSeverity.WARNING -> Icons.Rounded.WarningAmber to DriftWarningColor
        IssueSeverity.INFO -> Icons.Rounded.Info to FeatureTheme.Converter.primary
    }
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = issue.title + (issue.sourceFileName?.let { " ($it)" }.orEmpty()),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = issue.detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ROOT, "%.0f KB", kb)
    return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0)
}
