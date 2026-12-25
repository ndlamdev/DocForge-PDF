package website.lamnd.docforgepdf.core.detector

import androidx.compose.ui.geometry.Offset
import org.opencv.core.Point
import website.lamnd.docforgepdf.core.image.QuadPoints

data class DocumentQuadPoints(
    val topLeft: Point,
    val topRight: Point,
    val bottomRight: Point,
    val bottomLeft: Point
) {
    fun toList(): List<Point> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    /** Chuẩn hóa về [0f..1f] để vẽ lên Compose Canvas không phụ thuộc kích thước ảnh. */
    fun toNormalizedOffsets(imageWidth: Int, imageHeight: Int): List<Offset> {
        val w = imageWidth.coerceAtLeast(1).toFloat()
        val h = imageHeight.coerceAtLeast(1).toFloat()
        return toList().map {
            Offset(
                (it.x / w).toFloat().coerceIn(0f, 1f),
                (it.y / h).toFloat().coerceIn(0f, 1f)
            )
        }
    }

    fun toQuadPoints(imageWidth: Int, imageHeight: Int): QuadPoints {
        val pts = toNormalizedOffsets(imageWidth, imageHeight)
        return QuadPoints(
            topLeft = pts[0],
            topRight = pts[1],
            bottomRight = pts[2],
            bottomLeft = pts[3]
        )
    }

    /** Quy đổi ngược từ tọa độ chuẩn hóa [0f..1f] sang tọa độ pixel của ảnh gốc (khi chụp). */
    fun scaledTo(targetWidth: Int, targetHeight: Int): DocumentQuadPoints =
        scaleBy(targetWidth.toDouble(), targetHeight.toDouble())

    fun scaleBy(sx: Double, sy: Double = sx): DocumentQuadPoints = DocumentQuadPoints(
        topLeft = Point(topLeft.x * sx, topLeft.y * sy),
        topRight = Point(topRight.x * sx, topRight.y * sy),
        bottomRight = Point(bottomRight.x * sx, bottomRight.y * sy),
        bottomLeft = Point(bottomLeft.x * sx, bottomLeft.y * sy)
    )
}