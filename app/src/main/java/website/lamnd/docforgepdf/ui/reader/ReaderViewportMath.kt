package website.lamnd.docforgepdf.ui.reader

import website.lamnd.docforgepdf.core.pdf.PdfNormalizedRect
import kotlin.math.max

enum class ReaderFitMode(val label: String) {
    FIT_PAGE("Vừa trang"),
    FIT_WIDTH("Vừa chiều rộng")
}

data class PageRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

data class PanBounds(
    val maxPanX: Float,
    val maxPanY: Float
)

data class PanOffset2D(
    val x: Float,
    val y: Float
)

data class VerticalScrollRouting(
    val preAbsorbTyDelta: Float,
    val listRawDeltaUnscaled: Float
)

object ReaderViewportMath {
    const val MIN_SCALE: Float = 1.0f
    const val ELASTIC_MIN_SCALE: Float = 0.85f
    const val MAX_SCALE: Float = 5.0f
    const val DOUBLE_TAP_SCALE: Float = 2.5f
    const val ZOOMED_EPSILON: Float = 1.02f
    const val CRISP_TILE_MIN_SCALE: Float = 1.6f

    private const val MIN_CENTROID_SPREAD_PX = 12f
    private const val MIN_FRAME_ZOOM = 0.5f
    private const val MAX_FRAME_ZOOM = 2.0f

    fun sanitizePinchZoom(rawZoom: Float, centroidSizePx: Float): Float {
        if (!rawZoom.isFinite() || rawZoom <= 0f) return 1f
        if (!centroidSizePx.isFinite() || centroidSizePx < MIN_CENTROID_SPREAD_PX) return 1f
        return rawZoom.coerceIn(MIN_FRAME_ZOOM, MAX_FRAME_ZOOM)
    }

    fun computeFittedPageRect(
        viewportWidth: Float,
        viewportHeight: Float,
        effectiveAspectRatio: Float,
        fitMode: ReaderFitMode,
        horizontalPaddingPx: Float,
        verticalPaddingPx: Float
    ): PageRect {
        if (viewportWidth <= 0f || viewportHeight <= 0f) {
            return PageRect(0f, 0f, 0f, 0f)
        }
        val safeAspect = if (!effectiveAspectRatio.isFinite() || effectiveAspectRatio <= 0f) {
            0.707f
        } else {
            effectiveAspectRatio.coerceIn(0.15f, 6.0f)
        }
        val availW = (viewportWidth - horizontalPaddingPx * 2f).coerceAtLeast(1f)
        val availH = (viewportHeight - verticalPaddingPx * 2f).coerceAtLeast(1f)

        val width: Float
        val height: Float
        when (fitMode) {
            ReaderFitMode.FIT_PAGE -> {
                if (availW / availH > safeAspect) {
                    height = availH
                    width = height * safeAspect
                } else {
                    width = availW
                    height = width / safeAspect
                }
            }
            ReaderFitMode.FIT_WIDTH -> {
                width = availW
                height = width / safeAspect
            }
        }

        val left = (viewportWidth - width) * 0.5f
        val top = (viewportHeight - height) * 0.5f
        return PageRect(left = left, top = top, width = width, height = height)
    }

    fun computePanBounds(
        viewportWidth: Float,
        viewportHeight: Float,
        contentWidth: Float,
        contentHeight: Float,
        scale: Float
    ): PanBounds {
        val safeScale = scale.coerceAtLeast(0.01f)
        val maxPanX = max(0f, (contentWidth * safeScale - viewportWidth) * 0.5f)
        val maxPanY = max(0f, (contentHeight * safeScale - viewportHeight) * 0.5f)
        return PanBounds(maxPanX = maxPanX, maxPanY = maxPanY)
    }

    fun clampPan(panX: Float, panY: Float, bounds: PanBounds): PanOffset2D {
        val safeX = if (panX.isFinite()) panX else 0f
        val safeY = if (panY.isFinite()) panY else 0f
        return PanOffset2D(
            x = safeX.coerceIn(-bounds.maxPanX, bounds.maxPanX),
            y = safeY.coerceIn(-bounds.maxPanY, bounds.maxPanY)
        )
    }

    fun computeAnchoredZoomPan(
        currentScale: Float,
        targetScale: Float,
        currentPanX: Float,
        currentPanY: Float,
        focalX: Float,
        focalY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        panDeltaX: Float = 0f,
        panDeltaY: Float = 0f,
        boundsAtTargetScale: PanBounds
    ): PanOffset2D {
        val safeCurrentScale = currentScale.coerceAtLeast(0.01f)
        val ratio = targetScale.coerceAtLeast(0.01f) / safeCurrentScale
        val centerX = viewportWidth * 0.5f
        val centerY = viewportHeight * 0.5f

        val rawX = (currentPanX + centerX - focalX) * ratio + focalX - centerX + panDeltaX
        val rawY = (currentPanY + centerY - focalY) * ratio + focalY - centerY + panDeltaY
        return clampPan(rawX, rawY, boundsAtTargetScale)
    }

    fun computeVisibleNormalizedRegion(
        viewportWidth: Float,
        viewportHeight: Float,
        pageRect: PageRect,
        scale: Float,
        panX: Float,
        panY: Float
    ): PdfNormalizedRect? {
        if (viewportWidth <= 0f || viewportHeight <= 0f || pageRect.width <= 0f || pageRect.height <= 0f) {
            return null
        }
        val safeScale = scale.coerceAtLeast(0.01f)
        val centerX = viewportWidth * 0.5f
        val centerY = viewportHeight * 0.5f

        val unscaledLeft = (0f - centerX - panX) / safeScale + centerX
        val unscaledTop = (0f - centerY - panY) / safeScale + centerY
        val unscaledRight = (viewportWidth - centerX - panX) / safeScale + centerX
        val unscaledBottom = (viewportHeight - centerY - panY) / safeScale + centerY

        val normLeft = ((unscaledLeft - pageRect.left) / pageRect.width).coerceIn(0f, 1f)
        val normTop = ((unscaledTop - pageRect.top) / pageRect.height).coerceIn(0f, 1f)
        val normRight = ((unscaledRight - pageRect.left) / pageRect.width).coerceIn(0f, 1f)
        val normBottom = ((unscaledBottom - pageRect.top) / pageRect.height).coerceIn(0f, 1f)

        val rect = PdfNormalizedRect(normLeft, normTop, normRight, normBottom)
        return if (rect.isValid) rect else null
    }

    fun computeVerticalScrollStep(
        currentTy: Float,
        deltaY: Float,
        scale: Float
    ): VerticalScrollRouting {
        val safeScale = scale.coerceAtLeast(0.01f)
        val preAbsorb = when {
            deltaY > 0f && currentTy < 0f -> deltaY.coerceAtMost(-currentTy)
            deltaY < 0f && currentTy > 0f -> deltaY.coerceAtLeast(-currentTy)
            else -> 0f
        }
        val remaining = deltaY - preAbsorb
        val listRawDelta = -remaining / safeScale
        return VerticalScrollRouting(
            preAbsorbTyDelta = preAbsorb,
            listRawDeltaUnscaled = listRawDelta
        )
    }

    fun applyVerticalScrollRemainder(
        tyAfterPreAbsorb: Float,
        remainingScreenDy: Float,
        maxTy: Float
    ): Float {
        val safeMax = maxTy.coerceAtLeast(0f)
        return (tyAfterPreAbsorb + remainingScreenDy).coerceIn(-safeMax, safeMax)
    }
}
