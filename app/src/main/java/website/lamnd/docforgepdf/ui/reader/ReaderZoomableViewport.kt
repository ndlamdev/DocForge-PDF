package website.lamnd.docforgepdf.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import website.lamnd.docforgepdf.core.pdf.PdfNormalizedRect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@Stable
class ReaderZoomState(initialScale: Float = ReaderViewportMath.MIN_SCALE) {
    var scale by mutableFloatStateOf(
        initialScale.coerceIn(ReaderViewportMath.MIN_SCALE, ReaderViewportMath.MAX_SCALE)
    )
        private set

    var offsetX by mutableFloatStateOf(0f)
        private set

    var offsetY by mutableFloatStateOf(0f)
        private set

    val isZoomed: Boolean
        get() = scale > ReaderViewportMath.ZOOMED_EPSILON

    var isGestureActive by mutableStateOf(false)
        private set

    var viewportSize by mutableStateOf(IntSize.Zero)
        private set

    internal var contentWidthPx: Float = 0f
        private set

    internal var contentHeightPx: Float = 0f
        private set

    internal var activeAnimJob: Job? = null

    private var wasOverflowAnchored: Boolean = false

    fun updateViewportSize(size: IntSize, contentWidth: Float, contentHeight: Float) {
        viewportSize = size
        contentWidthPx = contentWidth.coerceAtLeast(0f)
        contentHeightPx = contentHeight.coerceAtLeast(0f)
        reclampOffsets(anchorOverflowTopIfUnzoomed = !wasOverflowAnchored)
    }

    fun updateContentSize(contentWidth: Float, contentHeight: Float) {
        val changed = abs(contentWidthPx - contentWidth) > 0.5f || abs(contentHeightPx - contentHeight) > 0.5f
        contentWidthPx = contentWidth.coerceAtLeast(0f)
        contentHeightPx = contentHeight.coerceAtLeast(0f)
        if (changed) {
            reclampOffsets(anchorOverflowTopIfUnzoomed = !isZoomed)
        }
    }

    internal fun currentBounds(forScale: Float = scale): PanBounds =
        ReaderViewportMath.computePanBounds(
            viewportWidth = viewportSize.width.toFloat(),
            viewportHeight = viewportSize.height.toFloat(),
            contentWidth = contentWidthPx,
            contentHeight = contentHeightPx,
            scale = forScale
        )

    internal fun setTransformRaw(newScale: Float, newOffsetX: Float, newOffsetY: Float) {
        scale = newScale
        offsetX = newOffsetX
        offsetY = newOffsetY
    }

    internal fun setGestureActiveState(active: Boolean) {
        isGestureActive = active
    }

    internal fun cancelActiveAnimation() {
        activeAnimJob?.cancel()
        activeAnimJob = null
    }

    suspend fun animateToScale(targetScale: Float, focalPoint: Offset? = null) {
        cancelActiveAnimation()
        val clampedTarget = targetScale.coerceIn(ReaderViewportMath.MIN_SCALE, ReaderViewportMath.MAX_SCALE)
        val startScale = scale
        val startPanX = offsetX
        val startPanY = offsetY
        val vpW = viewportSize.width.toFloat()
        val vpH = viewportSize.height.toFloat()
        val fx = focalPoint?.x ?: (vpW * 0.5f)
        val fy = focalPoint?.y ?: (vpH * 0.5f)

        val targetBounds = currentBounds(clampedTarget)
        val targetPan = if (clampedTarget <= ReaderViewportMath.ZOOMED_EPSILON) {
            val defaultY = if (targetBounds.maxPanY > 0f) targetBounds.maxPanY else 0f
            PanOffset2D(0f, defaultY)
        } else {
            ReaderViewportMath.computeAnchoredZoomPan(
                currentScale = startScale,
                targetScale = clampedTarget,
                currentPanX = startPanX,
                currentPanY = startPanY,
                focalX = fx,
                focalY = fy,
                viewportWidth = vpW,
                viewportHeight = vpH,
                boundsAtTargetScale = targetBounds
            )
        }

        val progress = Animatable(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
        ) {
            val t = value
            val s = startScale + (clampedTarget - startScale) * t
            val x = startPanX + (targetPan.x - startPanX) * t
            val y = startPanY + (targetPan.y - startPanY) * t
            val bounds = currentBounds(s)
            val clamped = ReaderViewportMath.clampPan(x, y, bounds)
            scale = s
            offsetX = clamped.x
            offsetY = clamped.y
        }
    }

    suspend fun snapToScale(targetScale: Float) {
        cancelActiveAnimation()
        val clampedTarget = targetScale.coerceIn(ReaderViewportMath.MIN_SCALE, ReaderViewportMath.MAX_SCALE)
        val vpW = viewportSize.width.toFloat()
        val vpH = viewportSize.height.toFloat()
        val targetBounds = currentBounds(clampedTarget)
        val newPan = if (clampedTarget <= ReaderViewportMath.ZOOMED_EPSILON) {
            val defaultY = if (targetBounds.maxPanY > 0f) targetBounds.maxPanY else 0f
            PanOffset2D(0f, defaultY)
        } else {
            ReaderViewportMath.computeAnchoredZoomPan(
                currentScale = scale,
                targetScale = clampedTarget,
                currentPanX = offsetX,
                currentPanY = offsetY,
                focalX = vpW * 0.5f,
                focalY = vpH * 0.5f,
                viewportWidth = vpW,
                viewportHeight = vpH,
                boundsAtTargetScale = targetBounds
            )
        }
        scale = clampedTarget
        offsetX = newPan.x
        offsetY = newPan.y
    }

    suspend fun reset(animate: Boolean = true) {
        if (animate) {
            animateToScale(ReaderViewportMath.MIN_SCALE, focalPoint = null)
        } else {
            resetImmediate()
        }
    }

    fun resetImmediate() {
        cancelActiveAnimation()
        scale = ReaderViewportMath.MIN_SCALE
        val bounds = currentBounds(ReaderViewportMath.MIN_SCALE)
        offsetX = 0f
        offsetY = if (bounds.maxPanY > 0f) bounds.maxPanY else 0f
        wasOverflowAnchored = bounds.maxPanY > 0f
    }

    private fun reclampOffsets(anchorOverflowTopIfUnzoomed: Boolean) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        val bounds = currentBounds(scale)
        if (!isZoomed && bounds.maxPanY > 0f && anchorOverflowTopIfUnzoomed) {
            offsetX = 0f
            offsetY = bounds.maxPanY
            wasOverflowAnchored = true
        } else {
            val clamped = ReaderViewportMath.clampPan(offsetX, offsetY, bounds)
            offsetX = clamped.x
            offsetY = clamped.y
            if (bounds.maxPanY <= 0f) {
                wasOverflowAnchored = false
            }
        }
    }
}

@Composable
fun rememberReaderZoomState(vararg keys: Any?): ReaderZoomState =
    remember(*keys) { ReaderZoomState() }

@Composable
fun ReaderZoomableViewport(
    zoomState: ReaderZoomState,
    contentWidthPx: Float,
    contentHeightPx: Float,
    isVerticalScrollMode: Boolean,
    verticalScrollDispatch: ((deltaUnscaled: Float) -> Float)? = null,
    onLiveScaleChanged: (Float) -> Unit,
    onSingleTap: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val latestZoomState by rememberUpdatedState(zoomState)
    val latestIsVertical by rememberUpdatedState(isVerticalScrollMode)
    val latestVerticalDispatch by rememberUpdatedState(verticalScrollDispatch)
    val latestOnLiveScale by rememberUpdatedState(onLiveScaleChanged)
    val latestOnSingleTap by rememberUpdatedState(onSingleTap)

    LaunchedEffect(zoomState, contentWidthPx, contentHeightPx) {
        zoomState.updateContentSize(contentWidthPx, contentHeightPx)
    }

    val latestContentW by rememberUpdatedState(contentWidthPx)
    val latestContentH by rememberUpdatedState(contentHeightPx)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size ->
                latestZoomState.updateViewportSize(size, latestContentW, latestContentH)
            }
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                val doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis
                val doubleTapSlopPx = 40f * density

                var pendingSingleTapJob: Job? = null
                var lastTapTimeMs = 0L
                var lastTapPos = Offset.Zero

                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    val downTimeMs = System.currentTimeMillis()
                    val downPos = down.position

                    // Stop any running animation/fling immediately on fresh touch.
                    latestZoomState.cancelActiveAnimation()

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    var prevPressedCount = 1
                    var didMultiTouch = false
                    var didPan = false
                    var totalDragDistance = 0f
                    var lastSinglePos = down.position
                    var isDraggingZoomed = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            val pressedCount = pressed.size

                            if (pressedCount == 0) {
                                // Gesture ended.
                                val zs = latestZoomState
                                if (zs.isGestureActive) {
                                    zs.setGestureActiveState(false)
                                }

                                if (didMultiTouch) {
                                    if (zs.scale < ReaderViewportMath.MIN_SCALE) {
                                        zs.activeAnimJob = coroutineScope.launch {
                                            zs.animateToScale(ReaderViewportMath.MIN_SCALE, null)
                                            latestOnLiveScale(zs.scale)
                                        }
                                    } else {
                                        latestOnLiveScale(zs.scale)
                                    }
                                } else if (didPan && isDraggingZoomed) {
                                    val velocity = velocityTracker.calculateVelocity()
                                    if (hypot(velocity.x, velocity.y) > 150f) {
                                        val isVert = latestIsVertical
                                        val dispatch = latestVerticalDispatch
                                        zs.activeAnimJob = coroutineScope.launch {
                                            val decay = exponentialDecay<Float>(frictionMultiplier = 1.15f)
                                            val bounds = zs.currentBounds(zs.scale)
                                            if (isVert && dispatch != null) {
                                                // Vertical scroll fling coordinated with LazyColumn + pan X decay.
                                                val panXJob = launch {
                                                    if (bounds.maxPanX > 0f && abs(velocity.x) > 100f) {
                                                        AnimationState(initialValue = zs.offsetX, initialVelocity = velocity.x)
                                                            .animateDecay(decay) {
                                                                val clampedX = value.coerceIn(-bounds.maxPanX, bounds.maxPanX)
                                                                zs.setTransformRaw(zs.scale, clampedX, zs.offsetY)
                                                                if (value != clampedX) cancelAnimation()
                                                            }
                                                    }
                                                }
                                                val panYJob = launch {
                                                    if (abs(velocity.y) > 100f) {
                                                        var prev = 0f
                                                        AnimationState(initialValue = 0f, initialVelocity = velocity.y)
                                                            .animateDecay(decay) {
                                                                val dy = value - prev
                                                                prev = value
                                                                val curBounds = zs.currentBounds(zs.scale)
                                                                val step = ReaderViewportMath.computeVerticalScrollStep(
                                                                    currentTy = zs.offsetY,
                                                                    deltaY = dy,
                                                                    scale = zs.scale
                                                                )
                                                                val tyAfterPre = zs.offsetY + step.preAbsorbTyDelta
                                                                val consumedUnscaled = dispatch(step.listRawDeltaUnscaled)
                                                                val remainingScreenDy =
                                                                    (-step.listRawDeltaUnscaled + consumedUnscaled) * zs.scale
                                                                val nextTy = ReaderViewportMath.applyVerticalScrollRemainder(
                                                                    tyAfterPreAbsorb = tyAfterPre,
                                                                    remainingScreenDy = remainingScreenDy,
                                                                    maxTy = curBounds.maxPanY
                                                                )
                                                                zs.setTransformRaw(zs.scale, zs.offsetX, nextTy)
                                                            }
                                                    }
                                                }
                                                panXJob.join()
                                                panYJob.join()
                                            } else {
                                                val panXJob = launch {
                                                    if (bounds.maxPanX > 0f && abs(velocity.x) > 100f) {
                                                        AnimationState(initialValue = zs.offsetX, initialVelocity = velocity.x)
                                                            .animateDecay(decay) {
                                                                val clampedX = value.coerceIn(-bounds.maxPanX, bounds.maxPanX)
                                                                zs.setTransformRaw(zs.scale, clampedX, zs.offsetY)
                                                                if (value != clampedX) cancelAnimation()
                                                            }
                                                    }
                                                }
                                                val panYJob = launch {
                                                    if (bounds.maxPanY > 0f && abs(velocity.y) > 100f) {
                                                        AnimationState(initialValue = zs.offsetY, initialVelocity = velocity.y)
                                                            .animateDecay(decay) {
                                                                val clampedY = value.coerceIn(-bounds.maxPanY, bounds.maxPanY)
                                                                zs.setTransformRaw(zs.scale, zs.offsetX, clampedY)
                                                                if (value != clampedY) cancelAnimation()
                                                            }
                                                    }
                                                }
                                                panXJob.join()
                                                panYJob.join()
                                            }
                                        }
                                    }
                                } else if (!didPan && totalDragDistance < touchSlop) {
                                    // Pure tap candidate.
                                    val now = System.currentTimeMillis()
                                    val upPos = event.changes.firstOrNull { it.changedToUpIgnoreConsumed() }?.position ?: downPos
                                    val isDoubleTap = (now - lastTapTimeMs) <= doubleTapTimeoutMs &&
                                        hypot(upPos.x - lastTapPos.x, upPos.y - lastTapPos.y) <= doubleTapSlopPx
                                    val tapDuration = now - downTimeMs

                                    if (tapDuration < 400L) {
                                        if (isDoubleTap) {
                                            pendingSingleTapJob?.cancel()
                                            pendingSingleTapJob = null
                                            lastTapTimeMs = 0L
                                            val targetScale = if (zs.isZoomed) {
                                                ReaderViewportMath.MIN_SCALE
                                            } else {
                                                ReaderViewportMath.DOUBLE_TAP_SCALE
                                            }
                                            zs.activeAnimJob = coroutineScope.launch {
                                                zs.animateToScale(targetScale, focalPoint = upPos)
                                                latestOnLiveScale(zs.scale)
                                            }
                                        } else {
                                            lastTapTimeMs = now
                                            lastTapPos = upPos
                                            pendingSingleTapJob?.cancel()
                                            pendingSingleTapJob = coroutineScope.launch {
                                                delay(doubleTapTimeoutMs)
                                                latestOnSingleTap()
                                            }
                                        }
                                    }
                                }
                                break
                            }

                            if (pressedCount >= 2) {
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = null
                                didMultiTouch = true
                                didPan = true
                                val zs = latestZoomState
                                if (!zs.isGestureActive) {
                                    zs.setGestureActiveState(true)
                                }

                                // Skip delta on pointer-count transition frame (e.g., 1->2 or 3->2) to prevent centroid jump.
                                if (pressedCount == prevPressedCount) {
                                    val rawZoom = event.calculateZoom()
                                    val spread = event.calculateCentroidSize(useCurrent = true)
                                    val safeZoom = ReaderViewportMath.sanitizePinchZoom(rawZoom, spread)
                                    val panDelta = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)

                                    val oldScale = zs.scale
                                    val newScale = (oldScale * safeZoom).coerceIn(
                                        ReaderViewportMath.ELASTIC_MIN_SCALE,
                                        ReaderViewportMath.MAX_SCALE
                                    )
                                    val vpW = zs.viewportSize.width.toFloat()
                                    val vpH = zs.viewportSize.height.toFloat()
                                    val targetBounds = zs.currentBounds(newScale)

                                    val isVert = latestIsVertical
                                    val dispatch = latestVerticalDispatch
                                    if (isVert && dispatch != null) {
                                        val anchored = ReaderViewportMath.computeAnchoredZoomPan(
                                            currentScale = oldScale,
                                            targetScale = newScale,
                                            currentPanX = zs.offsetX,
                                            currentPanY = zs.offsetY,
                                            focalX = centroid.x,
                                            focalY = centroid.y,
                                            viewportWidth = vpW,
                                            viewportHeight = vpH,
                                            panDeltaX = panDelta.x,
                                            panDeltaY = 0f,
                                            boundsAtTargetScale = targetBounds
                                        )
                                        val verticalShift =
                                            (zs.offsetY + vpH * 0.5f - centroid.y) * (newScale / oldScale.coerceAtLeast(0.01f)) +
                                                centroid.y - vpH * 0.5f + panDelta.y - zs.offsetY
                                        val step = ReaderViewportMath.computeVerticalScrollStep(
                                            currentTy = zs.offsetY,
                                            deltaY = verticalShift,
                                            scale = newScale
                                        )
                                        val tyAfterPre = zs.offsetY + step.preAbsorbTyDelta
                                        val consumedUnscaled = dispatch(step.listRawDeltaUnscaled)
                                        val remainingScreenDy =
                                            (-step.listRawDeltaUnscaled + consumedUnscaled) * newScale
                                        val nextTy = ReaderViewportMath.applyVerticalScrollRemainder(
                                            tyAfterPreAbsorb = tyAfterPre,
                                            remainingScreenDy = remainingScreenDy,
                                            maxTy = targetBounds.maxPanY
                                        )
                                        zs.setTransformRaw(newScale, anchored.x, nextTy)
                                    } else {
                                        val anchored = ReaderViewportMath.computeAnchoredZoomPan(
                                            currentScale = oldScale,
                                            targetScale = newScale,
                                            currentPanX = zs.offsetX,
                                            currentPanY = zs.offsetY,
                                            focalX = centroid.x,
                                            focalY = centroid.y,
                                            viewportWidth = vpW,
                                            viewportHeight = vpH,
                                            panDeltaX = panDelta.x,
                                            panDeltaY = panDelta.y,
                                            boundsAtTargetScale = targetBounds
                                        )
                                        zs.setTransformRaw(newScale, anchored.x, anchored.y)
                                    }
                                    latestOnLiveScale(newScale.coerceAtLeast(ReaderViewportMath.MIN_SCALE))
                                }

                                event.changes.forEach { it.consume() }
                                prevPressedCount = pressedCount
                                continue
                            }

                            // Single pointer active.
                            val active = pressed.first()
                            if (prevPressedCount != 1) {
                                // Transitioned from 2->1 finger: reset reference to prevent jump.
                                lastSinglePos = active.position
                                prevPressedCount = 1
                                velocityTracker.resetTracking()
                                velocityTracker.addPosition(active.uptimeMillis, active.position)
                                if (didMultiTouch) {
                                    event.changes.forEach { it.consume() }
                                }
                                continue
                            }

                            val delta = active.position - lastSinglePos
                            lastSinglePos = active.position
                            totalDragDistance += hypot(delta.x, delta.y)
                            velocityTracker.addPosition(active.uptimeMillis, active.position)

                            val zs = latestZoomState
                            val bounds = zs.currentBounds(zs.scale)
                            val shouldInterceptPan = zs.isZoomed || (!latestIsVertical && bounds.maxPanY > 1f)

                            if (didMultiTouch) {
                                // Continue consuming remaining single finger after pinch lift, allowing smooth pan if zoomed.
                                if (zs.isZoomed && totalDragDistance > 0f) {
                                    isDraggingZoomed = true
                                    applySingleFingerPan(zs, delta, bounds, latestIsVertical, latestVerticalDispatch)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (shouldInterceptPan) {
                                if (!didPan && totalDragDistance > touchSlop) {
                                    didPan = true
                                    isDraggingZoomed = true
                                    pendingSingleTapJob?.cancel()
                                    pendingSingleTapJob = null
                                    zs.setGestureActiveState(true)
                                }
                                if (didPan) {
                                    applySingleFingerPan(zs, delta, bounds, latestIsVertical, latestVerticalDispatch)
                                    event.changes.forEach { it.consume() }
                                }
                            } else {
                                // Not zoomed & no vertical overflow: let LazyColumn / HorizontalPager handle scrolling natively.
                                val moveDelta = active.positionChangeIgnoreConsumed()
                                if (!didPan && (hypot(moveDelta.x, moveDelta.y) > touchSlop || totalDragDistance > touchSlop)) {
                                    didPan = true
                                    pendingSingleTapJob?.cancel()
                                    pendingSingleTapJob = null
                                }
                            }

                            prevPressedCount = pressedCount
                        }
                    } catch (e: CancellationException) {
                        latestZoomState.setGestureActiveState(false)
                        throw e
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoomState.scale
                    scaleY = zoomState.scale
                    translationX = zoomState.offsetX
                    translationY = zoomState.offsetY
                },
            content = content
        )
    }
}

private fun applySingleFingerPan(
    zoomState: ReaderZoomState,
    delta: Offset,
    bounds: PanBounds,
    isVerticalScrollMode: Boolean,
    verticalScrollDispatch: ((Float) -> Float)?
) {
    val nextX = (zoomState.offsetX + delta.x).coerceIn(-bounds.maxPanX, bounds.maxPanX)
    if (isVerticalScrollMode && verticalScrollDispatch != null) {
        val step = ReaderViewportMath.computeVerticalScrollStep(
            currentTy = zoomState.offsetY,
            deltaY = delta.y,
            scale = zoomState.scale
        )
        val tyAfterPre = zoomState.offsetY + step.preAbsorbTyDelta
        val consumedUnscaled = verticalScrollDispatch(step.listRawDeltaUnscaled)
        val remainingScreenDy = (-step.listRawDeltaUnscaled + consumedUnscaled) * zoomState.scale
        val nextY = ReaderViewportMath.applyVerticalScrollRemainder(
            tyAfterPreAbsorb = tyAfterPre,
            remainingScreenDy = remainingScreenDy,
            maxTy = bounds.maxPanY
        )
        zoomState.setTransformRaw(zoomState.scale, nextX, nextY)
    } else {
        val nextY = (zoomState.offsetY + delta.y).coerceIn(-bounds.maxPanY, bounds.maxPanY)
        zoomState.setTransformRaw(zoomState.scale, nextX, nextY)
    }
}

private data class TileSnapshot(
    val sessionId: Long,
    val pageIndex: Int,
    val rotationDegrees: Int,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val isGestureActive: Boolean,
    val viewportWidth: Int,
    val viewportHeight: Int,
    val pageRect: PageRect
)

private data class RenderedTile(
    val bitmap: Bitmap,
    val region: PdfNormalizedRect
)

@Composable
fun CrispZoomTileOverlay(
    sessionId: Long,
    pageIndex: Int,
    rotationDegrees: Int,
    zoomState: ReaderZoomState,
    pageRect: PageRect,
    loadPageRegion: suspend (Int, PdfNormalizedRect, Int, Int, Int) -> Bitmap?,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val latestLoadPageRegion by rememberUpdatedState(loadPageRegion)
    var renderedTile by remember(sessionId, pageIndex, rotationDegrees) {
        mutableStateOf<RenderedTile?>(null)
    }

    LaunchedEffect(sessionId, pageIndex, rotationDegrees, zoomState, pageRect) {
        snapshotFlow {
            TileSnapshot(
                sessionId = sessionId,
                pageIndex = pageIndex,
                rotationDegrees = rotationDegrees,
                scale = zoomState.scale,
                offsetX = zoomState.offsetX,
                offsetY = zoomState.offsetY,
                isGestureActive = zoomState.isGestureActive,
                viewportWidth = zoomState.viewportSize.width,
                viewportHeight = zoomState.viewportSize.height,
                pageRect = pageRect
            )
        }
            .distinctUntilChanged()
            .collectLatest { snap ->
                if (snap.scale < 1.5f) {
                    renderedTile = null
                    return@collectLatest
                }
                if (snap.isGestureActive || snap.scale < ReaderViewportMath.CRISP_TILE_MIN_SCALE) {
                    return@collectLatest
                }
                if (snap.viewportWidth <= 0 || snap.viewportHeight <= 0 || snap.pageRect.width <= 0f) {
                    return@collectLatest
                }
                delay(160)
                val region = ReaderViewportMath.computeVisibleNormalizedRegion(
                    viewportWidth = snap.viewportWidth.toFloat(),
                    viewportHeight = snap.viewportHeight.toFloat(),
                    pageRect = snap.pageRect,
                    scale = snap.scale,
                    panX = snap.offsetX,
                    panY = snap.offsetY
                ) ?: return@collectLatest

                val bitmap = latestLoadPageRegion(
                    snap.pageIndex,
                    region,
                    snap.viewportWidth,
                    snap.viewportHeight,
                    snap.rotationDegrees
                )
                if (bitmap != null && !bitmap.isRecycled) {
                    renderedTile = RenderedTile(bitmap = bitmap, region = region)
                }
            }
    }

    val tile = renderedTile
    if (tile != null && !tile.bitmap.isRecycled && pageRect.width > 0f && pageRect.height > 0f) {
        val leftPx = (tile.region.left * pageRect.width).roundToInt()
        val topPx = (tile.region.top * pageRect.height).roundToInt()
        val widthDp = with(density) { (tile.region.width * pageRect.width).toDp() }
        val heightDp = with(density) { (tile.region.height * pageRect.height).toDp() }

        Box(modifier = modifier.fillMaxSize()) {
            Image(
                bitmap = tile.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset { IntOffset(leftPx, topPx) }
                    .size(width = widthDp, height = heightDp)
            )
        }
    }
}
