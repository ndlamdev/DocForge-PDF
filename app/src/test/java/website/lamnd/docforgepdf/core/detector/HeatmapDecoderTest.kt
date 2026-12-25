package website.lamnd.docforgepdf.core.detector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp

class HeatmapDecoderTest {

    private fun writeGaussianPeak(
        buf: FloatArray,
        channel: Int,
        height: Int,
        width: Int,
        cx: Float,
        cy: Float,
        amplitude: Float = 0.95f,
        sigma: Float = 2.0f
    ) {
        val base = channel * height * width
        val twoSigmaSq = 2f * sigma * sigma
        for (y in 0 until height) {
            for (x in 0 until width) {
                val dx = x - cx
                val dy = y - cy
                val v = amplitude * exp(-(dx * dx + dy * dy) / twoSigmaSq)
                val idx = base + y * width + x
                if (v > buf[idx]) buf[idx] = v
            }
        }
    }

    @Test
    fun decodesFourGaussianPeaksWithSubPixelAccuracy() {
        val h = 128
        val w = 128
        val heatmaps = FloatArray(4 * h * w)

        val expected = listOf(
            20.3f to 16.7f,   // TL
            106.2f to 19.4f,  // TR
            109.6f to 108.1f, // BR
            18.4f to 104.8f   // BL
        )
        expected.forEachIndexed { c, (x, y) ->
            writeGaussianPeak(heatmaps, c, h, w, x, y, amplitude = 0.92f)
        }

        val decoded = HeatmapDecoder.decode(heatmaps, channels = 4, height = h, width = w)
        assertNotNull(decoded)
        decoded!!

        assertEquals((expected[0].first + 0.5f) / w, decoded.quad.topLeft.x, 0.02f)
        assertEquals((expected[0].second + 0.5f) / h, decoded.quad.topLeft.y, 0.02f)
        assertEquals((expected[1].first + 0.5f) / w, decoded.quad.topRight.x, 0.02f)
        assertEquals((expected[2].first + 0.5f) / w, decoded.quad.bottomRight.x, 0.02f)
        assertEquals((expected[3].second + 0.5f) / h, decoded.quad.bottomLeft.y, 0.02f)
        assertTrue(decoded.confidence > 0.85f)
    }

    @Test
    fun returnsNullWhenOneCornerIsBelowThreshold() {
        val h = 64
        val w = 64
        val heatmaps = FloatArray(4 * h * w)

        writeGaussianPeak(heatmaps, 0, h, w, 10f, 10f, amplitude = 0.9f)
        writeGaussianPeak(heatmaps, 1, h, w, 54f, 10f, amplitude = 0.9f)
        writeGaussianPeak(heatmaps, 2, h, w, 54f, 54f, amplitude = 0.9f)
        writeGaussianPeak(heatmaps, 3, h, w, 10f, 54f, amplitude = 0.15f) // below 0.30

        assertNull(HeatmapDecoder.decode(heatmaps, 4, h, w, heatmapThreshold = 0.30f))
    }

    @Test
    fun distantNoiseBlobDoesNotPullCentroid() {
        val h = 128
        val w = 128
        val heatmaps = FloatArray(4 * h * w)

        writeGaussianPeak(heatmaps, 0, h, w, 20f, 20f, amplitude = 0.95f)
        // Secondary weaker blob far away
        writeGaussianPeak(heatmaps, 0, h, w, 100f, 100f, amplitude = 0.70f, sigma = 4.0f)
        writeGaussianPeak(heatmaps, 1, h, w, 108f, 20f, amplitude = 0.95f)
        writeGaussianPeak(heatmaps, 2, h, w, 108f, 108f, amplitude = 0.95f)
        writeGaussianPeak(heatmaps, 3, h, w, 20f, 108f, amplitude = 0.95f)

        val decoded = HeatmapDecoder.decode(heatmaps, 4, h, w)
        assertNotNull(decoded)
        decoded!!

        assertEquals(20.5f / w, decoded.quad.topLeft.x, 0.02f)
        assertEquals(20.5f / h, decoded.quad.topLeft.y, 0.02f)
    }

    @Test
    fun returnsNullForCollinearOrConcaveCorners() {
        val h = 64
        val w = 64
        val heatmaps = FloatArray(4 * h * w)

        writeGaussianPeak(heatmaps, 0, h, w, 10f, 32f, amplitude = 0.9f)
        writeGaussianPeak(heatmaps, 1, h, w, 24f, 32f, amplitude = 0.9f)
        writeGaussianPeak(heatmaps, 2, h, w, 40f, 32f, amplitude = 0.9f)
        writeGaussianPeak(heatmaps, 3, h, w, 54f, 32f, amplitude = 0.9f)

        assertNull(HeatmapDecoder.decode(heatmaps, 4, h, w))
    }
}
