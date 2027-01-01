package website.lamnd.docforgepdf.ui.converter

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import website.lamnd.docforgepdf.core.share.ProjectShareEngine
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.help.InputNameFileDialog

@Composable
fun ConverterScreen(
    viewModel: ConverterViewModel = viewModel(),
    onBack: (() -> Unit)? = null,
    onOpenDrawer: () -> Unit = {},
    onOpenReader: (Uri) -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    var showNameDialog by remember { mutableStateOf(false) }

    // OpenMultipleDocuments with "*/*" avoids Android SAF greying out .md/.csv/.log/.yaml files.
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addFiles(context, uris)
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addFiles(context, uris)
    }

    val suggestedName = remember(uiState.items) {
        if (uiState.items.size == 1) {
            uiState.items.first().displayName.substringBeforeLast('.')
        } else {
            ""
        }
    }

    InputNameFileDialog(
        show = showNameDialog,
        title = "Chuyển đổi sang PDF",
        initName = suggestedName,
        textConfirmButton = "Chuyển đổi",
        onConfirm = { outputName ->
            showNameDialog = false
            viewModel.convertToPdf(context, outputName)
        },
        onClose = { showNameDialog = false }
    )

    when (val state = exportState) {
        is ConverterExportState.Idle -> {}
        is ConverterExportState.Converting -> {
            ConverterProgressDialog(
                progress = state.progress,
                onCancel = { viewModel.cancelConversion() }
            )
        }
        is ConverterExportState.Success -> {
            ConversionReportDialog(
                report = state.report,
                onPreviewPdf = {
                    val uri = Uri.fromFile(state.report.outputFile)
                    viewModel.clearExportState()
                    onOpenReader(uri)
                },
                onShare = { ProjectShareEngine.sharePdfFile(context, state.report.outputFile) },
                onDone = { viewModel.clearExportState() },
                onDismiss = { viewModel.clearExportState() }
            )
        }
        is ConverterExportState.Error -> {
            ConverterErrorDialog(
                message = state.message,
                issues = state.issues,
                onDismiss = { viewModel.clearExportState() }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                        Text(
                            text = "Chuyển đổi sang PDF",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Quay lại"
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(imageVector = Icons.Rounded.Menu, contentDescription = "Menu")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isInspectingFiles) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = FeatureTheme.Converter.primary
                )
            }

            RejectedFilesBanner(
                issues = uiState.rejectedIssues,
                onDismiss = { viewModel.dismissRejectedIssues() }
            )

            if (uiState.isEmpty) {
                AppEmptyState(
                    icon = Icons.Rounded.Transform,
                    title = "Chọn ảnh hoặc tài liệu",
                    description = "Hỗ trợ: JPG, PNG, WEBP, BMP, GIF, HEIC, DOCX, XLSX, PPTX, TXT, MD, CSV, HTML",
                    buttonText = "Chọn tài liệu / Ảnh",
                    onButtonClick = { documentPicker.launch(arrayOf("*/*")) },
                    containerColor = FeatureTheme.Converter.containerColor(),
                    onContainerColor = FeatureTheme.Converter.onContainerColor(),
                    buttonColor = FeatureTheme.Converter.primary,
                    modifier = Modifier.weight(1f),
                    secondaryAction = {
                        OutlinedButton(
                            onClick = { imagePicker.launch("image/*") },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Chọn nhanh hình ảnh",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${uiState.items.size} tệp đã chọn",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = FeatureTheme.Converter.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { documentPicker.launch(arrayOf("*/*")) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.NoteAdd,
                                contentDescription = "Thêm tệp",
                                tint = FeatureTheme.Converter.primary
                            )
                        }
                        IconButton(onClick = { imagePicker.launch("image/*") }) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = "Thêm ảnh",
                                tint = FeatureTheme.Converter.primary
                            )
                        }
                        IconButton(onClick = { viewModel.clearAll() }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Xóa hết",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                if (uiState.hasBestEffortItems) {
                    Surface(
                        color = Color(0xFFB45309).copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = Color(0xFFB45309),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Tài liệu Office/HTML/MD chạy chế độ Best-Effort. Báo cáo chi tiết sẽ hiển thị sau khi tạo PDF.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(uiState.items, key = { _, item -> item.id }) { index, item ->
                        ConverterSourceItemCard(
                            item = item,
                            index = index,
                            totalCount = uiState.items.size,
                            onMoveUp = { viewModel.moveUp(index) },
                            onMoveDown = { viewModel.moveDown(index) },
                            onRemove = { viewModel.removeItem(item.id) }
                        )
                    }
                }

                ConverterOptionsSection(
                    options = uiState.options,
                    onPageSizeChange = viewModel::updatePageSize,
                    onOrientationChange = viewModel::updateOrientation,
                    onMarginChange = viewModel::updateMargin
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = { showNameDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FeatureTheme.Converter.primary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Chuyển đổi sang PDF (${uiState.items.size} tệp)",
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
