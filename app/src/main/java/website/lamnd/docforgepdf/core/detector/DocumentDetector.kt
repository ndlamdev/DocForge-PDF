package website.lamnd.docforgepdf.core.detector

import org.opencv.core.Point
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

object DocumentDetector {

    internal fun orderCorners(pts: Array<Point>): DocumentQuadPoints {
        val cx = pts.sumOf { it.x } / 4.0
        val cy = pts.sumOf { it.y } / 4.0
        val clockwise = pts.sortedBy { atan2(it.y - cy, it.x - cx) }
        val tlIndex = clockwise.indices.minByOrNull { clockwise[it].x + clockwise[it].y } ?: 0
        return DocumentQuadPoints(
            topLeft = clockwise[tlIndex],
            topRight = clockwise[(tlIndex + 1) % 4],
            bottomRight = clockwise[(tlIndex + 2) % 4],
            bottomLeft = clockwise[(tlIndex + 3) % 4]
        )
    }

    internal fun isReasonableRectangle(
        quad: DocumentQuadPoints,
        area: Double,
        imageArea: Double,
        minSide: Double
    ): Boolean {
        if (area > imageArea * 0.96) return false
        val topW = hypot(quad.topRight.x - quad.topLeft.x, quad.topRight.y - quad.topLeft.y)
        val botW = hypot(quad.bottomRight.x - quad.bottomLeft.x, quad.bottomRight.y - quad.bottomLeft.y)
        val leftH = hypot(quad.bottomLeft.x - quad.topLeft.x, quad.bottomLeft.y - quad.topLeft.y)
        val rightH = hypot(quad.bottomRight.x - quad.topRight.x, quad.bottomRight.y - quad.topRight.y)

        if (minOf(topW, botW, leftH, rightH) < minSide) return false
        if (minOf(topW, botW) / max(topW, botW) < 0.45) return false
        if (minOf(leftH, rightH) / max(leftH, rightH) < 0.45) return false

        val corners = quad.toList()
        for (i in 0 until 4) {
            val prev = corners[(i + 3) % 4]
            val curr = corners[i]
            val next = corners[(i + 1) % 4]
            val cos = abs(angleCosine(prev, curr, next))
            if (cos > 0.38) return false
        }
        return true
    }

    private fun angleCosine(a: Point, b: Point, c: Point): Double {
        val dx1 = a.x - b.x
        val dy1 = a.y - b.y
        val dx2 = c.x - b.x
        val dy2 = c.y - b.y
        val denom = hypot(dx1, dy1) * hypot(dx2, dy2)
        return if (denom < 1e-6) 1.0 else (dx1 * dx2 + dy1 * dy2) / denom
    }
}