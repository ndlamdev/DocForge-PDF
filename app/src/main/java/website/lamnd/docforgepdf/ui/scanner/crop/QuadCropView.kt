package website.lamnd.docforgepdf.ui.scanner.crop

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import website.lamnd.docforgepdf.core.image.QuadPoints
import kotlin.math.roundToInt

@Composable
fun QuadCropView(
    bitmap: Bitmap,
    quadPoints: QuadPoints,
    onQuadPointsChanged: (QuadPoints) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeCornerIndex by remember { mutableStateOf<Int?>(null) }

    // State is passed as an object. Loupe reads its value in layout/draw phases,
    // avoiding a parent recomposition for every pointer movement.
    val draggedPosition = remember { mutableStateOf(Offset.Zero) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerWidth = constraints.maxWidth.toFloat()
        val containerHeight = constraints.maxHeight.toFloat()
        if (containerWidth <= 0f || containerHeight <= 0f) return@BoxWithConstraints

        val imageWidth = bitmap.width.toFloat()
        val imageHeight = bitmap.height.toFloat()
        val scale = minOf(containerWidth / imageWidth, containerHeight / imageHeight)
        val drawWidth = imageWidth * scale
        val drawHeight = imageHeight * scale
        val imageLeft = (containerWidth - drawWidth) / 2f
        val imageTop = (containerHeight - drawHeight) / 2f

        // Layer 1: image only. It is not part of the frequently updated Canvas.
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )

        // Layer 2: handles, polygon, shade and drag gesture.
        CropOverlay(
            quadPoints = quadPoints,
            activeCornerIndex = activeCornerIndex,
            onActiveCornerChanged = { activeCornerIndex = it },
            onDraggedPositionChanged = { offset ->
                draggedPosition.value = offset
            },
            onQuadPointsChanged = onQuadPointsChanged,
            imageLeft = imageLeft,
            imageTop = imageTop,
            drawWidth = drawWidth,
            drawHeight = drawHeight,
            touchRadiusPx = with(density) { 44.dp.toPx() },
            primaryColor = primaryColor,
            modifier = Modifier.fillMaxSize()
        )

        // Layer 3: shown only during dragging. Its source rect is a small area
        // of the original bitmap, not the entire full-resolution image.
        if (activeCornerIndex != null) {
            LoupeView(
                bitmap = bitmap,
                draggedPosition = draggedPosition,
                imageLeft = imageLeft,
                imageTop = imageTop,
                imageScale = scale,
                primaryColor = primaryColor,
                modifier = Modifier
                    .size(130.dp)
                    .offset {
                        val p = draggedPosition.value
                        val loupePx = with(density) { 130.dp.toPx() }
                        val x = (p.x - loupePx / 2f).coerceIn(
                            16f,
                            (containerWidth - loupePx - 16f).coerceAtLeast(16f)
                        )
                        val y = if (p.y - loupePx - 40f > 0f) {
                            p.y - loupePx - 40f
                        } else {
                            p.y + 40f
                        }
                        IntOffset(x.roundToInt(), y.roundToInt())
                    }
            )
        }
    }
}

@Composable
private fun CropOverlay(
    quadPoints: QuadPoints,
    activeCornerIndex: Int?,
    onActiveCornerChanged: (Int?) -> Unit,
    onDraggedPositionChanged: (Offset) -> Unit,
    onQuadPointsChanged: (QuadPoints) -> Unit,
    imageLeft: Float,
    imageTop: Float,
    drawWidth: Float,
    drawHeight: Float,
    touchRadiusPx: Float,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    var latestQuadPoints by remember { mutableStateOf(quadPoints) }
    LaunchedEffect(quadPoints, activeCornerIndex) {
        if (activeCornerIndex == null) {
            latestQuadPoints = quadPoints
        }
    }
    val latestOnQuadPointsChanged by rememberUpdatedState(onQuadPointsChanged)
    val latestOnActiveCornerChanged by rememberUpdatedState(onActiveCornerChanged)
    val latestOnDraggedPositionChanged by rememberUpdatedState(onDraggedPositionChanged)

    fun toCanvasOffset(point: Offset): Offset = Offset(
        imageLeft + point.x * drawWidth,
        imageTop + point.y * drawHeight
    )

    fun toNormalizedOffset(point: Offset): Offset = Offset(
        ((point.x - imageLeft) / drawWidth).coerceIn(0f, 1f),
        ((point.y - imageTop) / drawHeight).coerceIn(0f, 1f)
    )

    Canvas(
        modifier = modifier.pointerInput(
            imageLeft, imageTop, drawWidth, drawHeight, touchRadiusPx
        ) {
            var selectedIndex: Int? = null
            var draggedCanvasPoint = Offset.Zero

            detectDragGestures(
                onDragStart = { start ->
                    val points = listOf(
                        toCanvasOffset(latestQuadPoints.topLeft),
                        toCanvasOffset(latestQuadPoints.topRight),
                        toCanvasOffset(latestQuadPoints.bottomRight),
                        toCanvasOffset(latestQuadPoints.bottomLeft)
                    )
                    val nearest = points.indices.minByOrNull { index ->
                        val dx = points[index].x - start.x
                        val dy = points[index].y - start.y
                        dx * dx + dy * dy
                    }
                    val maxDistance = touchRadiusPx * 1.5f
                    selectedIndex = nearest?.takeIf { index ->
                        val dx = points[index].x - start.x
                        val dy = points[index].y - start.y
                        dx * dx + dy * dy <= maxDistance * maxDistance
                    }
                    draggedCanvasPoint = selectedIndex?.let { points[it] } ?: Offset.Zero
                    latestOnActiveCornerChanged(selectedIndex)
                    if (selectedIndex != null) {
                        latestOnDraggedPositionChanged(draggedCanvasPoint)
                    }
                },
                onDrag = { change, dragAmount ->
                    val index = selectedIndex ?: return@detectDragGestures
                    change.consume()

                    draggedCanvasPoint = Offset(
                        x = (draggedCanvasPoint.x + dragAmount.x)
                            .coerceIn(imageLeft, imageLeft + drawWidth),
                        y = (draggedCanvasPoint.y + dragAmount.y)
                            .coerceIn(imageTop, imageTop + drawHeight)
                    )

                    latestQuadPoints = latestQuadPoints
                        .updatePoint(index, toNormalizedOffset(draggedCanvasPoint))

                    latestOnDraggedPositionChanged(draggedCanvasPoint)
                },
                onDragEnd = {
                    selectedIndex = null
                    latestOnActiveCornerChanged(null)

                    latestOnQuadPointsChanged(latestQuadPoints)
                },
                onDragCancel = {
                    selectedIndex = null
                    latestOnActiveCornerChanged(null)
                }
            )
        }
    ) {
        val tl = toCanvasOffset(latestQuadPoints.topLeft)
        val tr = toCanvasOffset(latestQuadPoints.topRight)
        val br = toCanvasOffset(latestQuadPoints.bottomRight)
        val bl = toCanvasOffset(latestQuadPoints.bottomLeft)

        val cropPath = Path().apply {
            moveTo(tl.x, tl.y)
            lineTo(tr.x, tr.y)
            lineTo(br.x, br.y)
            lineTo(bl.x, bl.y)
            close()
        }

        clipPath(cropPath, clipOp = ClipOp.Difference) {
            drawRect(Color(0x88000000))
        }

        drawPath(
            path = cropPath,
            color = primaryColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )

        listOf(tl, tr, br, bl).forEachIndexed { index, point ->
            val radius = if (index == activeCornerIndex) 14.dp.toPx() else 10.dp.toPx()
            drawCircle(Color.White, radius + 2.dp.toPx(), point)
            drawCircle(primaryColor, radius, point)
            drawCircle(Color.White, 3.dp.toPx(), point)
        }
    }
}

@Composable
private fun LoupeView(
    bitmap: Bitmap,
    draggedPosition: MutableState<Offset>,
    imageLeft: Float,
    imageTop: Float,
    imageScale: Float,
    primaryColor: Color,
    modifier: Modifier = Modifier,
    zoomLevel: Float = 2.5f
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    Box(
        modifier = modifier
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(Color.Black)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Read snapshot state during draw, not composition.
            val active = draggedPosition.value
            val centerImageX = ((active.x - imageLeft) / imageScale)
                .coerceIn(0f, bitmap.width.toFloat())
            val centerImageY = ((active.y - imageTop) / imageScale)
                .coerceIn(0f, bitmap.height.toFloat())

            // A square screen-space loupe maps to a square source rect because
            // the source image is fitted with a uniform scale.
            val sourceSide = (size.width / (zoomLevel * imageScale))
                .roundToInt().coerceIn(1, minOf(bitmap.width, bitmap.height))
            val sourceLeft = (centerImageX - sourceSide / 2f)
                .roundToInt().coerceIn(0, bitmap.width - sourceSide)
            val sourceTop = (centerImageY - sourceSide / 2f)
                .roundToInt().coerceIn(0, bitmap.height - sourceSide)

            // Render only the selected source rectangle.
            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset(sourceLeft, sourceTop),
                srcSize = IntSize(sourceSide, sourceSide),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
            )

            // Keep the crosshair exactly over the dragged source point,
            // including when the crop rectangle reaches an image edge.
            val crosshairCenter = Offset(
                x = ((centerImageX - sourceLeft) / sourceSide) * size.width,
                y = ((centerImageY - sourceTop) / sourceSide) * size.height
            )

            drawCircle(
                color = primaryColor,
                radius = size.minDimension / 2f - 2.dp.toPx(),
                style = Stroke(width = 4.dp.toPx()),
                center = Offset(size.width / 2f, size.height / 2f)
            )

            val arm = 12.dp.toPx()
            drawLine(
                primaryColor,
                Offset(crosshairCenter.x - arm, crosshairCenter.y),
                Offset(crosshairCenter.x + arm, crosshairCenter.y),
                strokeWidth = 2.dp.toPx()
            )
            drawLine(
                primaryColor,
                Offset(crosshairCenter.x, crosshairCenter.y - arm),
                Offset(crosshairCenter.x, crosshairCenter.y + arm),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}