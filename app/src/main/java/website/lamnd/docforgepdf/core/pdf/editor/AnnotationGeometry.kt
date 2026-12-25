package website.lamnd.docforgepdf.core.pdf.editor

import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Pure-Kotlin geometry shared by Skia Canvas preview and PDFBox exporter. */
object AnnotationGeometry {

    const val OVAL_KAPPA = 0.55228475f
    private const val MIN_BOUND_SIZE = 0.025f

    data class CubicSegment(
        val c1x: Float,
        val c1y: Float,
        val c2x: Float,
        val c2y: Float,
        val ex: Float,
        val ey: Float
    )

    fun simplifyRdp(
        points: List<NormalizedPoint>,
        epsilon: Float = 0.0012f
    ): List<NormalizedPoint> {
        if (points.size <= 2) return points
        var maxDist = 0f
        var index = 0
        val start = points.first()
        val end = points.last()

        for (i in 1 until points.size - 1) {
            val dist = perpendicularDistance(points[i], start, end)
            if (dist > maxDist) {
                index = i
                maxDist = dist
            }
        }

        return if (maxDist > epsilon) {
            val left = simplifyRdp(points.subList(0, index + 1), epsilon)
            val right = simplifyRdp(points.subList(index, points.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun perpendicularDistance(
        p: NormalizedPoint,
        a: NormalizedPoint,
        b: NormalizedPoint
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-10f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    fun computeArrowWings(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        headLength: Float,
        headAngleRad: Float = 0.48f
    ): Pair<Pair<Float, Float>, Pair<Float, Float>> {
        val angle = atan2((endY - startY).toDouble(), (endX - startX).toDouble())
        val leftX = endX - headLength * cos(angle - headAngleRad).toFloat()
        val leftY = endY - headLength * sin(angle - headAngleRad).toFloat()
        val rightX = endX - headLength * cos(angle + headAngleRad).toFloat()
        val rightY = endY - headLength * sin(angle + headAngleRad).toFloat()
        return (leftX to leftY) to (rightX to rightY)
    }

    /** Returns (startPoint, 4 cubic Bezier segments) approximating an ellipse. */
    fun computeOvalCubicSegments(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Pair<Pair<Float, Float>, List<CubicSegment>> {
        val rx = (right - left) * 0.5f
        val ry = (bottom - top) * 0.5f
        val cx = left + rx
        val cy = top + ry
        val ox = rx * OVAL_KAPPA
        val oy = ry * OVAL_KAPPA
        val start = cx to (cy - ry)
        val segs = listOf(
            CubicSegment(cx + ox, cy - ry, cx + rx, cy - oy, cx + rx, cy),
            CubicSegment(cx + rx, cy + oy, cx + ox, cy + ry, cx, cy + ry),
            CubicSegment(cx - ox, cy + ry, cx - rx, cy + oy, cx - rx, cy),
            CubicSegment(cx - rx, cy - oy, cx - ox, cy - ry, cx, cy - ry)
        )
        return start to segs
    }

    fun boundingBox(annotation: PdfAnnotation): NormalizedRect {
        val raw = when (annotation) {
            is PdfAnnotation.Freehand -> {
                if (annotation.points.isEmpty()) {
                    NormalizedRect(0f, 0f, 0f, 0f)
                } else {
                    val pts = if (annotation.straightLine && annotation.points.size >= 2) {
                        listOf(annotation.points.first(), annotation.points.last())
                    } else {
                        annotation.points
                    }
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE
                    for (p in pts) {
                        if (p.x < minX) minX = p.x
                        if (p.y < minY) minY = p.y
                        if (p.x > maxX) maxX = p.x
                        if (p.y > maxY) maxY = p.y
                    }
                    val pad = annotation.strokeWidthRatio * 0.6f
                    NormalizedRect(minX - pad, minY - pad, maxX + pad, maxY + pad)
                }
            }

            is PdfAnnotation.Shape -> NormalizedRect(
                min(annotation.start.x, annotation.end.x),
                min(annotation.start.y, annotation.end.y),
                max(annotation.start.x, annotation.end.x),
                max(annotation.start.y, annotation.end.y)
            ).expanded(annotation.strokeWidthRatio * 0.5f)

            is PdfAnnotation.Text -> annotation.bounds.normalized()
            is PdfAnnotation.Redaction -> annotation.rect.normalized()
            is PdfAnnotation.Signature -> annotation.bounds.normalized()
            is PdfAnnotation.Stamp -> annotation.bounds.normalized()
            is PdfAnnotation.ImageOverlay -> annotation.bounds.normalized()
        }

        // Ensure lines/dots always have a grabbable selection frame.
        val cx = raw.center.x
        val cy = raw.center.y
        val w = max(raw.width, MIN_BOUND_SIZE)
        val h = max(raw.height, MIN_BOUND_SIZE)
        return NormalizedRect(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
    }

    /** Un-rotates [point] around [center] by [-rotationDegrees] in isotropic page space. */
    private fun unrotatePoint(
        point: NormalizedPoint,
        center: NormalizedPoint,
        rotationDegrees: Float,
        pageAspectRatio: Float
    ): NormalizedPoint {
        if (abs(rotationDegrees) < 0.01f) return point
        val rad = -rotationDegrees * (PI / 180.0)
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        val dx = (point.x - center.x) * pageAspectRatio
        val dy = point.y - center.y
        val rx = dx * cosR - dy * sinR
        val ry = dx * sinR + dy * cosR
        return NormalizedPoint(center.x + rx / pageAspectRatio, center.y + ry)
    }

    private fun pointToSegmentDistIsotropic(
        p: NormalizedPoint,
        a: NormalizedPoint,
        b: NormalizedPoint,
        aspect: Float
    ): Float {
        val px = p.x * aspect
        val py = p.y
        val ax = a.x * aspect
        val ay = a.y
        val bx = b.x * aspect
        val by = b.y
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-10f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    fun hitTest(
        annotation: PdfAnnotation,
        point: NormalizedPoint,
        pageAspectRatio: Float,
        toleranceRatio: Float = 0.025f,
        allowInteriorHit: Boolean = true
    ): Boolean {
        val aspect = pageAspectRatio.coerceAtLeast(0.1f)
        val box = boundingBox(annotation)
        val localPt = unrotatePoint(point, box.center, annotation.rotationDegrees, aspect)

        return when (annotation) {
            is PdfAnnotation.Freehand -> {
                val pts = if (annotation.straightLine && annotation.points.size >= 2) {
                    listOf(annotation.points.first(), annotation.points.last())
                } else {
                    annotation.points
                }
                if (pts.isEmpty()) return false
                val tol = max(toleranceRatio, annotation.strokeWidthRatio * 0.7f * aspect)
                if (pts.size == 1) {
                    hypot((localPt.x - pts[0].x) * aspect, localPt.y - pts[0].y) <= tol
                } else {
                    for (i in 0 until pts.size - 1) {
                        if (pointToSegmentDistIsotropic(localPt, pts[i], pts[i + 1], aspect) <= tol) {
                            return true
                        }
                    }
                    false
                }
            }

            is PdfAnnotation.Shape -> {
                val tol = max(toleranceRatio, annotation.strokeWidthRatio * 0.7f * aspect)
                when (annotation.shapeType) {
                    ShapeType.LINE, ShapeType.ARROW, ShapeType.DOUBLE_ARROW ->
                        pointToSegmentDistIsotropic(localPt, annotation.start, annotation.end, aspect) <= tol

                    ShapeType.CHECK -> {
                        val r = NormalizedRect(
                            min(annotation.start.x, annotation.end.x),
                            min(annotation.start.y, annotation.end.y),
                            max(annotation.start.x, annotation.end.x),
                            max(annotation.start.y, annotation.end.y)
                        )
                        val p1 = NormalizedPoint(r.left + r.width * 0.15f, r.top + r.height * 0.55f)
                        val p2 = NormalizedPoint(r.left + r.width * 0.42f, r.top + r.height * 0.82f)
                        val p3 = NormalizedPoint(r.left + r.width * 0.88f, r.top + r.height * 0.20f)
                        pointToSegmentDistIsotropic(localPt, p1, p2, aspect) <= tol ||
                            pointToSegmentDistIsotropic(localPt, p2, p3, aspect) <= tol
                    }

                    ShapeType.CROSS -> {
                        val r = NormalizedRect(
                            min(annotation.start.x, annotation.end.x),
                            min(annotation.start.y, annotation.end.y),
                            max(annotation.start.x, annotation.end.x),
                            max(annotation.start.y, annotation.end.y)
                        )
                        val tl = NormalizedPoint(r.left + r.width * 0.15f, r.top + r.height * 0.15f)
                        val br = NormalizedPoint(r.left + r.width * 0.85f, r.top + r.height * 0.85f)
                        val tr = NormalizedPoint(r.left + r.width * 0.85f, r.top + r.height * 0.15f)
                        val bl = NormalizedPoint(r.left + r.width * 0.15f, r.top + r.height * 0.85f)
                        pointToSegmentDistIsotropic(localPt, tl, br, aspect) <= tol ||
                            pointToSegmentDistIsotropic(localPt, tr, bl, aspect) <= tol
                    }

                    else -> {
                        if (allowInteriorHit || annotation.fillColorArgb != null) {
                            box.contains(localPt, margin = 0.015f)
                        } else {
                            val r = NormalizedRect(
                                min(annotation.start.x, annotation.end.x),
                                min(annotation.start.y, annotation.end.y),
                                max(annotation.start.x, annotation.end.x),
                                max(annotation.start.y, annotation.end.y)
                            )
                            val tl = NormalizedPoint(r.left, r.top)
                            val tr = NormalizedPoint(r.right, r.top)
                            val br = NormalizedPoint(r.right, r.bottom)
                            val bl = NormalizedPoint(r.left, r.bottom)
                            pointToSegmentDistIsotropic(localPt, tl, tr, aspect) <= tol ||
                                pointToSegmentDistIsotropic(localPt, tr, br, aspect) <= tol ||
                                pointToSegmentDistIsotropic(localPt, br, bl, aspect) <= tol ||
                                pointToSegmentDistIsotropic(localPt, bl, tl, aspect) <= tol
                        }
                    }
                }
            }

            is PdfAnnotation.Text,
            is PdfAnnotation.Redaction,
            is PdfAnnotation.Signature,
            is PdfAnnotation.Stamp,
            is PdfAnnotation.ImageOverlay -> box.contains(localPt, margin = 0.015f)
        }
    }

    /**
     * Cuts points/segments inside eraser circle (isotropic page coords) from a Freehand stroke,
     * returning 0..N vector sub-strokes. Returns the original stroke wrapped in a list if untouched.
     */
    fun erasePartialFreehand(
        freehand: PdfAnnotation.Freehand,
        eraserCenter: NormalizedPoint,
        eraserRadiusRatio: Float,
        pageAspectRatio: Float
    ): List<PdfAnnotation.Freehand> {
        val pts = if (freehand.straightLine && freehand.points.size >= 2) {
            subdivideLine(freehand.points.first(), freehand.points.last(), 40)
        } else {
            subdivideLongSegments(freehand.points, 0.012f)
        }
        if (pts.isEmpty()) return emptyList()

        val aspect = pageAspectRatio.coerceAtLeast(0.1f)
        val effectiveRadius = (eraserRadiusRatio + freehand.strokeWidthRatio * 0.5f) * aspect
        val localCenter = unrotatePoint(
            eraserCenter,
            boundingBox(freehand).center,
            freehand.rotationDegrees,
            aspect
        )

        var anyRemoved = false
        val runs = mutableListOf<MutableList<NormalizedPoint>>()
        var current = mutableListOf<NormalizedPoint>()

        for (p in pts) {
            val d = hypot((p.x - localCenter.x) * aspect, p.y - localCenter.y)
            if (d <= effectiveRadius) {
                anyRemoved = true
                if (current.size >= 2) {
                    runs.add(current)
                }
                current = mutableListOf()
            } else {
                current.add(p)
            }
        }
        if (current.size >= 2 || (pts.size == 1 && !anyRemoved)) {
            runs.add(current)
        }

        if (!anyRemoved) return listOf(freehand)
        if (runs.isEmpty()) return emptyList()

        return runs.map { runPts ->
            freehand.copy(
                id = UUID.randomUUID().toString(),
                points = simplifyRdp(runPts, epsilon = 0.0008f),
                straightLine = false
            )
        }
    }

    private fun subdivideLine(
        start: NormalizedPoint,
        end: NormalizedPoint,
        steps: Int
    ): List<NormalizedPoint> = (0..steps).map { i ->
        val t = i.toFloat() / steps
        NormalizedPoint(start.x + (end.x - start.x) * t, start.y + (end.y - start.y) * t)
    }

    private fun subdivideLongSegments(
        points: List<NormalizedPoint>,
        maxStep: Float
    ): List<NormalizedPoint> {
        if (points.size <= 1) return points
        val out = mutableListOf<NormalizedPoint>()
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val dist = hypot(b.x - a.x, b.y - a.y)
            val steps = max(1, (dist / maxStep).toInt())
            for (s in 0 until steps) {
                val t = s.toFloat() / steps
                out.add(NormalizedPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        out.add(points.last())
        return out
    }

    fun translateAnnotation(annotation: PdfAnnotation, dx: Float, dy: Float): PdfAnnotation =
        when (annotation) {
            is PdfAnnotation.Freehand -> annotation.copy(
                points = annotation.points.map {
                    NormalizedPoint(
                        (it.x + dx).coerceIn(-0.05f, 1.05f),
                        (it.y + dy).coerceIn(-0.05f, 1.05f)
                    )
                }
            )

            is PdfAnnotation.Shape -> annotation.copy(
                start = NormalizedPoint(annotation.start.x + dx, annotation.start.y + dy),
                end = NormalizedPoint(annotation.end.x + dx, annotation.end.y + dy)
            )

            is PdfAnnotation.Text -> annotation.copy(bounds = annotation.bounds.translated(dx, dy))
            is PdfAnnotation.Redaction -> annotation.copy(rect = annotation.rect.translated(dx, dy))
            is PdfAnnotation.Signature -> annotation.copy(bounds = annotation.bounds.translated(dx, dy))
            is PdfAnnotation.Stamp -> annotation.copy(bounds = annotation.bounds.translated(dx, dy))
            is PdfAnnotation.ImageOverlay -> annotation.copy(bounds = annotation.bounds.translated(dx, dy))
        }

    fun resizeAnnotation(annotation: PdfAnnotation, newBounds: NormalizedRect): PdfAnnotation {
        val old = boundingBox(annotation)
        val clamped = newBounds.normalized().let {
            val w = max(it.width, MIN_BOUND_SIZE)
            val h = max(it.height, MIN_BOUND_SIZE)
            NormalizedRect(it.left, it.top, it.left + w, it.top + h)
        }
        val oldW = max(old.width, 0.001f)
        val oldH = max(old.height, 0.001f)

        return when (annotation) {
            is PdfAnnotation.Freehand -> annotation.copy(
                points = annotation.points.map { p ->
                    val rx = (p.x - old.left) / oldW
                    val ry = (p.y - old.top) / oldH
                    NormalizedPoint(clamped.left + rx * clamped.width, clamped.top + ry * clamped.height)
                }
            )

            is PdfAnnotation.Shape -> {
                val raw = NormalizedRect(
                    min(annotation.start.x, annotation.end.x),
                    min(annotation.start.y, annotation.end.y),
                    max(annotation.start.x, annotation.end.x),
                    max(annotation.start.y, annotation.end.y)
                )
                val rawW = max(raw.width, 0.001f)
                val rawH = max(raw.height, 0.001f)
                val sx = (annotation.start.x - raw.left) / rawW
                val sy = (annotation.start.y - raw.top) / rawH
                val ex = (annotation.end.x - raw.left) / rawW
                val ey = (annotation.end.y - raw.top) / rawH
                annotation.copy(
                    start = NormalizedPoint(clamped.left + sx * clamped.width, clamped.top + sy * clamped.height),
                    end = NormalizedPoint(clamped.left + ex * clamped.width, clamped.top + ey * clamped.height)
                )
            }

            is PdfAnnotation.Text -> {
                val scale = (clamped.height / oldH).coerceIn(0.4f, 3.0f)
                annotation.copy(
                    bounds = clamped,
                    fontSizeRatio = (annotation.fontSizeRatio * scale).coerceIn(0.014f, 0.14f)
                )
            }

            is PdfAnnotation.Redaction -> annotation.copy(rect = clamped)
            is PdfAnnotation.Signature -> annotation.copy(bounds = clamped)
            is PdfAnnotation.Stamp -> annotation.copy(bounds = clamped)
            is PdfAnnotation.ImageOverlay -> annotation.copy(bounds = clamped)
        }
    }

    fun rotateAnnotation(annotation: PdfAnnotation, degrees: Float): PdfAnnotation {
        val norm = ((degrees % 360f) + 360f) % 360f
        return when (annotation) {
            is PdfAnnotation.Freehand -> annotation.copy(rotationDegrees = norm)
            is PdfAnnotation.Shape -> annotation.copy(rotationDegrees = norm)
            is PdfAnnotation.Text -> annotation.copy(rotationDegrees = norm)
            is PdfAnnotation.Redaction -> annotation.copy(rotationDegrees = norm)
            is PdfAnnotation.Signature -> annotation.copy(rotationDegrees = norm)
            is PdfAnnotation.Stamp -> annotation.copy(rotationDegrees = norm)
            is PdfAnnotation.ImageOverlay -> annotation.copy(rotationDegrees = norm)
        }
    }

    fun duplicateAnnotation(annotation: PdfAnnotation): PdfAnnotation {
        val shifted = translateAnnotation(annotation, 0.03f, 0.03f)
        val newId = UUID.randomUUID().toString()
        return when (shifted) {
            is PdfAnnotation.Freehand -> shifted.copy(id = newId)
            is PdfAnnotation.Shape -> shifted.copy(id = newId)
            is PdfAnnotation.Text -> shifted.copy(id = newId)
            is PdfAnnotation.Redaction -> shifted.copy(id = newId)
            is PdfAnnotation.Signature -> shifted.copy(id = newId)
            is PdfAnnotation.Stamp -> shifted.copy(id = newId)
            is PdfAnnotation.ImageOverlay -> shifted.copy(id = newId)
        }
    }
}
