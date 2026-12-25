package website.lamnd.docforgepdf.ui.scanner.camera

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Point
import website.lamnd.docforgepdf.core.detector.DocumentDetector
import website.lamnd.docforgepdf.core.image.QuadPoints

class AutoCaptureTrackerTest {

    private val steadyQuad = QuadPoints(
        topLeft = Offset(0.15f, 0.15f),
        topRight = Offset(0.85f, 0.15f),
        bottomRight = Offset(0.85f, 0.85f),
        bottomLeft = Offset(0.15f, 0.85f)
    )

    @Test
    fun triggersAutoCaptureOnlyAfterConfiguredDurationAndSurvivesBriefDropout() {
        val tracker = AutoCaptureTracker(gracePeriodMs = 300L)
        val delayMs = 2000L

        val s0 = tracker.onFrame(steadyQuad, nowMs = 1000L, autoCaptureEnabled = true, autoCaptureDelayMs = delayMs)
        assertFalse(s0.triggerAutoCapture)
        assertEquals(0f, s0.holdProgress, 0.001f)

        val s1 = tracker.onFrame(steadyQuad, nowMs = 2000L, autoCaptureEnabled = true, autoCaptureDelayMs = delayMs)
        assertFalse(s1.triggerAutoCapture)
        assertEquals(0.5f, s1.holdProgress, 0.01f)

        // Mất nhận diện ngắn 150ms (< 300ms grace period) không làm mất tiến trình giữ khung
        val dropout = tracker.onFrame(null, nowMs = 2150L, autoCaptureEnabled = true, autoCaptureDelayMs = delayMs)
        assertNotNull(dropout.detectedQuad)
        assertFalse(dropout.triggerAutoCapture)
        assertTrue(dropout.holdProgress > 0.5f)

        // Đủ 2000ms kể từ t=1000L -> kích hoạt tự động chụp
        val done = tracker.onFrame(steadyQuad, nowMs = 3000L, autoCaptureEnabled = true, autoCaptureDelayMs = delayMs)
        assertTrue(done.triggerAutoCapture)
        assertEquals(1f, done.holdProgress, 0.001f)
    }

    @Test
    fun resetsTimerOnLargeMovementOrProlongedLossOrEdgeClip() {
        val tracker = AutoCaptureTracker(gracePeriodMs = 300L)

        tracker.onFrame(steadyQuad, nowMs = 1000L, autoCaptureEnabled = true, autoCaptureDelayMs = 1500L)
        val mid = tracker.onFrame(steadyQuad, nowMs = 1800L, autoCaptureEnabled = true, autoCaptureDelayMs = 1500L)
        assertTrue(mid.holdProgress > 0.5f)

        // Dịch chuyển mạnh -> reset bộ đếm
        val shifted = QuadPoints(
            topLeft = Offset(0.30f, 0.25f),
            topRight = Offset(0.92f, 0.25f),
            bottomRight = Offset(0.92f, 0.90f),
            bottomLeft = Offset(0.30f, 0.90f)
        )
        val afterMove = tracker.onFrame(shifted, nowMs = 1900L, autoCaptureEnabled = true, autoCaptureDelayMs = 1500L)
        assertEquals(0f, afterMove.holdProgress, 0.001f)
        assertFalse(afterMove.triggerAutoCapture)

        // Cạnh sát mép khung hình -> không cho phép tự chụp
        val clipped = shifted.copy(topRight = Offset(0.995f, 0.25f))
        val afterClip = tracker.onFrame(clipped, nowMs = 2500L, autoCaptureEnabled = true, autoCaptureDelayMs = 1500L)
        assertEquals(0f, afterClip.holdProgress, 0.001f)
        assertFalse(afterClip.triggerAutoCapture)

        // Mất vật thể quá gracePeriod -> xóa quad
        val lost = tracker.onFrame(null, nowMs = 3000L, autoCaptureEnabled = true, autoCaptureDelayMs = 1500L)
        assertNull(lost.detectedQuad)
    }

    @Test
    fun disabledAutoCaptureStillTracksQuadWithoutTriggering() {
        val tracker = AutoCaptureTracker()
        tracker.onFrame(steadyQuad, nowMs = 1000L, autoCaptureEnabled = false, autoCaptureDelayMs = 1000L)
        val later = tracker.onFrame(steadyQuad, nowMs = 5000L, autoCaptureEnabled = false, autoCaptureDelayMs = 1000L)
        assertNotNull(later.detectedQuad)
        assertFalse(later.triggerAutoCapture)
        assertEquals(0f, later.holdProgress, 0.001f)
    }

    @Test
    fun detectorOrdersRotatedRectangleCornersAndRejectsSkewedShape() {
        // Hình chữ nhật xoay nghiêng 30 độ vẫn phân biệt đủ 4 góc TL, TR, BR, BL
        val unordered = arrayOf(
            Point(320.0, 390.0), // BR
            Point(170.0, 120.0), // TL
            Point(110.0, 310.0), // BL
            Point(380.0, 200.0)  // TR
        )
        val ordered = DocumentDetector.orderCorners(unordered)
        assertEquals(170.0, ordered.topLeft.x, 0.01)
        assertEquals(380.0, ordered.topRight.x, 0.01)
        assertEquals(320.0, ordered.bottomRight.x, 0.01)
        assertEquals(110.0, ordered.bottomLeft.x, 0.01)

        assertTrue(
            DocumentDetector.isReasonableRectangle(
                quad = ordered,
                area = 52000.0,
                imageArea = 500.0 * 500.0,
                minSide = 75.0
            )
        )

        // Hình thoi góc nhọn bị loại vì không phải hình chữ nhật
        val diamond = DocumentDetector.orderCorners(
            arrayOf(
                Point(250.0, 50.0),
                Point(450.0, 250.0),
                Point(250.0, 450.0),
                Point(220.0, 250.0)
            )
        )
        assertFalse(
            DocumentDetector.isReasonableRectangle(
                quad = diamond,
                area = 46000.0,
                imageArea = 500.0 * 500.0,
                minSide = 75.0
            )
        )
    }
}
