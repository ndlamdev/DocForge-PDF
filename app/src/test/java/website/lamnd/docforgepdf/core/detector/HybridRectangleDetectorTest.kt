package website.lamnd.docforgepdf.core.detector

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import website.lamnd.docforgepdf.core.image.QuadPoints
import java.lang.reflect.Proxy

class HybridRectangleDetectorTest {

    private class FakeDetector(
        private val result: DetectionResult
    ) : RectangleDetector {
        var detectSyncCalls = 0
        var warmupCalls = 0
        var closeCalls = 0

        override suspend fun detect(bitmap: Bitmap): DetectionResult = detectSync(bitmap)

        override fun detectSync(bitmap: Bitmap): DetectionResult {
            detectSyncCalls++
            return result
        }

        override fun warmup() {
            warmupCalls++
        }

        override fun close() {
            closeCalls++
        }
    }

    private val dummyQuadA = QuadPoints(
        topLeft = Offset(0.1f, 0.1f),
        topRight = Offset(0.9f, 0.1f),
        bottomRight = Offset(0.9f, 0.9f),
        bottomLeft = Offset(0.1f, 0.9f)
    )

    private val dummyQuadB = QuadPoints(
        topLeft = Offset(0.2f, 0.2f),
        topRight = Offset(0.8f, 0.2f),
        bottomRight = Offset(0.8f, 0.8f),
        bottomLeft = Offset(0.2f, 0.8f)
    )

    private fun fakeBitmap(): Bitmap {
        // JVM unit tests use Android stub Bitmap which isn't constructed directly;
        // HybridRectangleDetector delegates Bitmap untouched to fake detectors.
        @Suppress("UNCHECKED_CAST")
        return sun.misc.Unsafe::class.java
            .getDeclaredField("theUnsafe")
            .apply { isAccessible = true }
            .get(null)
            .let { unsafe ->
                val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
                allocate.invoke(unsafe, Bitmap::class.java) as Bitmap
            }
    }

    @Test
    fun primaryHighConfidenceSkipsFallback() {
        val primary = FakeDetector(
            DetectionResult.Found(dummyQuadA, confidence = 0.90f, DetectorEngine.ONNX_DOC_ALIGNER, 10L)
        )
        val fallback = FakeDetector(
            DetectionResult.Found(dummyQuadB, confidence = 0.80f, DetectorEngine.OPENCV_ENHANCED, 15L)
        )
        val hybrid = HybridRectangleDetector(primary, fallback, minPrimaryConfidence = 0.45f)

        val result = hybrid.detectSync(fakeBitmap())
        assertTrue(result is DetectionResult.Found)
        assertEquals(DetectorEngine.ONNX_DOC_ALIGNER, (result as DetectionResult.Found).engine)
        assertEquals(1, primary.detectSyncCalls)
        assertEquals(0, fallback.detectSyncCalls)
    }

    @Test
    fun primaryNotFoundFallsBack() {
        val primary = FakeDetector(DetectionResult.NotFound(DetectorEngine.ONNX_DOC_ALIGNER, 8L))
        val fallback = FakeDetector(
            DetectionResult.Found(dummyQuadB, confidence = 0.72f, DetectorEngine.OPENCV_ENHANCED, 12L)
        )
        val hybrid = HybridRectangleDetector(primary, fallback)

        val result = hybrid.detectSync(fakeBitmap())
        assertTrue(result is DetectionResult.Found)
        assertEquals(DetectorEngine.OPENCV_ENHANCED, (result as DetectionResult.Found).engine)
        assertEquals(1, primary.detectSyncCalls)
        assertEquals(1, fallback.detectSyncCalls)
    }

    @Test
    fun primaryErrorFallsBack() {
        val primary = FakeDetector(
            DetectionResult.Error(DetectorErrorCode.MODEL_LOAD_FAILED, "missing", DetectorEngine.ONNX_DOC_ALIGNER)
        )
        val fallback = FakeDetector(
            DetectionResult.Found(dummyQuadB, confidence = 0.65f, DetectorEngine.OPENCV_ENHANCED, 12L)
        )
        val hybrid = HybridRectangleDetector(primary, fallback)

        val result = hybrid.detectSync(fakeBitmap())
        assertTrue(result is DetectionResult.Found)
        assertEquals(DetectorEngine.OPENCV_ENHANCED, (result as DetectionResult.Found).engine)
    }

    @Test
    fun primaryLowConfidencePrefersFallbackOrKeepsPrimaryWhenFallbackMisses() {
        val primaryLow = FakeDetector(
            DetectionResult.Found(dummyQuadA, confidence = 0.30f, DetectorEngine.ONNX_DOC_ALIGNER, 10L)
        )
        val fallbackFound = FakeDetector(
            DetectionResult.Found(dummyQuadB, confidence = 0.70f, DetectorEngine.OPENCV_ENHANCED, 15L)
        )
        val resultWithFallback = HybridRectangleDetector(primaryLow, fallbackFound).detectSync(fakeBitmap())
        assertTrue(resultWithFallback is DetectionResult.Found)
        assertEquals(DetectorEngine.OPENCV_ENHANCED, (resultWithFallback as DetectionResult.Found).engine)

        val fallbackMiss = FakeDetector(DetectionResult.NotFound(DetectorEngine.OPENCV_ENHANCED, 10L))
        val resultKeepPrimary = HybridRectangleDetector(primaryLow, fallbackMiss).detectSync(fakeBitmap())
        assertTrue(resultKeepPrimary is DetectionResult.Found)
        assertEquals(DetectorEngine.ONNX_DOC_ALIGNER, (resultKeepPrimary as DetectionResult.Found).engine)
    }

    @Test
    fun bothErrorReturnsErrorAndCloseClosesBoth() {
        val primary = FakeDetector(
            DetectionResult.Error(DetectorErrorCode.MODEL_NOT_FOUND, "missing", DetectorEngine.ONNX_DOC_ALIGNER)
        )
        val fallback = FakeDetector(
            DetectionResult.Error(DetectorErrorCode.OPENCV_NOT_INITIALIZED, "no cv", DetectorEngine.OPENCV_ENHANCED)
        )
        val hybrid = HybridRectangleDetector(primary, fallback)

        val result = hybrid.detectSync(fakeBitmap())
        assertTrue(result is DetectionResult.Error)

        hybrid.close()
        assertEquals(1, primary.closeCalls)
        assertEquals(1, fallback.closeCalls)
    }
}
