package website.lamnd.docforgepdf.core.detector

import org.opencv.core.Point

data class DocumentQuadPoints(
    val topLeft: Point,
    val topRight: Point,
    val bottomRight: Point,
    val bottomLeft: Point
) {
    fun toList(): List<Point> = listOf(topLeft, topRight, bottomRight, bottomLeft)
}