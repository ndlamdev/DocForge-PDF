package website.lamnd.docforgepdf.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

class PdfDocumentSessionTest {

    private val defaultConfig = PdfSessionConfig(
        maxCacheBytes = 16L * 1024 * 1024,
        maxRenderDimensionPx = 2800,
        maxRenderPixels = 10_000_000,
        widthBucketStepPx = 128
    )

    @Test
    fun computeRenderSize_standardA4_preservesAspectRatio() {
        val [w, h] = PdfDocumentSession.computeRenderSize(595, 842, 1200, defaultConfig)
        assertEquals(1200, w)
        assertEquals(1698, h)
        assertTrue(w.toLong() * h.toLong() <= defaultConfig.maxRenderPixels)
    }

    @Test
    fun computeRenderSize_landscape_capsWidth() {
        val [w, h] = PdfDocumentSession.computeRenderSize(842, 595, 1200, defaultConfig)
        assertEquals(1200, w)
        assertEquals(848, h)
    }

    @Test
    fun computeRenderSize_giantBanner_clampsDimensionAndPixels() {
        val [w, h] = PdfDocumentSession.computeRenderSize(10_000, 10_000, 5000, defaultConfig)
        assertTrue(w <= defaultConfig.maxRenderDimensionPx)
        assertTrue(h <= defaultConfig.maxRenderDimensionPx)
        assertTrue(w.toLong() * h.toLong() <= defaultConfig.maxRenderPixels)

        val strictPixelConfig = defaultConfig.copy(
            maxRenderDimensionPx = 4000,
            maxRenderPixels = 4_000_000
        )
        val [pw, ph] = PdfDocumentSession.computeRenderSize(10_000, 10_000, 4000, strictPixelConfig)
        assertTrue(pw <= 2000 && ph <= 2000)
        assertTrue(pw.toLong() * ph.toLong() <= strictPixelConfig.maxRenderPixels)
    }

    @Test
    fun computeRenderSize_zeroOrNegativeSource_returnsSafePositiveSize() {
        val [w, h] = PdfDocumentSession.computeRenderSize(0, -10, 500, defaultConfig)
        assertTrue(w >= 1)
        assertTrue(h >= 1)
    }

    @Test
    fun computePrefetchIndices_handlesMiddleStartEndAndSinglePage() {
        assertEquals(listOf(6, 4, 7, 3), PdfDocumentSession.computePrefetchIndices(5, 2, 10))
        assertEquals(listOf(1, 2), PdfDocumentSession.computePrefetchIndices(0, 2, 10))
        assertEquals(listOf(8, 7), PdfDocumentSession.computePrefetchIndices(9, 2, 10))
        assertEquals(PdfDocumentSession.computePrefetchIndices(0, 2, 1), emptyList<Int>())
        assertEquals(PdfDocumentSession.computePrefetchIndices(5, 0, 10), emptyList<Int>())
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

    @Test
    fun normalizeRotation_handlesPositiveNegativeAndUnalignedAngles() {
        assertEquals(0, PdfDocumentSession.normalizeRotation(0))
        assertEquals(90, PdfDocumentSession.normalizeRotation(90))
        assertEquals(180, PdfDocumentSession.normalizeRotation(180))
        assertEquals(270, PdfDocumentSession.normalizeRotation(270))
        assertEquals(0, PdfDocumentSession.normalizeRotation(360))
        assertEquals(270, PdfDocumentSession.normalizeRotation(-90))
        assertEquals(90, PdfDocumentSession.normalizeRotation(450))
        assertEquals(180, PdfDocumentSession.normalizeRotation(170))
    }

    @Test
    fun effectiveAspectRatio_swapsOnQuarterTurnsAndGuardsInvalid() {
        val a4Portrait = 0.707f
        assertEquals(a4Portrait, PdfDocumentSession.effectiveAspectRatio(a4Portrait, 0), 0.001f)
        assertEquals(a4Portrait, PdfDocumentSession.effectiveAspectRatio(a4Portrait, 180), 0.001f)
        assertEquals(
            PdfDocumentSession.effectiveAspectRatio(a4Portrait, 90),
            1f / a4Portrait, 0.001f)
        assertEquals(
            PdfDocumentSession.effectiveAspectRatio(a4Portrait, 270),
            1f / a4Portrait, 0.001f)
        assertEquals(0.707f, PdfDocumentSession.effectiveAspectRatio(0f, 0), 0.001f)
        assertEquals(0.707f, PdfDocumentSession.effectiveAspectRatio(-1.5f, 0), 0.001f)
        assertEquals(0.707f, PdfDocumentSession.effectiveAspectRatio(Float.NaN, 0), 0.001f)
    }

    @Test
    fun computeRegionRenderSize_respectsAspectAndClampsLimits() {
        // Square 0.5x0.5 region on a square page requested at 1080x1080
        val [sw, sh] = PdfDocumentSession.computeRegionRenderSize(
            regionWidthRatio = 0.5f,
            regionHeightRatio = 0.5f,
            effectivePageAspectRatio = 1.0f,
            requestedMaxWidthPx = 1080,
            requestedMaxHeightPx = 1080
        )
        assertEquals(1080, sw)
        assertEquals(1080, sh)

        // Clamp maxDimensionPx & maxPixels on huge request
        val [cw, ch] = PdfDocumentSession.computeRegionRenderSize(
            regionWidthRatio = 1.0f,
            regionHeightRatio = 1.0f,
            effectivePageAspectRatio = 1.0f,
            requestedMaxWidthPx = 4000,
            requestedMaxHeightPx = 4000,
            maxDimensionPx = 2048,
            maxPixels = 4_000_000
        )
        assertTrue(cw <= 2048 && ch <= 2048)
        assertTrue(cw.toLong() * ch.toLong() <= 4_000_000L)

        // Landscape region fits width cleanly
        val [lw, lh] = PdfDocumentSession.computeRegionRenderSize(
            regionWidthRatio = 0.5f,
            regionHeightRatio = 0.5f,
            effectivePageAspectRatio = 2.0f,
            requestedMaxWidthPx = 1000,
            requestedMaxHeightPx = 1000
        )
        assertEquals(1000, lw)
        assertEquals(500, lh)
    }

    @Test
    fun normalizedRect_validatesDimensions() {
        assertTrue(PdfNormalizedRect(0.1f, 0.2f, 0.5f, 0.8f).isValid)
        assertFalse(PdfNormalizedRect(0.5f, 0.2f, 0.5f, 0.8f).isValid)
        assertFalse(PdfNormalizedRect(0.1f, 0.5f, 0.5f, 0.5005f).isValid)
        assertEquals(0f, PdfNormalizedRect(0.8f, 0.2f, 0.2f, 0.8f).width, 0.0001f)
    }

    @Test
    fun mapLoadError_distinguishesRendererVsStreamErrors() {
        assertEquals(
            PdfErrorCode.PASSWORD_PROTECTED,
            PdfDocumentSession.mapLoadError(SecurityException("pw"), fromRenderer = true).code
        )
        assertEquals(
            PdfErrorCode.PERMISSION_DENIED,
            PdfDocumentSession.mapLoadError(SecurityException("no perm"), fromRenderer = false).code
        )
        assertEquals(
            PdfErrorCode.CORRUPTED_OR_INVALID_PDF,
            PdfDocumentSession.mapLoadError(IOException("bad"), fromRenderer = true).code
        )
        assertEquals(
            PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE,
            PdfDocumentSession.mapLoadError(IOException("stream"), fromRenderer = false).code
        )
        assertEquals(
            PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE,
            PdfDocumentSession.mapLoadError(FileNotFoundException("missing"), fromRenderer = true).code
        )
        assertEquals(
            PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE,
            PdfDocumentSession.mapLoadError(FileNotFoundException("missing"), fromRenderer = false).code
        )
    }
}
