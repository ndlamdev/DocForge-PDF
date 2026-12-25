package website.lamnd.docforgepdf.core.detector

import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

object DocumentDetector {

    private const val MAX_DETECT_DIM = 512.0
    private val APPROX_EPS_FACTORS = doubleArrayOf(0.02, 0.035)

    /**
     * Nhận diện vật thể hình chữ nhật (tài liệu, thẻ, trang sách) lớn nhất trong khung hình.
     * @param rgbaMat Ảnh định dạng RGBA (đã xoay đúng chiều hiển thị)
     */
    fun detectDocumentQuad(rgbaMat: Mat): DocumentQuadPoints? {
        if (rgbaMat.empty()) return null

        val gray = Mat()
        val resizedGray = Mat()
        val blurred = Mat()
        val edged = Mat()
        val thresh = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))

        return try {
            Imgproc.cvtColor(rgbaMat, gray, Imgproc.COLOR_RGBA2GRAY)

            val maxDim = max(gray.cols(), gray.rows()).toDouble()
            val scale = if (maxDim > MAX_DETECT_DIM) MAX_DETECT_DIM / maxDim else 1.0
            val workGray = if (scale < 1.0) {
                Imgproc.resize(
                    gray,
                    resizedGray,
                    Size(gray.cols() * scale, gray.rows() * scale),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA
                )
                resizedGray
            } else {
                gray
            }

            Imgproc.GaussianBlur(workGray, blurred, Size(5.0, 5.0), 0.0)

            val median = calcMedian(blurred)
            val low = max(10.0, 0.66 * median)
            val high = minOf(255.0, max(40.0, 1.33 * median))
            Imgproc.Canny(blurred, edged, low, high)

            var detected = findBestRectangle(edged, workGray.cols(), workGray.rows(), kernel)

            // Fallback Otsu cho vật thể tương phản mềm hoặc nền đồng nhất
            if (detected == null) {
                Imgproc.threshold(
                    blurred,
                    thresh,
                    0.0,
                    255.0,
                    Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU
                )
                Imgproc.Canny(thresh, edged, 50.0, 150.0)
                detected = findBestRectangle(edged, workGray.cols(), workGray.rows(), kernel)
            }

            if (scale < 1.0) detected?.scaleBy(1.0 / scale) else detected
        } finally {
            kernel.release()
            thresh.release()
            edged.release()
            blurred.release()
            resizedGray.release()
            gray.release()
        }
    }

    private fun findBestRectangle(
        edged: Mat,
        cols: Int,
        rows: Int,
        kernel: Mat
    ): DocumentQuadPoints? {
        val dilated = Mat()
        val hierarchy = Mat()
        val contours = ArrayList<MatOfPoint>()

        return try {
            Imgproc.dilate(edged, dilated, kernel)
            Imgproc.findContours(
                dilated,
                contours,
                hierarchy,
                Imgproc.RETR_LIST,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            val imageArea = rows.toDouble() * cols.toDouble()
            val minSide = minOf(cols, rows) * 0.15
            var bestQuad: DocumentQuadPoints? = null
            var bestArea = imageArea * 0.08

            val sortedContours = contours
                .sortedByDescending { Geometry.contourArea(it) }
                .take(15)

            for (contour in sortedContours) {
                val contourArea = Geometry.contourArea(contour)
                if (contourArea <= bestArea) break
                if (contourArea > imageArea * 0.96) continue

                val curve = MatOfPoint2f(*contour.toArray())
                val approx = MatOfPoint2f()
                try {
                    val peri = Geometry.arcLength(curve, true)
                    for (eps in APPROX_EPS_FACTORS) {
                        Geometry.approxPolyDP(curve, approx, eps * peri, true)
                        val points = approx.toArray()
                        if (points.size != 4) continue

                        val poly = MatOfPoint(*points)
                        val isConvex = try {
                            Geometry.isContourConvex(poly)
                        } finally {
                            poly.release()
                        }
                        if (!isConvex) continue

                        val ordered = orderCorners(points)
                        val quadArea = quadArea(ordered)
                        if (quadArea > bestArea &&
                            isReasonableRectangle(ordered, quadArea, imageArea, minSide)
                        ) {
                            bestArea = quadArea
                            bestQuad = ordered
                            break
                        }
                    }
                } finally {
                    approx.release()
                    curve.release()
                }
            }

            bestQuad
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            dilated.release()
        }
    }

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

    private fun quadArea(q: DocumentQuadPoints): Double {
        val pts = q.toList()
        var sum = 0.0
        for (i in 0 until 4) {
            val p1 = pts[i]
            val p2 = pts[(i + 1) % 4]
            sum += (p1.x * p2.y - p2.x * p1.y)
        }
        return abs(sum) * 0.5
    }

    private fun calcMedian(gray: Mat): Double {
        val total = gray.rows() * gray.cols()
        val buf = ByteArray(total)
        gray.get(0, 0, buf)
        val hist = IntArray(256)
        for (b in buf) hist[b.toInt() and 0xFF]++
        var count = 0
        val target = total / 2
        for (i in 0..255) {
            count += hist[i]
            if (count >= target) return i.toDouble()
        }
        return 128.0
    }

    fun warpDocument(srcRgba: Mat, quad: DocumentQuadPoints): Mat {
        val widthTop = hypot(quad.topRight.x - quad.topLeft.x, quad.topRight.y - quad.topLeft.y)
        val widthBottom = hypot(quad.bottomRight.x - quad.bottomLeft.x, quad.bottomRight.y - quad.bottomLeft.y)
        val maxWidth = max(widthTop, widthBottom).toInt().coerceAtLeast(1)

        val heightLeft = hypot(quad.bottomLeft.x - quad.topLeft.x, quad.bottomLeft.y - quad.topLeft.y)
        val heightRight = hypot(quad.bottomRight.x - quad.topRight.x, quad.bottomRight.y - quad.topRight.y)
        val maxHeight = max(heightLeft, heightRight).toInt().coerceAtLeast(1)

        val srcMat = MatOfPoint2f(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        val dstMat = MatOfPoint2f(
            Point(0.0, 0.0),
            Point(maxWidth.toDouble(), 0.0),
            Point(maxWidth.toDouble(), maxHeight.toDouble()),
            Point(0.0, maxHeight.toDouble())
        )

        val transform = Geometry.getPerspectiveTransform(srcMat, dstMat)
        val dstRgba = Mat()
        Imgproc.warpPerspective(srcRgba, dstRgba, transform, Size(maxWidth.toDouble(), maxHeight.toDouble()))

        srcMat.release()
        dstMat.release()
        transform.release()
        return dstRgba
    }
}