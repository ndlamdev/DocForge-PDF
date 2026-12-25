package website.lamnd.docforgepdf.core.detector

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc
import website.lamnd.docforgepdf.core.image.QuadPoints
import kotlin.math.max

/**
 * Engine OpenCV fallback nâng cấp:
 * - Đa kênh: Lab-L (CLAHE cân bằng bóng đổ) và HSV-S (tách giấy trắng khỏi nền màu/gỗ).
 * - Đa chiến lược biên: Auto-Canny + Adaptive Threshold + Morphology Close (xóa chữ bên trong).
 * - Trích xuất tứ giác linh hoạt: convexHull + đa ngưỡng approxPolyDP + minAreaRect cho thẻ bo góc.
 * - Chuẩn hóa & kiểm định toàn bộ qua [QuadGeometry] pure Kotlin.
 */
class EnhancedOpenCvDetector : RectangleDetector {

    private data class Candidate(
        val quad: QuadPoints,
        val score: Float
    )

    override suspend fun detect(bitmap: Bitmap): DetectionResult = withContext(Dispatchers.Default) {
        detectSync(bitmap)
    }

    override fun detectSync(bitmap: Bitmap): DetectionResult {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return DetectionResult.Error(
                code = DetectorErrorCode.INVALID_INPUT_BITMAP,
                message = "Bitmap đầu vào không hợp lệ",
                engine = DetectorEngine.OPENCV_ENHANCED
            )
        }
        if (!OpenCvInitializer.ensureInitialized()) {
            return DetectionResult.Error(
                code = DetectorErrorCode.OPENCV_NOT_INITIALIZED,
                message = "Không thể khởi tạo OpenCV",
                engine = DetectorEngine.OPENCV_ENHANCED
            )
        }

        val startMs = SystemClock.elapsedRealtime()
        var workingBitmap: Bitmap? = null
        val rgba = Mat()
        val resizedRgba = Mat()
        val bgr = Mat()
        val lab = Mat()
        val hsv = Mat()
        val labChannels = ArrayList<Mat>()
        val hsvChannels = ArrayList<Mat>()
        val lClahe = Mat()
        val closeKernel9 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        val closeKernel5 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        val dilateKernel3 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))

        return try {
            val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false).also { workingBitmap = it }
            } else {
                bitmap
            }
            Utils.bitmapToMat(source, rgba)

            val maxDim = max(rgba.cols(), rgba.rows()).toDouble()
            val work = if (maxDim > MAX_DETECT_DIM) {
                val scale = MAX_DETECT_DIM / maxDim
                Imgproc.resize(
                    rgba,
                    resizedRgba,
                    Size(
                        (rgba.cols() * scale).coerceAtLeast(1.0),
                        (rgba.rows() * scale).coerceAtLeast(1.0)
                    ),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA
                )
                resizedRgba
            } else {
                rgba
            }

            Imgproc.cvtColor(work, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV)
            Core.split(lab, labChannels)
            Core.split(hsv, hsvChannels)

            val clahe = Imgproc.createCLAHE(2.0, Size(8.0, 8.0))
            clahe.apply(labChannels[0], lClahe)
            val sChannel = hsvChannels[1]

            val workW = work.cols()
            val workH = work.rows()
            var best: Candidate? = null

            for (channel in listOf(lClahe, sChannel)) {
                val candidate = findBestFromChannel(
                    channel = channel,
                    width = workW,
                    height = workH,
                    closeKernel9 = closeKernel9,
                    closeKernel5 = closeKernel5,
                    dilateKernel3 = dilateKernel3
                )
                if (candidate != null && (best == null || candidate.score > best.score)) {
                    best = candidate
                }
            }

            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            if (best != null) {
                val confidence = (0.40f + best.score.coerceIn(0f, 1f) * 0.45f).coerceIn(0.40f, 0.85f)
                DetectionResult.Found(
                    quad = best.quad,
                    confidence = confidence,
                    engine = DetectorEngine.OPENCV_ENHANCED,
                    inferenceTimeMs = elapsedMs
                )
            } else {
                DetectionResult.NotFound(
                    engine = DetectorEngine.OPENCV_ENHANCED,
                    inferenceTimeMs = elapsedMs
                )
            }
        } catch (t: Throwable) {
            DetectionResult.Error(
                code = DetectorErrorCode.INFERENCE_FAILED,
                message = "Lỗi OpenCV detector: ${t.message ?: t.javaClass.simpleName}",
                engine = DetectorEngine.OPENCV_ENHANCED,
                cause = t
            )
        } finally {
            dilateKernel3.release()
            closeKernel5.release()
            closeKernel9.release()
            lClahe.release()
            labChannels.forEach { it.release() }
            hsvChannels.forEach { it.release() }
            hsv.release()
            lab.release()
            bgr.release()
            resizedRgba.release()
            rgba.release()
            if (workingBitmap != null && workingBitmap !== bitmap) {
                workingBitmap.recycle()
            }
        }
    }

    private fun findBestFromChannel(
        channel: Mat,
        width: Int,
        height: Int,
        closeKernel9: Mat,
        closeKernel5: Mat,
        dilateKernel3: Mat
    ): Candidate? {
        val closed = Mat()
        val blurred = Mat()
        val canny = Mat()
        val dilated = Mat()
        val adaptive = Mat()
        val adaptiveClosed = Mat()

        return try {
            Imgproc.morphologyEx(channel, closed, Imgproc.MORPH_CLOSE, closeKernel9)
            Imgproc.GaussianBlur(closed, blurred, Size(5.0, 5.0), 0.0)

            // Chiến lược 1: Auto-Canny
            val median = calcMedian(blurred)
            val low = max(10.0, 0.66 * median)
            val high = minOf(255.0, max(40.0, 1.33 * median))
            Imgproc.Canny(blurred, canny, low, high)
            Imgproc.dilate(canny, dilated, dilateKernel3)
            val fromCanny = findBestQuadFromBinary(dilated, width, height)

            // Chiến lược 2: Adaptive Threshold (xử lý bóng đổ / nền tương phản mềm)
            Imgproc.adaptiveThreshold(
                blurred,
                adaptive,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                21,
                5.0
            )
            Imgproc.morphologyEx(adaptive, adaptiveClosed, Imgproc.MORPH_CLOSE, closeKernel5)
            val fromAdaptive = findBestQuadFromBinary(adaptiveClosed, width, height)

            listOfNotNull(fromCanny, fromAdaptive).maxByOrNull { it.score }
        } finally {
            adaptiveClosed.release()
            adaptive.release()
            dilated.release()
            canny.release()
            blurred.release()
            closed.release()
        }
    }

    private fun findBestQuadFromBinary(binary: Mat, width: Int, height: Int): Candidate? {
        val hierarchy = Mat()
        val contours = ArrayList<MatOfPoint>()
        val imageArea = width.toDouble() * height.toDouble()
        val minArea = imageArea * 0.04
        val maxArea = imageArea * 0.97

        return try {
            Imgproc.findContours(
                binary,
                contours,
                hierarchy,
                Imgproc.RETR_LIST,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            var best: Candidate? = null
            val topContours = contours
                .sortedByDescending { Geometry.contourArea(it) }
                .take(15)

            for (contour in topContours) {
                val contourArea = Geometry.contourArea(contour)
                if (contourArea < minArea) break
                if (contourArea > maxArea) continue

                val candidate = evaluateContour(contour, contourArea, width, height, imageArea)
                if (candidate != null && (best == null || candidate.score > best.score)) {
                    best = candidate
                }
            }
            best
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
        }
    }

    private fun evaluateContour(
        contour: MatOfPoint,
        contourArea: Double,
        width: Int,
        height: Int,
        imageArea: Double
    ): Candidate? {
        val hullIndices = MatOfInt()
        var hullPointsMat: MatOfPoint? = null
        var hull2f: MatOfPoint2f? = null
        val approx = MatOfPoint2f()

        return try {
            Geometry.convexHull(contour, hullIndices)
            val srcPts = contour.toArray()
            val idxArr = hullIndices.toArray()
            if (idxArr.size < 4) return null

            val hullPts = Array(idxArr.size) { i -> srcPts[idxArr[i]] }
            val hullMat = MatOfPoint(*hullPts).also { hullPointsMat = it }
            val hullArea = Geometry.contourArea(hullMat)
            val h2f = MatOfPoint2f(*hullPts).also { hull2f = it }
            val peri = Geometry.arcLength(h2f, true)

            var chosenQuad: QuadPoints? = null
            var fillRatio = 0.0

            for (eps in APPROX_EPS_FACTORS) {
                Geometry.approxPolyDP(h2f, approx, eps * peri, true)
                val pts = approx.toArray()
                if (pts.size == 4) {
                    val offsets = pts.map { Offset(it.x.toFloat(), it.y.toFloat()) }
                    val normalized = QuadGeometry.normalize(offsets, width, height)
                    if (QuadGeometry.isValidQuad(normalized)) {
                        val quadPxArea = QuadGeometry.quadArea(normalized) * imageArea
                        fillRatio = if (quadPxArea > 1.0) (contourArea / quadPxArea).coerceIn(0.0, 1.0) else 0.0
                        if (fillRatio >= 0.65) {
                            chosenQuad = normalized
                            break
                        }
                    }
                } else if (pts.size in 5..8 && chosenQuad == null) {
                    val rect = Geometry.minAreaRect(h2f)
                    val rectArea = rect.size.width * rect.size.height
                    if (rectArea > 1.0 && hullArea / rectArea >= 0.82) {
                        val boxPts = Array(4) { Point() }
                        rect.points(boxPts)
                        val offsets = boxPts.map { Offset(it.x.toFloat(), it.y.toFloat()) }
                        val normalized = QuadGeometry.normalize(offsets, width, height)
                        if (QuadGeometry.isValidQuad(normalized)) {
                            fillRatio = (contourArea / rectArea).coerceIn(0.0, 1.0)
                            chosenQuad = normalized
                        }
                    }
                }
            }

            val quad = chosenQuad ?: return null
            val areaRatio = QuadGeometry.quadArea(quad).coerceIn(0f, 1f)
            val rectangularity = (1f - QuadGeometry.maxCornerAbsCosine(quad)).coerceIn(0f, 1f)
            val score = (areaRatio * 0.50f + fillRatio.toFloat() * 0.30f + rectangularity * 0.20f)
                .coerceIn(0f, 1f)

            Candidate(quad = quad, score = score)
        } finally {
            approx.release()
            hull2f?.release()
            hullPointsMat?.release()
            hullIndices.release()
        }
    }

    private fun calcMedian(gray: Mat): Double {
        val total = gray.rows() * gray.cols()
        if (total <= 0) return 128.0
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

    override fun warmup() {
        OpenCvInitializer.ensureInitialized()
    }

    override fun close() {
        // Không giữ native session lâu dài.
    }

    companion object {
        private const val MAX_DETECT_DIM = 512.0
        private val APPROX_EPS_FACTORS = doubleArrayOf(0.015, 0.025, 0.04, 0.06)
    }
}
