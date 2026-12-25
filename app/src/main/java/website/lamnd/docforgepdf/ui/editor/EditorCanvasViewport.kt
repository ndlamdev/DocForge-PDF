package website.lamnd.docforgepdf.ui.editor

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlipToBack
import androidx.compose.material.icons.rounded.FlipToFront
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import website.lamnd.docforgepdf.core.pdf.editor.AnnotationGeometry
import website.lamnd.docforgepdf.core.pdf.editor.EditorTool
import website.lamnd.docforgepdf.core.pdf.editor.NormalizedPoint
import website.lamnd.docforgepdf.core.pdf.editor.NormalizedRect
import website.lamnd.docforgepdf.core.pdf.editor.PdfAnnotation
import website.lamnd.docforgepdf.core.pdf.editor.PdfCoordinateMapper
import website.lamnd.docforgepdf.core.pdf.editor.SharedCanvasRenderer
import website.lamnd.docforgepdf.core.pdf.editor.StrokeStyle
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class SelectionHandle { NONE, MOVE, TL, TR, BL, BR, ROTATE }

@Composable
fun EditorCanvasViewport(
    uiState: EditorUiState,
    onAddAnnotation: (PdfAnnotation) -> Unit,
    onRequestNewText: (NormalizedPoint) -> Unit,
    onRequestEditText: (PdfAnnotation.Text) -> Unit,
    onSelectAt: (NormalizedPoint, Float) -> PdfAnnotation?,
    onClearSelection: () -> Unit,
    onBeginTransform: () -> Unit,
    onUpdateSelectedLive: (PdfAnnotation) -> Unit,
    onCommitTransform: () -> Unit,
    onApplyEraserStroke: (List<NormalizedPoint>, Float) -> Unit,
    onDeleteSelected: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onBringToFront: () -> Unit,
    onSendToBack: () -> Unit,
    onZoomChanged: (Float) -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    // Reset zoom when switching pages.
    LaunchedEffect(uiState.currentPageIndex) {
        zoom = 1f
        pan = Offset.Zero
    }

    var liveFreehandPoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var liveShapeStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var liveShapeEnd by remember { mutableStateOf<NormalizedPoint?>(null) }
    var liveEraserPoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var eraserCursorPos by remember { mutableStateOf<NormalizedPoint?>(null) }

    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapPos by remember { mutableStateOf(Offset.Zero) }

    // Keep latest state accessible inside pointerInput without restarting gesture coroutine.
    val latestUiState by rememberUpdatedState(uiState)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(pan)

    val pageAspect = uiState.currentPageAspectRatio
    val pageRect = remember(viewportSize, pageAspect) {
        computeFitPageRect(viewportSize, pageAspect, padPx = with(density) { 12.dp.toPx() })
    }
    val latestPageRect by rememberUpdatedState(pageRect)

    val pageW = pageRect.width()
    val pageH = pageRect.height()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1E293B))
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downTimeMs = System.currentTimeMillis()
                    val vpCenter = Offset(viewportSize.width * 0.5f, viewportSize.height * 0.5f)
                    val startZoom = latestZoom
                    val startPan = latestPan
                    val pRect = latestPageRect
                    val state = latestUiState
                    val aspect = state.currentPageAspectRatio

                    fun screenToPageNorm(screenPos: Offset): NormalizedPoint {
                        val unscaled = (screenPos - vpCenter - latestPan) / latestZoom + vpCenter
                        return PdfCoordinateMapper.screenToNormalized(
                            unscaled.x, unscaled.y, pRect.left, pRect.top, pRect.width(), pRect.height()
                        )
                    }

                    val initialNorm = screenToPageNorm(down.position)
                    val startOnPage = pRect.width() > 0f &&
                        initialNorm.x in -0.05f..1.05f &&
                        initialNorm.y in -0.05f..1.05f

                    var activeTool = state.activeTool
                    var isMultiTouch = false
                    var movedTotal = 0f
                    var activeHandle = SelectionHandle.NONE
                    var transformOriginAnn: PdfAnnotation? = null
                    var transformStartBox: NormalizedRect? = null
                    var transformStartAngle = 0f
                    var transformStartNorm = initialNorm
                    var isPanningSingleFinger = false

                    val localStroke = mutableListOf<NormalizedPoint>()
                    val localEraser = mutableListOf<NormalizedPoint>()

                    // Determine 1-finger action on down.
                    when (activeTool) {
                        EditorTool.PEN, EditorTool.HIGHLIGHTER -> {
                            if (startOnPage) {
                                val clamped = initialNorm.coerceInPage()
                                localStroke.add(clamped)
                                liveFreehandPoints = listOf(clamped)
                            }
                        }

                        EditorTool.SHAPE, EditorTool.REDACTION -> {
                            if (startOnPage) {
                                val clamped = initialNorm.coerceInPage()
                                liveShapeStart = clamped
                                liveShapeEnd = clamped
                            }
                        }

                        EditorTool.ERASER -> {
                            if (startOnPage) {
                                val clamped = initialNorm.coerceInPage()
                                localEraser.add(clamped)
                                liveEraserPoints = listOf(clamped)
                                eraserCursorPos = clamped
                            }
                        }

                        EditorTool.SELECT -> {
                            val selected = state.selectedAnnotation
                            if (selected != null) {
                                activeHandle = detectSelectionHandle(
                                    touchNorm = initialNorm,
                                    annotation = selected,
                                    pageWidthPx = pRect.width() * latestZoom,
                                    pageHeightPx = pRect.height() * latestZoom,
                                    aspect = aspect
                                )
                            }
                            if (activeHandle != SelectionHandle.NONE && selected != null) {
                                transformOriginAnn = selected
                                transformStartBox = AnnotationGeometry.boundingBox(selected)
                                val c = transformStartBox.center
                                transformStartAngle = atan2(
                                    (initialNorm.y - c.y).toDouble(),
                                    ((initialNorm.x - c.x) * aspect).toDouble()
                                ).toFloat()
                                onBeginTransform()
                            } else {
                                val hit = onSelectAt(initialNorm, aspect)
                                if (hit != null) {
                                    activeHandle = SelectionHandle.MOVE
                                    transformOriginAnn = hit
                                    transformStartBox = AnnotationGeometry.boundingBox(hit)
                                    onBeginTransform()
                                } else {
                                    isPanningSingleFinger = true
                                }
                            }
                        }

                        else -> {
                            isPanningSingleFinger = latestZoom > 1.05f
                        }
                    }

                    // Consume gesture loop.
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }

                        if (pressed.size >= 2) {
                            // Transition immediately to pinch-to-zoom & pan; cancel nascent draw stroke.
                            if (!isMultiTouch) {
                                isMultiTouch = true
                                val elapsed = System.currentTimeMillis() - downTimeMs
                                if (elapsed < 180 || localStroke.size < 5) {
                                    localStroke.clear()
                                    liveFreehandPoints = emptyList()
                                }
                                liveShapeStart = null
                                liveShapeEnd = null
                                localEraser.clear()
                                liveEraserPoints = emptyList()
                                eraserCursorPos = null
                                if (activeHandle != SelectionHandle.NONE) {
                                    transformOriginAnn?.let { onUpdateSelectedLive(it) }
                                    activeHandle = SelectionHandle.NONE
                                    transformOriginAnn = null
                                }
                            }
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)

                            val oldZoom = zoom
                            val newZoom = (oldZoom * zoomChange).coerceIn(0.6f, 5.0f)
                            val zoomRatio = newZoom / oldZoom

                            val nextPan = if (newZoom <= 1.01f) {
                                Offset.Zero
                            } else {
                                val raw = (pan + vpCenter - centroid) * zoomRatio + centroid - vpCenter + panChange
                                clampPan(raw, viewportSize, newZoom)
                            }
                            zoom = newZoom
                            pan = nextPan
                            onZoomChanged(newZoom)
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        if (pressed.isEmpty()) {
                            break
                        }

                        val change = pressed.first()
                        val deltaPx = change.position - change.previousPosition
                        movedTotal += hypot(deltaPx.x, deltaPx.y)
                        change.consume()

                        if (isMultiTouch) continue

                        val curNorm = screenToPageNorm(change.position)

                        when {
                            isPanningSingleFinger -> {
                                if (zoom > 1.05f) {
                                    pan = clampPan(pan + deltaPx, viewportSize, zoom)
                                }
                            }

                            activeTool == EditorTool.PEN || activeTool == EditorTool.HIGHLIGHTER -> {
                                if (startOnPage) {
                                    val clamped = curNorm.coerceInPage()
                                    localStroke.add(clamped)
                                    liveFreehandPoints = localStroke.toList()
                                }
                            }

                            activeTool == EditorTool.SHAPE || activeTool == EditorTool.REDACTION -> {
                                if (startOnPage) {
                                    liveShapeEnd = curNorm.coerceInPage()
                                }
                            }

                            activeTool == EditorTool.ERASER -> {
                                val clamped = curNorm.coerceInPage()
                                eraserCursorPos = clamped
                                localEraser.add(clamped)
                                liveEraserPoints = localEraser.toList()
                            }

                            activeTool == EditorTool.SELECT && transformOriginAnn != null && transformStartBox != null -> {
                                val dx = curNorm.x - transformStartNorm.x
                                val dy = curNorm.y - transformStartNorm.y
                                val base = transformOriginAnn
                                val box = transformStartBox
                                val updated = when (activeHandle) {
                                    SelectionHandle.MOVE -> AnnotationGeometry.translateAnnotation(base, dx, dy)
                                    SelectionHandle.TL -> AnnotationGeometry.resizeAnnotation(
                                        base, NormalizedRect(min(box.right - 0.025f, box.left + dx), min(box.bottom - 0.025f, box.top + dy), box.right, box.bottom)
                                    )
                                    SelectionHandle.TR -> AnnotationGeometry.resizeAnnotation(
                                        base, NormalizedRect(box.left, min(box.bottom - 0.025f, box.top + dy), max(box.left + 0.025f, box.right + dx), box.bottom)
                                    )
                                    SelectionHandle.BL -> AnnotationGeometry.resizeAnnotation(
                                        base, NormalizedRect(min(box.right - 0.025f, box.left + dx), box.top, box.right, max(box.top + 0.025f, box.bottom + dy))
                                    )
                                    SelectionHandle.BR -> AnnotationGeometry.resizeAnnotation(
                                        base, NormalizedRect(box.left, box.top, max(box.left + 0.025f, box.right + dx), max(box.top + 0.025f, box.bottom + dy))
                                    )
                                    SelectionHandle.ROTATE -> {
                                        val c = box.center
                                        val curAngle = atan2(
                                            (curNorm.y - c.y).toDouble(),
                                            ((curNorm.x - c.x) * aspect).toDouble()
                                        ).toFloat()
                                        val degDelta = Math.toDegrees((curAngle - transformStartAngle).toDouble()).toFloat()
                                        AnnotationGeometry.rotateAnnotation(base, base.rotationDegrees + degDelta)
                                    }
                                    SelectionHandle.NONE -> base
                                }
                                onUpdateSelectedLive(updated)
                            }
                        }
                    }

                    // Pointer up — finalize action.
                    if (!isMultiTouch) {
                        val now = System.currentTimeMillis()
                        val isDoubleTap = (now - lastTapTimeMs) < 320L &&
                            hypot(down.position.x - lastTapPos.x, down.position.y - lastTapPos.y) < 60f
                        if (movedTotal < 18f) {
                            lastTapTimeMs = now
                            lastTapPos = down.position
                        }

                        when (activeTool) {
                            EditorTool.PEN, EditorTool.HIGHLIGHTER -> {
                                if (localStroke.isNotEmpty()) {
                                    val isHl = activeTool == EditorTool.HIGHLIGHTER
                                    val straight = isHl && state.highlighterStraightLine && localStroke.size >= 2
                                    val simplified = if (straight) {
                                        listOf(localStroke.first(), localStroke.last())
                                    } else {
                                        AnnotationGeometry.simplifyRdp(localStroke, epsilon = 0.001f)
                                    }
                                    val widthRatio = if (isHl) max(state.strokeWidthRatio * 3.2f, 0.022f) else state.strokeWidthRatio
                                    val opacity = if (isHl) min(state.opacity, 0.85f) else state.opacity
                                    onAddAnnotation(
                                        PdfAnnotation.Freehand(
                                            points = simplified,
                                            colorArgb = state.strokeColorArgb,
                                            strokeWidthRatio = widthRatio,
                                            strokeStyle = if (isHl) StrokeStyle.SOLID else state.strokeStyle,
                                            isHighlighter = isHl,
                                            straightLine = straight,
                                            opacity = opacity
                                        )
                                    )
                                }
                                liveFreehandPoints = emptyList()
                            }

                            EditorTool.SHAPE -> {
                                val s = liveShapeStart
                                val e = liveShapeEnd
                                if (s != null && e != null && hypot(e.x - s.x, e.y - s.y) > 0.01f) {
                                    onAddAnnotation(
                                        PdfAnnotation.Shape(
                                            shapeType = state.activeShapeType,
                                            start = s,
                                            end = e,
                                            strokeColorArgb = state.strokeColorArgb,
                                            fillColorArgb = state.fillColorArgb,
                                            strokeWidthRatio = state.strokeWidthRatio,
                                            strokeStyle = state.strokeStyle,
                                            opacity = state.opacity
                                        )
                                    )
                                }
                                liveShapeStart = null
                                liveShapeEnd = null
                            }

                            EditorTool.REDACTION -> {
                                val s = liveShapeStart
                                val e = liveShapeEnd
                                if (s != null && e != null && abs(e.x - s.x) > 0.01f && abs(e.y - s.y) > 0.01f) {
                                    val color = if (state.redactionIsWhiteout) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                                    onAddAnnotation(
                                        PdfAnnotation.Redaction(
                                            rect = NormalizedRect(s.x, s.y, e.x, e.y).normalized(),
                                            colorArgb = color
                                        )
                                    )
                                }
                                liveShapeStart = null
                                liveShapeEnd = null
                            }

                            EditorTool.TEXT -> {
                                if (movedTotal < 24f && startOnPage) {
                                    val hitText = state.currentAnnotations.asReversed().firstOrNull {
                                        it is PdfAnnotation.Text &&
                                            AnnotationGeometry.hitTest(it, initialNorm, aspect, toleranceRatio = 0.015f)
                                    } as? PdfAnnotation.Text
                                    if (hitText != null) {
                                        onRequestEditText(hitText)
                                    } else {
                                        onRequestNewText(initialNorm.coerceInPage())
                                    }
                                }
                            }

                            EditorTool.ERASER -> {
                                if (localEraser.isNotEmpty()) {
                                    onApplyEraserStroke(localEraser.toList(), aspect)
                                }
                                liveEraserPoints = emptyList()
                                eraserCursorPos = null
                            }

                            EditorTool.SELECT -> {
                                if (activeHandle != SelectionHandle.NONE) {
                                    onCommitTransform()
                                }
                                if (movedTotal < 18f && isDoubleTap) {
                                    val hitText = state.selectedAnnotation as? PdfAnnotation.Text
                                    if (hitText != null) {
                                        onRequestEditText(hitText)
                                    } else if (startZoom > 1.05f) {
                                        zoom = 1f
                                        pan = Offset.Zero
                                        onZoomChanged(1f)
                                    }
                                }
                            }

                            else -> {
                                if (movedTotal < 18f && isDoubleTap && startZoom > 1.05f) {
                                    zoom = 1f
                                    pan = Offset.Zero
                                    onZoomChanged(1f)
                                }
                            }
                        }
                    }
                }
            }
    ) {
        if (uiState.isLoadingPage && uiState.currentPageBitmap == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color.White
            )
        } else if (uiState.currentPageBitmap != null && pageW > 0f && pageH > 0f) {
            // Zoomable & pannable layer
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = pan.x
                        translationY = pan.y
                    }
            ) {
                val widthDp = with(density) { pageW.toDp() }
                val heightDp = with(density) { pageH.toDp() }

                // Offscreen compositing ensures Highlighter MULTIPLY blends cleanly against white PDF paper.
                Box(
                    modifier = Modifier
                        .offset { IntOffset(pageRect.left.roundToInt(), pageRect.top.roundToInt()) }
                        .size(widthDp, heightDp)
                        .shadow(8.dp, RoundedCornerShape(2.dp))
                        .background(Color.White)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                ) {
                    Image(
                        bitmap = uiState.currentPageBitmap.asImageBitmap(),
                        contentDescription = "Trang ${uiState.currentPageIndex + 1}",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val native = drawContext.canvas.nativeCanvas

                        // Committed annotations (identical Skia renderer as Flattened export)
                        SharedCanvasRenderer.drawPageAnnotations(
                            canvas = native,
                            pageWidthPx = size.width,
                            pageHeightPx = size.height,
                            annotations = uiState.currentAnnotations,
                            context = context,
                            bitmapResolver = { path -> uiState.imageBitmapCache[path] }
                        )

                        // Live in-progress freehand stroke
                        if (liveFreehandPoints.isNotEmpty()) {
                            val isHl = uiState.activeTool == EditorTool.HIGHLIGHTER
                            val temp = PdfAnnotation.Freehand(
                                points = liveFreehandPoints,
                                colorArgb = uiState.strokeColorArgb,
                                strokeWidthRatio = if (isHl) max(uiState.strokeWidthRatio * 3.2f, 0.022f) else uiState.strokeWidthRatio,
                                strokeStyle = if (isHl) StrokeStyle.SOLID else uiState.strokeStyle,
                                isHighlighter = isHl,
                                straightLine = isHl && uiState.highlighterStraightLine && liveFreehandPoints.size >= 2,
                                opacity = if (isHl) min(uiState.opacity, 0.85f) else uiState.opacity
                            )
                            SharedCanvasRenderer.drawAnnotation(native, size.width, size.height, temp, context) { null }
                        }

                        // Live in-progress shape or redaction
                        val ls = liveShapeStart
                        val le = liveShapeEnd
                        if (ls != null && le != null) {
                            val temp: PdfAnnotation = if (uiState.activeTool == EditorTool.REDACTION) {
                                PdfAnnotation.Redaction(
                                    rect = NormalizedRect(ls.x, ls.y, le.x, le.y).normalized(),
                                    colorArgb = if (uiState.redactionIsWhiteout) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                                )
                            } else {
                                PdfAnnotation.Shape(
                                    shapeType = uiState.activeShapeType,
                                    start = ls,
                                    end = le,
                                    strokeColorArgb = uiState.strokeColorArgb,
                                    fillColorArgb = uiState.fillColorArgb,
                                    strokeWidthRatio = uiState.strokeWidthRatio,
                                    strokeStyle = uiState.strokeStyle,
                                    opacity = uiState.opacity
                                )
                            }
                            SharedCanvasRenderer.drawAnnotation(native, size.width, size.height, temp, context) { null }
                        }

                        // Eraser cursor ring
                        eraserCursorPos?.let { cursor ->
                            val cx = cursor.x * size.width
                            val cy = cursor.y * size.height
                            val r = uiState.eraserRadiusRatio * size.width
                            drawCircle(color = Color.White.copy(alpha = 0.45f), radius = r, center = Offset(cx, cy))
                            drawCircle(
                                color = Color(0xFFEF4444),
                                radius = r,
                                center = Offset(cx, cy),
                                style = Stroke(width = 2f / zoom)
                            )
                        }

                        // Selected annotation frame & handles
                        uiState.selectedAnnotation?.let { selected ->
                            val box = AnnotationGeometry.boundingBox(selected)
                            val left = box.left * size.width
                            val top = box.top * size.height
                            val bw = box.width * size.width
                            val bh = box.height * size.height
                            val center = Offset(left + bw * 0.5f, top + bh * 0.5f)
                            val accent = FeatureTheme.Editor.primary
                            val invZ = 1f / zoom
                            val handleR = 11f * invZ
                            val rotStem = 30f * invZ

                            rotate(degrees = selected.rotationDegrees, pivot = center) {
                                drawRect(
                                    color = accent,
                                    topLeft = Offset(left, top),
                                    size = Size(bw, bh),
                                    style = Stroke(
                                        width = 2f * invZ,
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * invZ, 6f * invZ))
                                    )
                                )
                                // Rotate handle stem + circle
                                drawLine(
                                    color = accent,
                                    start = Offset(center.x, top),
                                    end = Offset(center.x, top - rotStem),
                                    strokeWidth = 2f * invZ
                                )
                                drawCircle(color = Color.White, radius = handleR, center = Offset(center.x, top - rotStem))
                                drawCircle(color = accent, radius = handleR, center = Offset(center.x, top - rotStem), style = Stroke(2.5f * invZ))

                                // 4 corner resize handles
                                listOf(
                                    Offset(left, top),
                                    Offset(left + bw, top),
                                    Offset(left, top + bh),
                                    Offset(left + bw, top + bh)
                                ).forEach { corner ->
                                    drawCircle(color = Color.White, radius = handleR, center = corner)
                                    drawCircle(color = accent, radius = handleR, center = corner, style = Stroke(2.5f * invZ))
                                }
                            }
                        }
                    }
                }
            }

            // Floating action pill for selected annotation (positioned outside zoomed graphicsLayer so crisp & tappable)
            uiState.selectedAnnotation?.let { selected ->
                val box = AnnotationGeometry.boundingBox(selected)
                val vpCenter = Offset(viewportSize.width * 0.5f, viewportSize.height * 0.5f)
                val anchorUnscaled = Offset(pageRect.left + box.center.x * pageW, pageRect.top + box.top * pageH)
                val anchorScreen = (anchorUnscaled - vpCenter) * zoom + vpCenter + pan
                val pillY = (anchorScreen.y - with(density) { 56.dp.toPx() }).coerceIn(
                    with(density) { 8.dp.toPx() },
                    (viewportSize.height - with(density) { 52.dp.toPx() }).coerceAtLeast(8f)
                )

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, pillY.roundToInt()) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (selected is PdfAnnotation.Text) {
                            IconButton(onClick = { onRequestEditText(selected) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Sửa chữ", modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = onDuplicateSelected, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Nhân bản", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onBringToFront, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.FlipToFront, contentDescription = "Đưa lên trên", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onSendToBack, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.FlipToBack, contentDescription = "Đưa xuống dưới", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDeleteSelected, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Xóa",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Zoom reset badge
        if (abs(zoom - 1f) > 0.04f) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .clickable {
                        zoom = 1f
                        pan = Offset.Zero
                        onZoomChanged(1f)
                    }
            ) {
                Text(
                    text = "${(zoom * 100).roundToInt()}%  ↺",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Edge page navigation arrows when at fit zoom
        if (zoom <= 1.05f && uiState.totalPages > 1) {
            if (uiState.currentPageIndex > 0) {
                IconButton(
                    onClick = onPrevPage,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 6.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f))
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Trang trước", tint = Color.White)
                }
            }
            if (uiState.currentPageIndex < uiState.totalPages - 1) {
                IconButton(
                    onClick = onNextPage,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f))
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Trang sau", tint = Color.White)
                }
            }
        }
    }
}

private fun computeFitPageRect(viewport: IntSize, aspectRatio: Float, padPx: Float): RectF {
    if (viewport.width <= 0 || viewport.height <= 0) return RectF()
    val availW = (viewport.width - padPx * 2f).coerceAtLeast(10f)
    val availH = (viewport.height - padPx * 2f).coerceAtLeast(10f)
    val safeAspect = aspectRatio.coerceIn(0.2f, 5f)

    val (w, h) = if (availW / availH > safeAspect) {
        (availH * safeAspect) to availH
    } else {
        availW to (availW / safeAspect)
    }
    val left = (viewport.width - w) * 0.5f
    val top = (viewport.height - h) * 0.5f
    return RectF(left, top, left + w, top + h)
}

private fun clampPan(pan: Offset, viewport: IntSize, zoom: Float): Offset {
    val maxX = viewport.width * (zoom - 1f) * 0.6f
    val maxY = viewport.height * (zoom - 1f) * 0.6f
    return Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
}

private fun detectSelectionHandle(
    touchNorm: NormalizedPoint,
    annotation: PdfAnnotation,
    pageWidthPx: Float,
    pageHeightPx: Float,
    aspect: Float
): SelectionHandle {
    val box = AnnotationGeometry.boundingBox(annotation)
    val c = box.center
    val rad = -annotation.rotationDegrees * (PI / 180.0)
    val dx = (touchNorm.x - c.x) * aspect
    val dy = touchNorm.y - c.y
    val lx = (dx * cos(rad) - dy * sin(rad)).toFloat() / aspect + c.x
    val ly = (dx * sin(rad) + dy * cos(rad)).toFloat() + c.y

    val px = lx * pageWidthPx
    val py = ly * pageHeightPx
    val left = box.left * pageWidthPx
    val top = box.top * pageHeightPx
    val right = box.right * pageWidthPx
    val bottom = box.bottom * pageHeightPx
    val hitR = 46f

    val rotPos = Offset((left + right) * 0.5f, top - 30f)
    if (hypot(px - rotPos.x, py - rotPos.y) <= hitR) return SelectionHandle.ROTATE
    if (hypot(px - left, py - top) <= hitR) return SelectionHandle.TL
    if (hypot(px - right, py - top) <= hitR) return SelectionHandle.TR
    if (hypot(px - left, py - bottom) <= hitR) return SelectionHandle.BL
    if (hypot(px - right, py - bottom) <= hitR) return SelectionHandle.BR
    return SelectionHandle.NONE
}
