package website.lamnd.docforgepdf.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ReaderTopBarOverlay(
    modifier: Modifier = Modifier,
    visible: Boolean,
    fileName: String,
    currentPage: Int,
    totalPages: Int,
    canEdit: Boolean,
    onBack: () -> Unit,
    onEditPdf: () -> Unit,
    onOpenJumpDialog: () -> Unit,
    onPickFile: () -> Unit,
    onOpenDrawer: () -> Unit,
    isReadOnlyMode: Boolean = false
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier.fillMaxWidth()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 3.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {

            TopAppBar(
                title = {
                    ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                        ) {
                            Text(
                                text = fileName.ifBlank { "Đọc tài liệu PDF" },
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = if (totalPages > 0) MaterialTheme.typography.titleMedium else LocalTextStyle.current
                            )
                            if (totalPages > 0) {
                                Text(
                                    text = "Trang $currentPage / $totalPages",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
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
                    if (totalPages > 0) {
                        if (canEdit) {
                            IconButton(onClick = onEditPdf) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Chỉnh sửa PDF"
                                )
                            }
                        }
                        IconButton(onClick = onOpenJumpDialog) {
                            Icon(
                                imageVector = Icons.Rounded.Numbers,
                                contentDescription = "Nhảy đến trang"
                            )
                        }
                    }
                    IconButton(onClick = onPickFile) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Chọn tệp PDF"
                        )
                    }
                    if (!isReadOnlyMode) {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = "Menu"
                            )
                        }
                    }
                }
            )

        }
    }
}

@Composable
fun ReaderZoomBadgeOverlay(
    scale: Float,
    isGestureActive: Boolean,
    isChromeVisible: Boolean,
    onResetZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isZoomed = scale > ReaderViewportMath.ZOOMED_EPSILON
    var autoVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isZoomed, isGestureActive, isChromeVisible, scale) {
        if (!isZoomed) {
            autoVisible = false
        } else if (isGestureActive || isChromeVisible) {
            autoVisible = true
        } else {
            autoVisible = true
            delay(2000.milliseconds)
            autoVisible = false
        }
    }

    AnimatedVisibility(
        visible = autoVisible,
        enter = fadeIn() + scaleIn(initialScale = 0.9f),
        exit = fadeOut() + scaleOut(targetScale = 0.9f),
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 6.dp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onResetZoom)
        ) {
            ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                Text(
                    text = "${(scale * 100).roundToInt()}%  •  Đặt lại",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
fun ReaderBottomHudOverlay(
    visible: Boolean,
    uiState: ReaderUiState,
    isLandscape: Boolean,
    onScrubCommit: (targetPage: Int) -> Unit,
    onOpenJumpDialog: () -> Unit,
    onToggleFitMode: () -> Unit,
    onRotateClockwise: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onZoomIn: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember(uiState.currentPage, uiState.totalPages) {
        mutableFloatStateOf(
            uiState.currentPage.toFloat()
                .coerceIn(1f, uiState.totalPages.coerceAtLeast(1).toFloat())
        )
    }

    AnimatedVisibility(
        visible = visible && uiState.totalPages > 0,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = if (isLandscape) 6.dp else 12.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxWidth()
            ) {
                // Floating page preview bubble while dragging scrubber
                AnimatedVisibility(
                    visible = isScrubbing && uiState.totalPages > 1,
                    enter = fadeIn() + scaleIn(initialScale = 0.85f),
                    exit = fadeOut() + scaleOut(targetScale = 0.85f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shadowElevation = 6.dp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                            Text(
                                text = "Trang ${
                                    scrubValue.roundToInt().coerceIn(1, uiState.totalPages)
                                } / ${uiState.totalPages}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    tonalElevation = 6.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isLandscape) 10.dp else 12.dp,
                                vertical = if (isLandscape) 4.dp else 8.dp
                            )
                    ) {
                        // Guard strictly: Compose Slider crashes if valueRange start == end (1f..1f)
                        if (uiState.totalPages > 1) {
                            val sliderValue = if (isScrubbing) {
                                scrubValue
                            } else {
                                uiState.currentPage.toFloat()
                                    .coerceIn(1f, uiState.totalPages.toFloat())
                            }
                            val pageSliderState = remember(uiState.totalPages) {
                                SliderState(
                                    value = sliderValue,
                                    trackRange = 1f..uiState.totalPages.toFloat()
                                )
                            }
                            pageSliderState.value = sliderValue
                            Slider(
                                state = pageSliderState,
                                onValueChange = { value ->
                                    isScrubbing = true
                                    scrubValue = value
                                },
                                onValueChangeFinished = {
                                    val target =
                                        scrubValue.roundToInt().coerceIn(1, uiState.totalPages)
                                    isScrubbing = false
                                    onScrubCommit(target)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isLandscape) 26.dp else 32.dp)
                            )
                        }

                        ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .widthIn(min = maxWidth),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Page badge
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(onClick = onOpenJumpDialog)
                                    ) {
                                        Text(
                                            text = "${uiState.currentPage} / ${uiState.totalPages}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(
                                                horizontal = if (isLandscape) 8.dp else 10.dp,
                                                vertical = if (isLandscape) 4.dp else 6.dp
                                            )
                                        )
                                    }

                                    // Fit mode & Rotate quick buttons
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val isFitPage = uiState.fitMode == ReaderFitMode.FIT_PAGE
                                        IconButton(
                                            onClick = onToggleFitMode,
                                            modifier = Modifier.size(if (isLandscape) 34.dp else 38.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isFitPage) Icons.Rounded.FitScreen else Icons.Rounded.AspectRatio,
                                                contentDescription = uiState.fitMode.label,
                                                tint = if (isFitPage) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }

                                        Box(contentAlignment = Alignment.Center) {
                                            IconButton(
                                                onClick = onRotateClockwise,
                                                modifier = Modifier.size(if (isLandscape) 34.dp else 38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                                                    contentDescription = "Xoay 90°",
                                                    tint = if (uiState.rotationDegrees != 0) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                            if (uiState.rotationDegrees != 0) {
                                                Text(
                                                    text = "${uiState.rotationDegrees}°",
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(end = 2.dp, bottom = 1.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Zoom controls
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = onZoomOut,
                                            enabled = uiState.scale > ReaderViewportMath.MIN_SCALE + 0.01f,
                                            modifier = Modifier.size(if (isLandscape) 32.dp else 36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Remove,
                                                contentDescription = "Thu nhỏ",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(onClick = onResetZoom)
                                        ) {
                                            Text(
                                                text = "${(uiState.scale * 100).roundToInt()}%",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(
                                                    horizontal = 7.dp,
                                                    vertical = 4.dp
                                                )
                                            )
                                        }
                                        IconButton(
                                            onClick = onZoomIn,
                                            enabled = uiState.scale < ReaderViewportMath.MAX_SCALE - 0.01f,
                                            modifier = Modifier.size(if (isLandscape) 32.dp else 36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Phóng to",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    // More settings button
                                    IconButton(
                                        onClick = onOpenSettingsSheet,
                                        modifier = Modifier.size(if (isLandscape) 34.dp else 38.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = "Cài đặt đọc"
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderSettingsSheet(
    show: Boolean,
    uiState: ReaderUiState,
    onDismiss: () -> Unit,
    onModeChange: (PageTransitionMode) -> Unit,
    onFitModeChange: (ReaderFitMode) -> Unit,
    onRotationChange: (Int) -> Unit,
    onScaleSliderChange: (Float) -> Unit,
    onResetZoom: () -> Unit
) {
    if (!show) return

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = "Cài đặt đọc PDF",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Section 1: Transition mode
            Text(
                text = "Chế độ chuyển trang",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = uiState.transitionMode == PageTransitionMode.VERTICAL_SCROLL,
                    onClick = { onModeChange(PageTransitionMode.VERTICAL_SCROLL) },
                    label = { Text("Cuộn dọc", maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.SwapVert,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = uiState.transitionMode == PageTransitionMode.HORIZONTAL_PAGER,
                    onClick = { onModeChange(PageTransitionMode.HORIZONTAL_PAGER) },
                    label = { Text("Vuốt ngang", maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = uiState.transitionMode == PageTransitionMode.BUTTON_NAV,
                    onClick = { onModeChange(PageTransitionMode.BUTTON_NAV) },
                    label = { Text("Nhấn nút", maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.TouchApp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

            // Section 2: Fit mode & Rotation
            Text(
                text = "Khớp khung & Xoay trang",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = uiState.fitMode == ReaderFitMode.FIT_PAGE,
                    onClick = { onFitModeChange(ReaderFitMode.FIT_PAGE) },
                    label = { Text(ReaderFitMode.FIT_PAGE.label, maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.FitScreen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = uiState.fitMode == ReaderFitMode.FIT_WIDTH,
                    onClick = { onFitModeChange(ReaderFitMode.FIT_WIDTH) },
                    label = { Text(ReaderFitMode.FIT_WIDTH.label, maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.AspectRatio,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(0, 90, 180, 270).forEach { angle ->
                    FilterChip(
                        selected = uiState.rotationDegrees == angle,
                        onClick = { onRotationChange(angle) },
                        label = { Text("$angle°", maxLines = 1, softWrap = false) }
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

            // Section 3: Zoom Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Thu phóng (${(uiState.scale * 100).roundToInt()}%)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = onResetZoom,
                    enabled = uiState.scale > ReaderViewportMath.MIN_SCALE + 0.01f
                ) {
                    Text("Đặt lại 100%", maxLines = 1, softWrap = false)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                    Text("100%", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }
                Spacer(modifier = Modifier.width(8.dp))
                val coercedScale = uiState.scale.coerceIn(
                    ReaderViewportMath.MIN_SCALE,
                    ReaderViewportMath.MAX_SCALE
                )
                val zoomSliderState = rememberSliderState(
                    value = coercedScale,
                    trackRange = ReaderViewportMath.MIN_SCALE..ReaderViewportMath.MAX_SCALE
                )
                zoomSliderState.value = coercedScale
                Slider(
                    state = zoomSliderState,
                    onValueChange = onScaleSliderChange,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                    Text("500%", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun ReaderEdgePageButtons(
    visible: Boolean,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp)
        ) {
            IconButton(
                onClick = onPrev,
                enabled = canGoPrev,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Trang trước",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canGoPrev) 0.9f else 0.35f)
                )
            }
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
        ) {
            IconButton(
                onClick = onNext,
                enabled = canGoNext,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Trang sau",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canGoNext) 0.9f else 0.35f)
                )
            }
        }
    }
}

@Composable
fun ReaderImmersivePagePill(
    visible: Boolean,
    currentPage: Int,
    totalPages: Int,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible && totalPages > 0,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.72f),
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 4.dp
        ) {
            ProvideCappedFontScale(FontScaleDefaults.MAX_CHROME_FONT_SCALE) {
                Text(
                    text = "$currentPage / $totalPages",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}
