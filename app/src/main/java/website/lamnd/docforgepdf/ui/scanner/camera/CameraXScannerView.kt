package website.lamnd.docforgepdf.ui.scanner.camera

import android.Manifest
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import website.lamnd.docforgepdf.core.image.QuadPoints
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import java.util.Locale

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CameraXScannerView(
    capturedPagesCount: Int,
    lastCapturedThumbnail: Bitmap?,
    onPageCaptured: (Bitmap, QuadPoints?) -> Unit,
    onPagesImported: (List<Pair<Bitmap, QuadPoints?>>) -> Unit,
    onProceedToEdit: () -> Unit,
    onOpenDrawer: () -> Unit,
    onBack: () -> Unit
) {
    val cameraPermissionState = rememberPermissionState(Manifest.permission.CAMERA)

    LaunchedEffect(Unit) {
        if (!cameraPermissionState.status.isGranted) {
            cameraPermissionState.launchPermissionRequest()
        }
    }

    if (!cameraPermissionState.status.isGranted) {
        Scaffold(topBar = {
            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                        Text(
                            text = "Quét PDF",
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
                    IconButton(onClick = onOpenDrawer) {
                        Icon(imageVector = Icons.Rounded.Menu, contentDescription = "Menu")
                    }
                }
            )
        }) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Yêu cầu quyền truy cập máy ảnh",
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "DocForge PDF cần quyền truy cập vào máy ảnh của bạn để quét tài liệu và các trang giấy.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(onClick = { cameraPermissionState.launchPermissionRequest() }) {
                        Text("Cấp quyền", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    } else {
        CameraContent(
            capturedPagesCount = capturedPagesCount,
            lastCapturedThumbnail = lastCapturedThumbnail,
            onPageCaptured = onPageCaptured,
            onPagesImported = onPagesImported,
            onProceedToEdit = onProceedToEdit,
            onOpenDrawer = onOpenDrawer,
            onBack = onBack
        )
    }
}

@Composable
private fun CameraContent(
    capturedPagesCount: Int,
    lastCapturedThumbnail: Bitmap?,
    onPageCaptured: (Bitmap, QuadPoints?) -> Unit,
    onPagesImported: (List<Pair<Bitmap, QuadPoints?>>) -> Unit,
    onProceedToEdit: () -> Unit,
    onOpenDrawer: () -> Unit,
    onBack: () -> Unit,
    viewModel: CameraViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsState()
    val latestOnPageCaptured by rememberUpdatedState(onPageCaptured)
    val latestOnPagesImported by rememberUpdatedState(onPagesImported)

    var showTimerMenu by remember { mutableStateOf(false) }
    var processCameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    val resolutionSelector = remember {
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()
    }

    val imageCapture = remember(resolutionSelector) {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(resolutionSelector)
            .build()
    }

    val animatedProgress by animateFloatAsState(
        targetValue = uiState.holdProgress,
        animationSpec = tween(durationMillis = 110),
        label = "autoCaptureProgress"
    )

    LaunchedEffect(uiState.flashMode) {
        imageCapture.flashMode = uiState.flashMode
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    LaunchedEffect(uiState.shouldCapture) {
        if (!uiState.shouldCapture) return@LaunchedEffect
        viewModel.onCaptureStarted()
        imageCapture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(imageProxy: ImageProxy) {
                    viewModel.processCapturedImage(imageProxy, latestOnPageCaptured)
                }

                override fun onError(exception: ImageCaptureException) {
                    viewModel.onCaptureError(exception.message)
                }
            }
        )
    }

    DisposableEffect(Unit) {
        viewModel.onCameraResumed()
        onDispose {
            viewModel.onCameraPaused()
            processCameraProvider?.unbindAll()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        viewModel.importFromGallery(uris, latestOnPagesImported)
    }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                    Text(
                        text = "Quét PDF",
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
                Box {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                        TextButton(onClick = { showTimerMenu = true }) {
                            Icon(
                                imageVector = if (uiState.isAutoCaptureEnabled) {
                                    Icons.Rounded.Timer
                                } else {
                                    Icons.Rounded.TimerOff
                                },
                                contentDescription = "Auto Capture Setting",
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = uiState.autoCaptureLabel, maxLines = 1, softWrap = false)
                        }
                    }

                    DropdownMenu(
                        expanded = showTimerMenu,
                        onDismissRequest = { showTimerMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Tắt tự động chụp") },
                            trailingIcon = if (!uiState.isAutoCaptureEnabled) {
                                { Icon(Icons.Rounded.Check, contentDescription = null) }
                            } else null,
                            onClick = {
                                viewModel.setAutoCaptureEnabled(false)
                                showTimerMenu = false
                            }
                        )
                        CameraUiState.DELAY_OPTIONS_MS.forEach { delayMs ->
                            val label = if (delayMs % 1000L == 0L) {
                                "Tự chụp sau ${delayMs / 1000L} giây"
                            } else {
                                String.format(Locale.US, "Tự chụp sau %.1f giây", delayMs / 1000f)
                            }
                            val isSelected =
                                uiState.isAutoCaptureEnabled && uiState.autoCaptureDelayMs == delayMs
                            DropdownMenuItem(
                                text = { Text(label) },
                                trailingIcon = if (isSelected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else null,
                                onClick = {
                                    viewModel.setAutoCaptureDelay(delayMs)
                                    showTimerMenu = false
                                }
                            )
                        }
                    }
                }

                IconButton(onClick = { viewModel.cycleFlashMode() }) {
                    Icon(
                        imageVector = when (uiState.flashMode) {
                            ImageCapture.FLASH_MODE_ON -> Icons.Rounded.FlashOn
                            ImageCapture.FLASH_MODE_AUTO -> Icons.Rounded.FlashAuto
                            else -> Icons.Rounded.FlashOff
                        },
                        contentDescription = "Flash Toggle"
                    )
                }

                IconButton(onClick = onOpenDrawer) {
                    Icon(imageVector = Icons.Rounded.Menu, contentDescription = "Menu")
                }
            }
        )
    }) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 124.dp)
            ) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

                        cameraProviderFuture.addListener({
                            val cameraProvider = cameraProviderFuture.get()
                            processCameraProvider = cameraProvider
                            val preview = Preview.Builder()
                                .setResolutionSelector(resolutionSelector)
                                .build()
                                .also { it.surfaceProvider = previewView.surfaceProvider }

                            val imageAnalysis = ImageAnalysis.Builder()
                                .setResolutionSelector(resolutionSelector)
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { analysis ->
                                    analysis.setAnalyzer(
                                        viewModel.analyzerExecutor,
                                        viewModel.scanAnalyzer
                                    )
                                }

                            try {
                                cameraProvider.unbindAll()
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageAnalysis,
                                    imageCapture
                                )
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }, ContextCompat.getMainExecutor(ctx))

                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )

                CameraScanOverlay(
                    quad = uiState.detectedQuad,
                    frameWidth = uiState.frameWidth,
                    frameHeight = uiState.frameHeight,
                    holdProgress = animatedProgress,
                    modifier = Modifier.fillMaxSize()
                )

                if (uiState.detectedQuad == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp)
                            .padding(horizontal = 24.dp, vertical = 24.dp)
                            .border(2.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, start = 16.dp, end = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = uiState.statusMessage,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(vertical = 24.dp, horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { galleryLauncher.launch("image/*") },
                    enabled = !uiState.isCapturing && !uiState.isImporting,
                    modifier = Modifier
                        .size(54.dp)
                        .background(Color.White.copy(alpha = 0.2f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = "Import Gallery",
                        tint = Color.White
                    )
                }

                Box(
                    modifier = Modifier.size(76.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.3f))
                            .clickable(enabled = !uiState.isCapturing && !uiState.isImporting) {
                                viewModel.requestManualCapture()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(if (uiState.isCapturing) Color.Gray else Color.White)
                        )
                    }

                    if (animatedProgress > 0f) {
                        CircularProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.fillMaxSize(),
                            color = Color(0xFF00E676),
                            strokeWidth = 4.dp
                        )
                    }
                }

                if (capturedPagesCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { onProceedToEdit() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (lastCapturedThumbnail != null) {
                            Image(
                                bitmap = lastCapturedThumbnail.asImageBitmap(),
                                contentDescription = "Thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.4f)),
                                contentAlignment = Alignment.Center
                            ) {
                                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                                    Text(
                                        text = "$capturedPagesCount",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Proceed",
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(54.dp))
                }
            }
        }
    }
}
