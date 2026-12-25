package website.lamnd.docforgepdf.ui.reader

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.component.LazyPdfPageImage
import website.lamnd.docforgepdf.ui.common.dialog.AppErrorDialog
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    readerViewModel: ReaderViewModel = viewModel(),
    initialUri: Uri? = null,
    onBack: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onEditPdf: ((Uri) -> Unit)? = null
) {
    val context = LocalContext.current
    val uiState by readerViewModel.uiState.collectAsStateWithLifecycle()
    var showJumpDialog by remember { mutableStateOf(false) }
    var showSlider by remember { mutableStateOf(false) }

    LaunchedEffect(initialUri) {
        initialUri?.let { uri ->
            readerViewModel.loadFile(context, uri)
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { readerViewModel.loadFile(context, it) }
    }

    if (uiState.errorMessage != null) {
        AppErrorDialog(
            show = true,
            title = "Lỗi đọc PDF",
            description = uiState.errorMessage ?: "",
            onClose = { readerViewModel.clearError() },
            onBackToMenu = {
                readerViewModel.clearError()
                onBack()
            }
        )
    }

    JumpToPageDialog(
        show = showJumpDialog,
        currentPage = uiState.currentPage,
        totalPages = uiState.totalPages,
        onConfirm = { page ->
            showJumpDialog = false
            readerViewModel.jumpToPage(page)
        },
        onDismiss = { showJumpDialog = false }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = uiState.fileName.ifBlank { "Đọc tài liệu PDF" },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (uiState.totalPages > 0) {
                            Text(
                                text = "Trang ${uiState.currentPage} / ${uiState.totalPages}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Trở về")
                    }
                },
                actions = {
                    if (uiState.totalPages > 0) {
                        val currentUri = uiState.selectedUri
                        if (onEditPdf != null && currentUri != null) {
                            IconButton(onClick = { onEditPdf(currentUri) }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Chỉnh sửa PDF")
                            }
                        }
                        IconButton(onClick = { showJumpDialog = true }) {
                            Icon(Icons.Rounded.Numbers, contentDescription = "Nhảy đến trang")
                        }
                    }
                    IconButton(onClick = { filePicker.launch("application/pdf") }) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = "Chọn tệp PDF")
                    }
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Menu")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            when {
                uiState.isLoading -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Đang nạp tài liệu PDF...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                uiState.totalPages == 0 -> {
                    AppEmptyState(
                        title = "Chưa chọn tài liệu PDF",
                        description = "Vui lòng chọn tệp PDF để bắt đầu xem và đọc tài liệu.",
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        buttonText = "Mở tệp PDF",
                        onButtonClick = { filePicker.launch("application/pdf") }
                    )
                }

                else -> {
                    val configuration = LocalConfiguration.current
                    val density = LocalDensity.current
                    val baseWidthPx = remember(configuration.screenWidthDp, density.density) {
                        (configuration.screenWidthDp * density.density).toInt().coerceIn(720, 1440)
                    }
                    var renderWidthPx by remember(baseWidthPx) { mutableIntStateOf(baseWidthPx) }

                    LaunchedEffect(uiState.scale, baseWidthPx) {
                        if (uiState.scale <= 1.5f) {
                            renderWidthPx = baseWidthPx
                        } else {
                            delay(200)
                            renderWidthPx = (baseWidthPx * uiState.scale).toInt().coerceIn(baseWidthPx, 2400)
                        }
                    }

                    LaunchedEffect(uiState.sessionId, uiState.currentPage, baseWidthPx) {
                        if (uiState.totalPages > 0) {
                            readerViewModel.prefetchAround(uiState.currentPage - 1, baseWidthPx)
                        }
                    }

                    ReaderContentView(
                        uiState = uiState,
                        renderWidthPx = renderWidthPx,
                        getCachedPage = readerViewModel::getCachedPage,
                        loadPageBitmap = readerViewModel::loadPageBitmap,
                        getPageAspectRatio = readerViewModel::getPageAspectRatio,
                        onPageChange = { readerViewModel.updateCurrentPage(it) },
                        onScaleChange = { readerViewModel.updateScale(it) },
                        onResetScale = { readerViewModel.resetZoom() },
                        onModeChange = { readerViewModel.setTransitionMode(it) },
                        onZoomIn = { readerViewModel.zoomIn() },
                        onZoomOut = { readerViewModel.zoomOut() },
                        onOpenJumpDialog = { showJumpDialog = true },
                        showSlider = showSlider,
                        onToggleSlider = { showSlider = !showSlider }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderContentView(
    uiState: ReaderUiState,
    renderWidthPx: Int,
    getCachedPage: (Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int) -> Bitmap?,
    getPageAspectRatio: (Int) -> Float,
    onPageChange: (Int) -> Unit,
    onScaleChange: (Float) -> Unit,
    onResetScale: () -> Unit,
    onModeChange: (PageTransitionMode) -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onOpenJumpDialog: () -> Unit,
    showSlider: Boolean,
    onToggleSlider: () -> Unit
) {
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var isMenuExpanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Outside click overlay to dismiss menu when expanded
        if (isMenuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        isMenuExpanded = false
                    }
            )
        }

        // Main Viewport supporting Pinch-To-Zoom and Pan
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(uiState.scale) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (uiState.scale * zoom).coerceIn(0.5f, 4.0f)
                        onScaleChange(newScale)
                        if (newScale > 1.05f) {
                            panOffset += pan
                        } else {
                            panOffset = Offset.Zero
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (uiState.scale != 1.0f) {
                                onResetScale()
                                panOffset = Offset.Zero
                            } else {
                                onScaleChange(2.0f)
                            }
                        },
                        onTap = {
                            if (isMenuExpanded) {
                                isMenuExpanded = false
                            }
                        }
                    )
                }
                .graphicsLayer {
                    scaleX = uiState.scale
                    scaleY = uiState.scale
                    translationX = panOffset.x
                    translationY = panOffset.y
                },
            contentAlignment = Alignment.Center
        ) {
            when (uiState.transitionMode) {
                PageTransitionMode.VERTICAL_SCROLL -> {
                    VerticalScrollReaderView(
                        uiState = uiState,
                        renderWidthPx = renderWidthPx,
                        getCachedPage = getCachedPage,
                        loadPageBitmap = loadPageBitmap,
                        getPageAspectRatio = getPageAspectRatio,
                        onPageChange = onPageChange
                    )
                }

                PageTransitionMode.BUTTON_NAV -> {
                    ButtonNavReaderView(
                        uiState = uiState,
                        renderWidthPx = renderWidthPx,
                        getCachedPage = getCachedPage,
                        loadPageBitmap = loadPageBitmap
                    )
                }

                PageTransitionMode.HORIZONTAL_PAGER -> {
                    HorizontalPagerReaderView(
                        uiState = uiState,
                        renderWidthPx = renderWidthPx,
                        getCachedPage = getCachedPage,
                        loadPageBitmap = loadPageBitmap,
                        onPageChange = onPageChange
                    )
                }
            }
        }

        // Fixed Screen-Bound Page Turn Buttons (Only in BUTTON_NAV mode)
        if (uiState.transitionMode == PageTransitionMode.BUTTON_NAV) {
            // Fixed Prev Button on Left Screen Edge
            IconButton(
                onClick = { onPageChange(uiState.currentPage - 1) },
                enabled = uiState.currentPage > 1,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Trang trước",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                )
            }

            // Fixed Next Button on Right Screen Edge
            IconButton(
                onClick = { onPageChange(uiState.currentPage + 1) },
                enabled = uiState.currentPage < uiState.totalPages,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Trang sau",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                )
            }
        }

        // Floating Setting Controls Overlay
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            if (!isMenuExpanded) {
                FloatingActionButton(
                    onClick = { isMenuExpanded = true },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Cài đặt & Chế độ xem"
                    )
                }
            } else {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut()
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    ) {
                        // Zoom Slider Bar if Toggled
                        AnimatedVisibility(
                            visible = showSlider,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 6.dp,
                                shadowElevation = 8.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Zoom:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Slider(
                                        value = uiState.scale,
                                        onValueChange = onScaleChange,
                                        valueRange = 0.5f..4.0f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${(uiState.scale * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Bottom Settings Toolbar Card
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.98f),
                            tonalElevation = 8.dp,
                            shadowElevation = 12.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Header Row with Title & Close Icon
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Cài đặt đọc PDF",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                    IconButton(
                                        onClick = { isMenuExpanded = false },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Đóng menu"
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                // Row 1: Page Transition Mode Chips
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = uiState.transitionMode == PageTransitionMode.VERTICAL_SCROLL,
                                        onClick = { onModeChange(PageTransitionMode.VERTICAL_SCROLL) },
                                        label = { Text("Cuộn", fontSize = 11.sp) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.SwapVert,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors()
                                    )
                                    FilterChip(
                                        selected = uiState.transitionMode == PageTransitionMode.BUTTON_NAV,
                                        onClick = { onModeChange(PageTransitionMode.BUTTON_NAV) },
                                        label = { Text("Nhấn nút", fontSize = 11.sp) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.TouchApp,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors()
                                    )
                                    FilterChip(
                                        selected = uiState.transitionMode == PageTransitionMode.HORIZONTAL_PAGER,
                                        onClick = { onModeChange(PageTransitionMode.HORIZONTAL_PAGER) },
                                        label = { Text("Vuốt ngang", fontSize = 11.sp) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.SwapHoriz,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors()
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Row 2: Page Indicator & Zoom Controls
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Clickable Page Badge
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.clickable { onOpenJumpDialog() }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ViewList,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${uiState.currentPage} / ${uiState.totalPages}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }

                                    // Zoom percentage button (Toggles slider)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier.clickable { onToggleSlider() }
                                    ) {
                                        Text(
                                            text = "${(uiState.scale * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }

                                    // Zoom In, Zoom Out & Reset Buttons
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = onZoomOut,
                                            enabled = uiState.scale > 0.5f,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Rounded.Remove, contentDescription = "Thu nhỏ")
                                        }
                                        IconButton(
                                            onClick = onResetScale,
                                            enabled = uiState.scale != 1.0f,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Rounded.AspectRatio, contentDescription = "Vừa màn hình")
                                        }
                                        IconButton(
                                            onClick = onZoomIn,
                                            enabled = uiState.scale < 4.0f,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "Phóng to")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalScrollReaderView(
    uiState: ReaderUiState,
    renderWidthPx: Int,
    getCachedPage: (Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int) -> Bitmap?,
    getPageAspectRatio: (Int) -> Float,
    onPageChange: (Int) -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (uiState.currentPage - 1).coerceAtLeast(0))
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(uiState.currentPage) {
        val targetIndex = (uiState.currentPage - 1).coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0))
        val firstVisible = listState.firstVisibleItemIndex
        if (firstVisible != targetIndex) {
            coroutineScope.launch {
                if (abs(targetIndex - firstVisible) > 5) {
                    listState.scrollToItem(targetIndex)
                } else {
                    listState.animateScrollToItem(targetIndex)
                }
            }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { visibleIndex ->
            onPageChange(visibleIndex + 1)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            count = uiState.totalPages,
            key = { index -> "${uiState.sessionId}_$index" }
        ) { index ->
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(8.dp)
                    )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LazyPdfPageImage(
                        sessionId = uiState.sessionId,
                        pageIndex = index,
                        targetWidthPx = renderWidthPx,
                        aspectRatio = getPageAspectRatio(index),
                        contentDescription = "Trang ${index + 1}",
                        getCachedBitmap = getCachedPage,
                        loadBitmap = loadPageBitmap,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Trang ${index + 1}",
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
private fun ButtonNavReaderView(
    uiState: ReaderUiState,
    renderWidthPx: Int,
    getCachedPage: (Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int) -> Bitmap?
) {
    val currentPageIndex = (uiState.currentPage - 1).coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0))

    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.totalPages > 0) {
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier
                    .padding(16.dp)
                    .align(Alignment.Center)
            ) {
                LazyPdfPageImage(
                    sessionId = uiState.sessionId,
                    pageIndex = currentPageIndex,
                    targetWidthPx = renderWidthPx,
                    contentDescription = "Trang ${uiState.currentPage}",
                    getCachedBitmap = getCachedPage,
                    loadBitmap = loadPageBitmap,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun HorizontalPagerReaderView(
    uiState: ReaderUiState,
    renderWidthPx: Int,
    getCachedPage: (Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int) -> Bitmap?,
    onPageChange: (Int) -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = (uiState.currentPage - 1).coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0)),
        pageCount = { uiState.totalPages }
    )
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(uiState.currentPage) {
        if (pagerState.currentPage + 1 != uiState.currentPage) {
            coroutineScope.launch {
                pagerState.animateScrollToPage((uiState.currentPage - 1).coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0)))
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { index ->
            onPageChange(index + 1)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
        pageSpacing = 16.dp
    ) { pageIndex ->
        Card(
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxSize()
        ) {
            LazyPdfPageImage(
                sessionId = uiState.sessionId,
                pageIndex = pageIndex,
                targetWidthPx = renderWidthPx,
                contentDescription = "Trang ${pageIndex + 1}",
                getCachedBitmap = getCachedPage,
                loadBitmap = loadPageBitmap,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Preview(name = "Reader Screen Loaded", showBackground = true)
@Composable
private fun ReaderScreenPreview() {
    DocForgePDFTheme {
        ReaderContentView(
            uiState = ReaderUiState(
                fileName = "DocForge_Sample.pdf",
                currentPage = 3,
                totalPages = 12,
                scale = 1.25f,
                transitionMode = PageTransitionMode.VERTICAL_SCROLL
            ),
            renderWidthPx = 1080,
            getCachedPage = { _, _ -> null },
            loadPageBitmap = { _, _ -> null },
            getPageAspectRatio = { 0.707f },
            onPageChange = {},
            onScaleChange = {},
            onResetScale = {},
            onModeChange = {},
            onZoomIn = {},
            onZoomOut = {},
            onOpenJumpDialog = {},
            showSlider = false,
            onToggleSlider = {}
        )
    }
}
