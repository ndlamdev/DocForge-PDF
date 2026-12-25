package website.lamnd.docforgepdf.core.detector

import androidx.compose.ui.geometry.Offset
import website.lamnd.docforgepdf.core.image.QuadPoints
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * Các hàm hình học pure Kotlin (không phụ thuộc OpenCV native) cho tứ giác chuẩn hóa [0f..1f].
 */
object QuadGeometry {

    fun orderCorners(points: List<Offset>): QuadPoints {
        require(points.size == 4) { "Expected exactly 4 corner points, got ${points.size}" }
        val cx = points.sumOf { it.x.toDouble() } / 4.0
        val cy = points.sumOf { it.y.toDouble() } / 4.0

        val clockwise = points.sortedBy { atan2(it.y.toDouble() - cy, it.x.toDouble() - cx) }
        val tlIndex = clockwise.indices.minWithOrNull(
            compareBy<Int> { clockwise[it].x + clockwise[it].y }
                .thenBy { clockwise[it].y }
                .thenBy { clockwise[it].x }
        ) ?: 0

        return QuadPoints(
            topLeft = clockwise[tlIndex],
            topRight = clockwise[(tlIndex + 1) % 4],
            bottomRight = clockwise[(tlIndex + 2) % 4],
            bottomLeft = clockwise[(tlIndex + 3) % 4]
        )
    }

    fun quadArea(quad: QuadPoints): Float {
        val pts = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        var sum = 0.0
        for (i in 0 until 4) {
            val p1 = pts[i]
            val p2 = pts[(i + 1) % 4]
            sum += p1.x.toDouble() * p2.y.toDouble() - p2.x.toDouble() * p1.y.toDouble()
        }
        return (abs(sum) * 0.5).toFloat()
    }

    fun isConvex(quad: QuadPoints): Boolean {
        val pts = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        var positive = 0
        var negative = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) <= 1e-6f) return false
            if (cross > 0f) positive++ else negative++
        }
        return positive == 4 || negative == 4
    }

    fun isValidQuad(
        quad: QuadPoints,
        minAreaRatio: Float = 0.04f,
        maxAreaRatio: Float = 0.97f,
        minSideRatio: Float = 0.10f,
        minOppositeSideRatio: Float = 0.35f,
        maxAngleCos: Float = 0.50f
    ): Boolean {
        val corners = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        if (corners.any { !it.x.isFinite() || !it.y.isFinite() }) return false
        if (corners.any { it.x !in 0f..1f || it.y !in 0f..1f }) return false
        if (!isConvex(quad)) return false

        val area = quadArea(quad)
        if (area < minAreaRatio || area > maxAreaRatio) return false

        val topW = distance(quad.topLeft, quad.topRight)
        val botW = distance(quad.bottomLeft, quad.bottomRight)
        val leftH = distance(quad.topLeft, quad.bottomLeft)
        val rightH = distance(quad.topRight, quad.bottomRight)

        if (minOf(topW, botW, leftH, rightH) < minSideRatio) return false
        if (minOf(topW, botW) / max(topW, botW) < minOppositeSideRatio) return false
        if (minOf(leftH, rightH) / max(leftH, rightH) < minOppositeSideRatio) return false

        for (i in 0 until 4) {
            val prev = corners[(i + 3) % 4]
            val curr = corners[i]
            val next = corners[(i + 1) % 4]
            if (abs(angleCosine(prev, curr, next)) > maxAngleCos) return false
        }
        return true
    }

    fun normalize(points: List<Offset>, width: Int, height: Int): QuadPoints {
        require(points.size == 4) { "Expected exactly 4 corner points, got ${points.size}" }
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        val normalized = points.map { pt ->
            Offset(
                x = (pt.x / w).coerceIn(0f, 1f),
                y = (pt.y / h).coerceIn(0f, 1f)
            )
        }
        return orderCorners(normalized)
    }

    fun distance(a: Offset, b: Offset): Float = hypot(b.x - a.x, b.y - a.y)

    fun maxCornerAbsCosine(quad: QuadPoints): Float {
        val corners = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        var maxCos = 0f
        for (i in 0 until 4) {
            val prev = corners[(i + 3) % 4]
            val curr = corners[i]
            val next = corners[(i + 1) % 4]
            maxCos = max(maxCos, abs(angleCosine(prev, curr, next)))
        }
        return maxCos
    }

    private fun angleCosine(a: Offset, b: Offset, c: Offset): Float {
        val dx1 = a.x - b.x
        val dy1 = a.y - b.y
        val dx2 = c.x - b.x
        val dy2 = c.y - b.y
        val denom = hypot(dx1, dy1) * hypot(dx2, dy2)
        return if (denom < 1e-6f) 1f else (dx1 * dx2 + dy1 * dy2) / denom
    }
}
