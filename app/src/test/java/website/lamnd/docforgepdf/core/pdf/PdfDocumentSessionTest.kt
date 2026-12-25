package website.lamnd.docforgepdf.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfDocumentSessionTest {

    private val defaultConfig = PdfSessionConfig(
        maxCacheBytes = 16L * 1024 * 1024,
        maxRenderDimensionPx = 2800,
        maxRenderPixels = 10_000_000,
        widthBucketStepPx = 128
    )

    @Test
    fun computeRenderSize_standardA4_preservesAspectRatio() {
        val (w, h) = PdfDocumentSession.computeRenderSize(595, 842, 1200, defaultConfig)
        assertEquals(1200, w)
        assertEquals(1698, h)
        assertTrue(w.toLong() * h.toLong() <= defaultConfig.maxRenderPixels)
    }

    @Test
    fun computeRenderSize_landscape_capsWidth() {
        val (w, h) = PdfDocumentSession.computeRenderSize(842, 595, 1200, defaultConfig)
        assertEquals(1200, w)
        assertEquals(848, h)
    }

    @Test
    fun computeRenderSize_giantBanner_clampsDimensionAndPixels() {
        val (w, h) = PdfDocumentSession.computeRenderSize(10_000, 10_000, 5000, defaultConfig)
        assertTrue(w <= defaultConfig.maxRenderDimensionPx)
        assertTrue(h <= defaultConfig.maxRenderDimensionPx)
        assertTrue(w.toLong() * h.toLong() <= defaultConfig.maxRenderPixels)

        val strictPixelConfig = defaultConfig.copy(
            maxRenderDimensionPx = 4000,
            maxRenderPixels = 4_000_000
        )
        val (pw, ph) = PdfDocumentSession.computeRenderSize(10_000, 10_000, 4000, strictPixelConfig)
        assertTrue(pw <= 2000 && ph <= 2000)
        assertTrue(pw.toLong() * ph.toLong() <= strictPixelConfig.maxRenderPixels)
    }

    @Test
    fun computeRenderSize_zeroOrNegativeSource_returnsSafePositiveSize() {
        val (w, h) = PdfDocumentSession.computeRenderSize(0, -10, 500, defaultConfig)
        assertTrue(w >= 1)
        assertTrue(h >= 1)
    }

    @Test
    fun computePrefetchIndices_handlesMiddleStartEndAndSinglePage() {
        assertEquals(listOf(6, 4, 7, 3), PdfDocumentSession.computePrefetchIndices(5, 2, 10))
        assertEquals(listOf(1, 2), PdfDocumentSession.computePrefetchIndices(0, 2, 10))
        assertEquals(listOf(8, 7), PdfDocumentSession.computePrefetchIndices(9, 2, 10))
        assertEquals(emptyList<Int>(), PdfDocumentSession.computePrefetchIndices(0, 2, 1))
        assertEquals(emptyList<Int>(), PdfDocumentSession.computePrefetchIndices(5, 0, 10))
    }

    @Test
    fun bucketWidth_roundsUpAndClamps() {
        assertEquals(128, PdfDocumentSession.bucketWidth(50, defaultConfig))
        assertEquals(1024, PdfDocumentSession.bucketWidth(1000, defaultConfig))
        assertEquals(1024, PdfDocumentSession.bucketWidth(1024, defaultConfig))
        assertEquals(2800, PdfDocumentSession.bucketWidth(5000, defaultConfig))
    }

    @Test
    fun pageDimension_aspectRatioFallback() {
        assertEquals(0.5f, PdfPageDimension(0, 500, 1000).aspectRatio, 0.001f)
        assertEquals(0.707f, PdfPageDimension(0, 500, 0).aspectRatio, 0.001f)
        assertEquals(0.707f, PdfPageDimension(0, -1, 100).aspectRatio, 0.001f)
    }

    @Test
    fun errorCodes_allHaveNonBlankVietnameseMessages() {
        for (code in PdfErrorCode.entries) {
            assertTrue(code.toVietnameseMessage().isNotBlank())
        }
    }
}
