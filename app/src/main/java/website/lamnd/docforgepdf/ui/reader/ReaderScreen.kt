package website.lamnd.docforgepdf.ui.reader

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import website.lamnd.docforgepdf.core.pdf.PdfNormalizedRect
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.component.LazyPdfPageImage
import website.lamnd.docforgepdf.ui.common.dialog.AppErrorDialog
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("ConfigurationScreenWidthHeight")
@Composable
fun ReaderScreen(
    readerViewModel: ReaderViewModel = viewModel(),
    initialUri: Uri? = null,
    onBack: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onEditPdf: ((Uri) -> Unit)? = null
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val uiState by readerViewModel.uiState.collectAsStateWithLifecycle()

    var showJumpDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var isChromeVisible by rememberSaveable { mutableStateOf(true) }
    var showImmersivePagePill by remember { mutableStateOf(false) }

    LaunchedEffect(initialUri) {
        initialUri?.let { uri ->
            readerViewModel.loadFile(context, uri)
        }
    }

    LaunchedEffect(uiState.currentPage, isChromeVisible, uiState.totalPages) {
        if (!isChromeVisible && uiState.totalPages > 0) {
            showImmersivePagePill = true
            delay(1500.milliseconds)
            showImmersivePagePill = false
        } else {
            showImmersivePagePill = false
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

    ReaderSettingsSheet(
        show = showSettingsSheet,
        uiState = uiState,
        onDismiss = { showSettingsSheet = false },
        onModeChange = { readerViewModel.setTransitionMode(it) },
        onFitModeChange = { readerViewModel.setFitMode(it) },
        onRotationChange = { readerViewModel.setRotationDegrees(it) },
        onScaleSliderChange = { readerViewModel.setZoomFromSlider(it) },
        onResetZoom = { readerViewModel.resetZoom() }
    )

    val canvasBackground = if (isSystemInDarkTheme()) Color(0xFF16191F) else Color(0xFFE6EAF0)
    val density = LocalDensity.current
    val baseWidthPx = remember(configuration.screenWidthDp, density.density) {
        (configuration.screenWidthDp * density.density).toInt().coerceIn(720, 1440)
    }
    var renderWidthPx by remember(baseWidthPx) { mutableIntStateOf(baseWidthPx) }

    LaunchedEffect(uiState.scale, baseWidthPx) {
        if (uiState.scale <= 1.5f) {
            renderWidthPx = baseWidthPx
        } else {
            delay(200.milliseconds)
            renderWidthPx = (baseWidthPx * uiState.scale).toInt().coerceIn(baseWidthPx, 2800)
        }
    }

    LaunchedEffect(uiState.sessionId, uiState.currentPage, uiState.rotationDegrees, baseWidthPx) {
        if (uiState.totalPages > 0) {
            readerViewModel.prefetchAround(
                pageIndex0Based = uiState.currentPage - 1,
                targetWidthPx = baseWidthPx,
                rotationDegrees = uiState.rotationDegrees
            )
        }
    }

    val zoomState = rememberReaderZoomState(
        uiState.sessionId,
        uiState.transitionMode,
        uiState.rotationDegrees
    )

    LaunchedEffect(uiState.zoomCommand?.token) {
        val cmd = uiState.zoomCommand ?: return@LaunchedEffect
        if (cmd.animate) {
            zoomState.animateToScale(cmd.targetScale)
        } else {
            zoomState.snapToScale(cmd.targetScale)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasBackground)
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
                ReaderContentView(
                    uiState = uiState,
                    zoomState = zoomState,
                    renderWidthPx = renderWidthPx,
                    isChromeVisible = isChromeVisible,
                    getCachedPage = readerViewModel::getCachedPage,
                    loadPageBitmap = readerViewModel::loadPageBitmap,
                    loadPageRegion = readerViewModel::loadPageRegion,
                    ensurePageDimension = readerViewModel::ensurePageDimension,
                    getEffectivePageAspectRatio = { index ->
                        readerViewModel.getEffectivePageAspectRatio(index, uiState)
                    },
                    onVisiblePageChanged = readerViewModel::onVisiblePageChanged,
                    onGoToPreviousPage = readerViewModel::goToPreviousPage,
                    onGoToNextPage = readerViewModel::goToNextPage,
                    onLiveScaleChanged = readerViewModel::onGestureScaleChanged,
                    onSingleTap = { isChromeVisible = !isChromeVisible }
                )
            }
        }

        // Top Bar Overlay (always visible when loading/empty so user can navigate back or pick file)
        ReaderTopBarOverlay(
            visible = isChromeVisible || uiState.totalPages == 0 || uiState.isLoading,
            fileName = uiState.fileName,
            currentPage = uiState.currentPage,
            totalPages = uiState.totalPages,
            canEdit = onEditPdf != null && uiState.selectedUri != null,
            onBack = {
                if (uiState.totalPages == 0) {
                    onBack()
                } else {
                    readerViewModel.clear()
                }
            },
            onEditPdf = {
                val uri = uiState.selectedUri
                if (onEditPdf != null && uri != null) onEditPdf(uri)
            },
            onOpenJumpDialog = { showJumpDialog = true },
            onPickFile = { filePicker.launch("application/pdf") },
            onOpenDrawer = onOpenDrawer,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Zoom badge pill
        if (uiState.totalPages > 0) {
            ReaderZoomBadgeOverlay(
                scale = zoomState.scale,
                isGestureActive = zoomState.isGestureActive,
                isChromeVisible = isChromeVisible,
                onResetZoom = { readerViewModel.resetZoom() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (isChromeVisible) 70.dp else 12.dp)
            )
        }

        // Bottom HUD Overlay
        ReaderBottomHudOverlay(
            visible = isChromeVisible && uiState.totalPages > 0 && !uiState.isLoading,
            uiState = uiState,
            isLandscape = isLandscape,
            onScrubCommit = { targetPage ->
                readerViewModel.jumpToPage(
                    targetPage,
                    smooth = false
                )
            },
            onOpenJumpDialog = { showJumpDialog = true },
            onToggleFitMode = { readerViewModel.toggleFitMode() },
            onRotateClockwise = { readerViewModel.rotateClockwise() },
            onZoomOut = { readerViewModel.zoomOut() },
            onResetZoom = { readerViewModel.resetZoom() },
            onZoomIn = { readerViewModel.zoomIn() },
            onOpenSettingsSheet = { showSettingsSheet = true },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Brief page pill when scrolling in immersive mode
        ReaderImmersivePagePill(
            visible = showImmersivePagePill && !isChromeVisible,
            currentPage = uiState.currentPage,
            totalPages = uiState.totalPages,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
        )
    }
}

@Composable
private fun ReaderContentView(
    uiState: ReaderUiState,
    zoomState: ReaderZoomState,
    renderWidthPx: Int,
    isChromeVisible: Boolean,
    getCachedPage: (Int, Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int, Int) -> Bitmap?,
    loadPageRegion: suspend (Int, PdfNormalizedRect, Int, Int, Int) -> Bitmap?,
    ensurePageDimension: suspend (Int) -> Float,
    getEffectivePageAspectRatio: (Int) -> Float,
    onVisiblePageChanged: (Int) -> Unit,
    onGoToPreviousPage: () -> Unit,
    onGoToNextPage: () -> Unit,
    onLiveScaleChanged: (Float) -> Unit,
    onSingleTap: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        when (uiState.transitionMode) {
            PageTransitionMode.VERTICAL_SCROLL -> {
                VerticalScrollReaderView(
                    uiState = uiState,
                    zoomState = zoomState,
                    renderWidthPx = renderWidthPx,
                    getCachedPage = getCachedPage,
                    loadPageBitmap = loadPageBitmap,
                    ensurePageDimension = ensurePageDimension,
                    getEffectivePageAspectRatio = getEffectivePageAspectRatio,
                    onVisiblePageChanged = onVisiblePageChanged,
                    onLiveScaleChanged = onLiveScaleChanged,
                    onSingleTap = onSingleTap
                )
            }

            PageTransitionMode.HORIZONTAL_PAGER -> {
                HorizontalPagerReaderView(
                    uiState = uiState,
                    zoomState = zoomState,
                    renderWidthPx = renderWidthPx,
                    getCachedPage = getCachedPage,
                    loadPageBitmap = loadPageBitmap,
                    loadPageRegion = loadPageRegion,
                    ensurePageDimension = ensurePageDimension,
                    getEffectivePageAspectRatio = getEffectivePageAspectRatio,
                    onVisiblePageChanged = onVisiblePageChanged,
                    onLiveScaleChanged = onLiveScaleChanged,
                    onSingleTap = onSingleTap
                )
            }

            PageTransitionMode.BUTTON_NAV -> {
                ButtonNavReaderView(
                    uiState = uiState,
                    zoomState = zoomState,
                    renderWidthPx = renderWidthPx,
                    isChromeVisible = isChromeVisible,
                    getCachedPage = getCachedPage,
                    loadPageBitmap = loadPageBitmap,
                    loadPageRegion = loadPageRegion,
                    ensurePageDimension = ensurePageDimension,
                    getEffectivePageAspectRatio = getEffectivePageAspectRatio,
                    onGoToPreviousPage = onGoToPreviousPage,
                    onGoToNextPage = onGoToNextPage,
                    onLiveScaleChanged = onLiveScaleChanged,
                    onSingleTap = onSingleTap
                )
            }
        }
    }
}

@Composable
private fun VerticalScrollReaderView(
    uiState: ReaderUiState,
    zoomState: ReaderZoomState,
    renderWidthPx: Int,
    getCachedPage: (Int, Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int, Int) -> Bitmap?,
    ensurePageDimension: suspend (Int) -> Float,
    getEffectivePageAspectRatio: (Int) -> Float,
    onVisiblePageChanged: (Int) -> Unit,
    onLiveScaleChanged: (Float) -> Unit,
    onSingleTap: () -> Unit
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (uiState.currentPage - 1).coerceAtLeast(0)
    )
    val density = LocalDensity.current

    LaunchedEffect(uiState.navigationRequest?.token) {
        val request = uiState.navigationRequest ?: return@LaunchedEffect
        val targetIndex =
            (request.targetPage - 1).coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0))
        val currentIndex = listState.firstVisibleItemIndex
        if (currentIndex != targetIndex || listState.firstVisibleItemScrollOffset != 0) {
            if (!request.smooth || abs(targetIndex - currentIndex) > 5) {
                listState.scrollToItem(targetIndex)
            } else {
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val vpStart = info.viewportStartOffset
            val vpEnd = info.viewportEndOffset
            val items = info.visibleItemsInfo
            if (items.isEmpty()) {
                -1
            } else {
                var bestIndex = items.first().index
                var bestOverlap = -1
                for (item in items) {
                    val itemStart = item.offset
                    val itemEnd = item.offset + item.size
                    val overlap = max(0, min(itemEnd, vpEnd) - max(itemStart, vpStart))
                    if (overlap > bestOverlap) {
                        bestOverlap = overlap
                        bestIndex = item.index
                    }
                }
                bestIndex
            }
        }
            .distinctUntilChanged()
            .collect { visibleIndex ->
                if (visibleIndex >= 0) {
                    onVisiblePageChanged(visibleIndex + 1)
                }
            }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val vpWidthPx = constraints.maxWidth.toFloat()
        val vpHeightPx = constraints.maxHeight.toFloat()
        val horizontalPadDp = 12.dp
        val verticalPadDp = 12.dp
        val horizontalPadPx = with(density) { horizontalPadDp.toPx() }
        val verticalPadPx = with(density) { verticalPadDp.toPx() }

        ReaderZoomableViewport(
            zoomState = zoomState,
            contentWidthPx = vpWidthPx,
            contentHeightPx = vpHeightPx,
            isVerticalScrollMode = true,
            verticalScrollDispatch = { deltaUnscaled -> listState.dispatchRawDelta(deltaUnscaled) },
            onLiveScaleChanged = onLiveScaleChanged,
            onSingleTap = onSingleTap,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = horizontalPadDp,
                    end = horizontalPadDp,
                    top = 80.dp,
                    bottom = 120.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    count = uiState.totalPages,
                    key = { index -> "${uiState.sessionId}_$index" }
                ) { index ->
                    LaunchedEffect(uiState.sessionId, index) {
                        ensurePageDimension(index)
                    }

                    val effectiveAspect = getEffectivePageAspectRatio(index)
                    val safeAspect = effectiveAspect.coerceIn(0.15f, 6.0f)
                    val itemWidthPx = when (uiState.fitMode) {
                        ReaderFitMode.FIT_WIDTH -> (vpWidthPx - horizontalPadPx * 2f).coerceAtLeast(
                            1f
                        )

                        ReaderFitMode.FIT_PAGE -> {
                            val availW = (vpWidthPx - horizontalPadPx * 2f).coerceAtLeast(1f)
                            val availH = (vpHeightPx - verticalPadPx * 2f).coerceAtLeast(1f)
                            if (availW / availH > safeAspect) availH * safeAspect else availW
                        }
                    }
                    val itemHeightPx = itemWidthPx / safeAspect
                    val itemWidthDp = with(density) { itemWidthPx.toDp() }
                    val itemHeightDp = with(density) { itemHeightPx.toDp() }

                    Surface(
                        shadowElevation = 6.dp,
                        shape = RoundedCornerShape(4.dp),
                        color = Color.White,
                        modifier = Modifier.size(width = itemWidthDp, height = itemHeightDp)
                    ) {
                        LazyPdfPageImage(
                            sessionId = uiState.sessionId,
                            pageIndex = index,
                            targetWidthPx = renderWidthPx,
                            aspectRatio = null,
                            contentDescription = "Trang ${index + 1}",
                            getCachedBitmap = { pIdx, wPx ->
                                getCachedPage(pIdx, wPx, uiState.rotationDegrees)
                            },
                            loadBitmap = { pIdx, wPx ->
                                loadPageBitmap(pIdx, wPx, uiState.rotationDegrees)
                            },
                            contentScale = ContentScale.FillBounds,
                            renderKey = uiState.rotationDegrees,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HorizontalPagerReaderView(
    uiState: ReaderUiState,
    zoomState: ReaderZoomState,
    renderWidthPx: Int,
    getCachedPage: (Int, Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int, Int) -> Bitmap?,
    loadPageRegion: suspend (Int, PdfNormalizedRect, Int, Int, Int) -> Bitmap?,
    ensurePageDimension: suspend (Int) -> Float,
    getEffectivePageAspectRatio: (Int) -> Float,
    onVisiblePageChanged: (Int) -> Unit,
    onLiveScaleChanged: (Float) -> Unit,
    onSingleTap: () -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = (uiState.currentPage - 1).coerceIn(
            0,
            (uiState.totalPages - 1).coerceAtLeast(0)
        ),
        pageCount = { uiState.totalPages }
    )
    val density = LocalDensity.current

    LaunchedEffect(uiState.navigationRequest?.token) {
        val request = uiState.navigationRequest ?: return@LaunchedEffect
        val targetIndex =
            (request.targetPage - 1).coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0))
        if (pagerState.currentPage != targetIndex) {
            if (request.smooth && abs(targetIndex - pagerState.currentPage) <= 3) {
                pagerState.animateScrollToPage(targetIndex)
            } else {
                pagerState.scrollToPage(targetIndex)
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                zoomState.resetImmediate()
                onLiveScaleChanged(ReaderViewportMath.MIN_SCALE)
                onVisiblePageChanged(settled + 1)
            }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val vpWidthPx = constraints.maxWidth.toFloat()
        val vpHeightPx = constraints.maxHeight.toFloat()
        val padPx = with(density) { 12.dp.toPx() }

        val activePageIndex =
            pagerState.currentPage.coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0))
        val activeAspect = getEffectivePageAspectRatio(activePageIndex)
        val activePageRect = remember(vpWidthPx, vpHeightPx, activeAspect, uiState.fitMode, padPx) {
            ReaderViewportMath.computeFittedPageRect(
                viewportWidth = vpWidthPx,
                viewportHeight = vpHeightPx,
                effectiveAspectRatio = activeAspect,
                fitMode = uiState.fitMode,
                horizontalPaddingPx = padPx,
                verticalPaddingPx = padPx
            )
        }

        ReaderZoomableViewport(
            zoomState = zoomState,
            contentWidthPx = activePageRect.width,
            contentHeightPx = activePageRect.height,
            isVerticalScrollMode = false,
            verticalScrollDispatch = null,
            onLiveScaleChanged = onLiveScaleChanged,
            onSingleTap = onSingleTap,
            modifier = Modifier.fillMaxSize()
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !zoomState.isZoomed,
                pageSpacing = 16.dp,
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                LaunchedEffect(uiState.sessionId, pageIndex) {
                    ensurePageDimension(pageIndex)
                }

                val effectiveAspect = getEffectivePageAspectRatio(pageIndex)
                val pageRect =
                    remember(vpWidthPx, vpHeightPx, effectiveAspect, uiState.fitMode, padPx) {
                        ReaderViewportMath.computeFittedPageRect(
                            viewportWidth = vpWidthPx,
                            viewportHeight = vpHeightPx,
                            effectiveAspectRatio = effectiveAspect,
                            fitMode = uiState.fitMode,
                            horizontalPaddingPx = padPx,
                            verticalPaddingPx = padPx
                        )
                    }
                val pageWidthDp = with(density) { pageRect.width.toDp() }
                val pageHeightDp = with(density) { pageRect.height.toDp() }

                Box(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        shadowElevation = 6.dp,
                        shape = RoundedCornerShape(4.dp),
                        color = Color.White,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    pageRect.left.roundToInt(),
                                    pageRect.top.roundToInt()
                                )
                            }
                            .size(width = pageWidthDp, height = pageHeightDp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyPdfPageImage(
                                sessionId = uiState.sessionId,
                                pageIndex = pageIndex,
                                targetWidthPx = renderWidthPx,
                                aspectRatio = null,
                                contentDescription = "Trang ${pageIndex + 1}",
                                getCachedBitmap = { pIdx, wPx ->
                                    getCachedPage(pIdx, wPx, uiState.rotationDegrees)
                                },
                                loadBitmap = { pIdx, wPx ->
                                    loadPageBitmap(pIdx, wPx, uiState.rotationDegrees)
                                },
                                contentScale = ContentScale.FillBounds,
                                renderKey = uiState.rotationDegrees,
                                modifier = Modifier.fillMaxSize()
                            )

                            if (pageIndex == pagerState.currentPage) {
                                CrispZoomTileOverlay(
                                    sessionId = uiState.sessionId,
                                    pageIndex = pageIndex,
                                    rotationDegrees = uiState.rotationDegrees,
                                    zoomState = zoomState,
                                    pageRect = pageRect,
                                    loadPageRegion = loadPageRegion,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ButtonNavReaderView(
    uiState: ReaderUiState,
    zoomState: ReaderZoomState,
    renderWidthPx: Int,
    isChromeVisible: Boolean,
    getCachedPage: (Int, Int, Int) -> Bitmap?,
    loadPageBitmap: suspend (Int, Int, Int) -> Bitmap?,
    loadPageRegion: suspend (Int, PdfNormalizedRect, Int, Int, Int) -> Bitmap?,
    ensurePageDimension: suspend (Int) -> Float,
    getEffectivePageAspectRatio: (Int) -> Float,
    onGoToPreviousPage: () -> Unit,
    onGoToNextPage: () -> Unit,
    onLiveScaleChanged: (Float) -> Unit,
    onSingleTap: () -> Unit
) {
    val currentPageIndex =
        (uiState.currentPage - 1).coerceIn(0, (uiState.totalPages - 1).coerceAtLeast(0))
    val density = LocalDensity.current

    LaunchedEffect(uiState.sessionId, currentPageIndex) {
        ensurePageDimension(currentPageIndex)
        zoomState.resetImmediate()
        onLiveScaleChanged(ReaderViewportMath.MIN_SCALE)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val vpWidthPx = constraints.maxWidth.toFloat()
        val vpHeightPx = constraints.maxHeight.toFloat()
        val padPx = with(density) { 12.dp.toPx() }
        val effectiveAspect = getEffectivePageAspectRatio(currentPageIndex)
        val pageRect = remember(vpWidthPx, vpHeightPx, effectiveAspect, uiState.fitMode, padPx) {
            ReaderViewportMath.computeFittedPageRect(
                viewportWidth = vpWidthPx,
                viewportHeight = vpHeightPx,
                effectiveAspectRatio = effectiveAspect,
                fitMode = uiState.fitMode,
                horizontalPaddingPx = padPx,
                verticalPaddingPx = padPx
            )
        }
        val pageWidthDp = with(density) { pageRect.width.toDp() }
        val pageHeightDp = with(density) { pageRect.height.toDp() }

        ReaderZoomableViewport(
            zoomState = zoomState,
            contentWidthPx = pageRect.width,
            contentHeightPx = pageRect.height,
            isVerticalScrollMode = false,
            verticalScrollDispatch = null,
            onLiveScaleChanged = onLiveScaleChanged,
            onSingleTap = onSingleTap,
            modifier = Modifier.fillMaxSize()
        ) {
            if (uiState.totalPages > 0) {
                Surface(
                    shadowElevation = 6.dp,
                    shape = RoundedCornerShape(4.dp),
                    color = Color.White,
                    modifier = Modifier
                        .offset { IntOffset(pageRect.left.roundToInt(), pageRect.top.roundToInt()) }
                        .size(width = pageWidthDp, height = pageHeightDp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyPdfPageImage(
                            sessionId = uiState.sessionId,
                            pageIndex = currentPageIndex,
                            targetWidthPx = renderWidthPx,
                            aspectRatio = null,
                            contentDescription = "Trang ${uiState.currentPage}",
                            getCachedBitmap = { pIdx, wPx ->
                                getCachedPage(pIdx, wPx, uiState.rotationDegrees)
                            },
                            loadBitmap = { pIdx, wPx ->
                                loadPageBitmap(pIdx, wPx, uiState.rotationDegrees)
                            },
                            contentScale = ContentScale.FillBounds,
                            renderKey = uiState.rotationDegrees,
                            modifier = Modifier.fillMaxSize()
                        )

                        CrispZoomTileOverlay(
                            sessionId = uiState.sessionId,
                            pageIndex = currentPageIndex,
                            rotationDegrees = uiState.rotationDegrees,
                            zoomState = zoomState,
                            pageRect = pageRect,
                            loadPageRegion = loadPageRegion,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        ReaderEdgePageButtons(
            visible = isChromeVisible && !zoomState.isZoomed && uiState.totalPages > 1,
            canGoPrev = uiState.currentPage > 1,
            canGoNext = uiState.currentPage < uiState.totalPages,
            onPrev = onGoToPreviousPage,
            onNext = onGoToNextPage,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Preview(name = "Reader Screen Portrait", showBackground = true)
@Composable
private fun ReaderScreenPortraitPreview() {
    DocForgePDFTheme {
        val sampleState = ReaderUiState(
            fileName = "BaoCao_TaiChinh_2026.pdf",
            currentPage = 3,
            totalPages = 24,
            scale = 1.25f,
            transitionMode = PageTransitionMode.HORIZONTAL_PAGER,
            fitMode = ReaderFitMode.FIT_PAGE
        )
        Box(modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE6EAF0))) {
            ReaderTopBarOverlay(
                visible = true,
                fileName = sampleState.fileName,
                currentPage = sampleState.currentPage,
                totalPages = sampleState.totalPages,
                canEdit = true,
                onBack = {},
                onEditPdf = {},
                onOpenJumpDialog = {},
                onPickFile = {},
                onOpenDrawer = {},
                modifier = Modifier.align(Alignment.TopCenter)
            )
            ReaderBottomHudOverlay(
                visible = true,
                uiState = sampleState,
                isLandscape = false,
                onScrubCommit = {},
                onOpenJumpDialog = {},
                onToggleFitMode = {},
                onRotateClockwise = {},
                onZoomOut = {},
                onResetZoom = {},
                onZoomIn = {},
                onOpenSettingsSheet = {},
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Preview(
    name = "Reader Screen Landscape",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 800,
    heightDp = 360
)
@Composable
private fun ReaderScreenLandscapePreview() {
    DocForgePDFTheme {
        val sampleState = ReaderUiState(
            fileName = "Presentation_Landscape.pdf",
            currentPage = 2,
            totalPages = 10,
            scale = 2.0f,
            rotationDegrees = 90,
            transitionMode = PageTransitionMode.HORIZONTAL_PAGER,
            fitMode = ReaderFitMode.FIT_PAGE
        )
        Box(modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF16191F))) {
            ReaderTopBarOverlay(
                visible = true,
                fileName = sampleState.fileName,
                currentPage = sampleState.currentPage,
                totalPages = sampleState.totalPages,
                canEdit = false,
                onBack = {},
                onEditPdf = {},
                onOpenJumpDialog = {},
                onPickFile = {},
                onOpenDrawer = {},
                modifier = Modifier.align(Alignment.TopCenter)
            )
            ReaderBottomHudOverlay(
                visible = true,
                uiState = sampleState,
                isLandscape = true,
                onScrubCommit = {},
                onOpenJumpDialog = {},
                onToggleFitMode = {},
                onRotateClockwise = {},
                onZoomOut = {},
                onResetZoom = {},
                onZoomIn = {},
                onOpenSettingsSheet = {},
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}
