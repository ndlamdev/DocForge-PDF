package website.lamnd.docforgepdf.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderViewportMathTest {

    @Test
    fun sanitizePinchZoom_rejectsNanInfiniteNonPositiveAndSmallSpread() {
        assertEquals(1f, ReaderViewportMath.sanitizePinchZoom(Float.NaN, 100f), 0.0001f)
        assertEquals(1f, ReaderViewportMath.sanitizePinchZoom(Float.POSITIVE_INFINITY, 100f), 0.0001f)
        assertEquals(1f, ReaderViewportMath.sanitizePinchZoom(0f, 100f), 0.0001f)
        assertEquals(1f, ReaderViewportMath.sanitizePinchZoom(-1.2f, 100f), 0.0001f)
        assertEquals(1f, ReaderViewportMath.sanitizePinchZoom(1.5f, 8f), 0.0001f)
        assertEquals(1f, ReaderViewportMath.sanitizePinchZoom(1.5f, Float.NaN), 0.0001f)
    }

    @Test
    fun sanitizePinchZoom_clampsFrameZoomSpike() {
        assertEquals(2.0f, ReaderViewportMath.sanitizePinchZoom(4.5f, 120f), 0.0001f)
        assertEquals(0.5f, ReaderViewportMath.sanitizePinchZoom(0.1f, 120f), 0.0001f)
        assertEquals(1.25f, ReaderViewportMath.sanitizePinchZoom(1.25f, 120f), 0.0001f)
    }

    @Test
    fun computeFittedPageRect_portraitPageOnPortraitScreen_fitPage() {
        val rect = ReaderViewportMath.computeFittedPageRect(
            viewportWidth = 1080f,
            viewportHeight = 2200f,
            effectiveAspectRatio = 0.707f,
            fitMode = ReaderFitMode.FIT_PAGE,
            horizontalPaddingPx = 24f,
            verticalPaddingPx = 24f
        )
        assertEquals(1032f, rect.width, 0.5f)
        assertEquals(1032f / 0.707f, rect.height, 1.0f)
        assertEquals(24f, rect.left, 0.5f)
        assertTrue(rect.top > 0f)
    }

    @Test
    fun computeFittedPageRect_landscapePageOnPortraitScreen_fitPageOmitsWhiteBars() {
        val rect = ReaderViewportMath.computeFittedPageRect(
            viewportWidth = 1080f,
            viewportHeight = 2200f,
            effectiveAspectRatio = 16f / 9f,
            fitMode = ReaderFitMode.FIT_PAGE,
            horizontalPaddingPx = 20f,
            verticalPaddingPx = 20f
        )
        assertEquals(1040f, rect.width, 0.5f)
        assertEquals(1040f / (16f / 9f), rect.height, 0.5f)
        assertEquals(20f, rect.left, 0.5f)
        assertEquals((2200f - rect.height) * 0.5f, rect.top, 0.5f)
    }

    @Test
    fun computeFittedPageRect_portraitPageOnLandscapeScreen_fitPageVsFitWidth() {
        val fitPage = ReaderViewportMath.computeFittedPageRect(
            viewportWidth = 2200f,
            viewportHeight = 1080f,
            effectiveAspectRatio = 0.707f,
            fitMode = ReaderFitMode.FIT_PAGE,
            horizontalPaddingPx = 20f,
            verticalPaddingPx = 20f
        )
        assertEquals(1040f, fitPage.height, 0.5f)
        assertEquals(1040f * 0.707f, fitPage.width, 0.5f)
        assertTrue(fitPage.left > 0f)

        val fitWidth = ReaderViewportMath.computeFittedPageRect(
            viewportWidth = 2200f,
            viewportHeight = 1080f,
            effectiveAspectRatio = 0.707f,
            fitMode = ReaderFitMode.FIT_WIDTH,
            horizontalPaddingPx = 20f,
            verticalPaddingPx = 20f
        )
        assertEquals(2160f, fitWidth.width, 0.5f)
        assertTrue(fitWidth.height > 1080f)
        assertTrue(fitWidth.top < 0f)
    }

    @Test
    fun computeFittedPageRect_zeroViewportReturnsEmpty() {
        val rect = ReaderViewportMath.computeFittedPageRect(0f, 1000f, 0.707f, ReaderFitMode.FIT_PAGE, 16f, 16f)
        assertEquals(0f, rect.width, 0.0001f)
        assertEquals(0f, rect.height, 0.0001f)
    }

    @Test
    fun computePanBounds_landscapePageAt2xOnPortraitScreen_hasZeroVerticalPanWhenShorter() {
        // 16:9 page fitted to 1080w -> ~607.5h; at 2x -> 1215h < 2200h viewport
        val pageW = 1080f
        val pageH = 1080f / (16f / 9f)
        val bounds = ReaderViewportMath.computePanBounds(
            viewportWidth = 1080f,
            viewportHeight = 2200f,
            contentWidth = pageW,
            contentHeight = pageH,
            scale = 2.0f
        )
        assertEquals(540f, bounds.maxPanX, 0.5f)
        assertEquals(0f, bounds.maxPanY, 0.0001f)
    }

    @Test
    fun computePanBounds_portraitPageAt3x_clampsBothAxes() {
        val bounds = ReaderViewportMath.computePanBounds(
            viewportWidth = 1000f,
            viewportHeight = 2000f,
            contentWidth = 1000f,
            contentHeight = 1400f,
            scale = 3.0f
        )
        assertEquals(1000f, bounds.maxPanX, 0.5f)
        assertEquals(1100f, bounds.maxPanY, 0.5f)

        val clamped = ReaderViewportMath.clampPan(1500f, -1500f, bounds)
        assertEquals(1000f, clamped.x, 0.0001f)
        assertEquals(-1100f, clamped.y, 0.0001f)
    }

    @Test
    fun computeAnchoredZoomPan_keepsFocalPointStationary() {
        val vpW = 1000f
        val vpH = 2000f
        val focalX = 800f
        val focalY = 600f
        val currentScale = 1.0f
        val targetScale = 2.5f
        val bounds = ReaderViewportMath.computePanBounds(vpW, vpH, vpW, vpH, targetScale)

        val newPan = ReaderViewportMath.computeAnchoredZoomPan(
            currentScale = currentScale,
            targetScale = targetScale,
            currentPanX = 0f,
            currentPanY = 0f,
            focalX = focalX,
            focalY = focalY,
            viewportWidth = vpW,
            viewportHeight = vpH,
            boundsAtTargetScale = bounds
        )

        // Check that unscaled point under focal stays at focal after transform
        val centerX = vpW * 0.5f
        val centerY = vpH * 0.5f
        val unscaledX = (focalX - centerX - 0f) / currentScale + centerX
        val unscaledY = (focalY - centerY - 0f) / currentScale + centerY
        val screenAfterX = (unscaledX - centerX) * targetScale + centerX + newPan.x
        val screenAfterY = (unscaledY - centerY) * targetScale + centerY + newPan.y

        assertEquals(focalX, screenAfterX, 0.01f)
        assertEquals(focalY, screenAfterY, 0.01f)
    }

    @Test
    fun computeVisibleNormalizedRegion_fullPageAt1x() {
        val rect = PageRect(left = 0f, top = 200f, width = 1000f, height = 1400f)
        val region = ReaderViewportMath.computeVisibleNormalizedRegion(
            viewportWidth = 1000f,
            viewportHeight = 2000f,
            pageRect = rect,
            scale = 1.0f,
            panX = 0f,
            panY = 0f
        )
        assertNotNull(region)
        assertEquals(0f, region!!.left, 0.001f)
        assertEquals(0f, region.top, 0.001f)
        assertEquals(1f, region.right, 0.001f)
        assertEquals(1f, region.bottom, 0.001f)
    }

    @Test
    fun computeVisibleNormalizedRegion_zoomedCenterCropsQuarter() {
        val rect = PageRect(left = 0f, top = 0f, width = 1000f, height = 2000f)
        val region = ReaderViewportMath.computeVisibleNormalizedRegion(
            viewportWidth = 1000f,
            viewportHeight = 2000f,
            pageRect = rect,
            scale = 2.0f,
            panX = 0f,
            panY = 0f
        )
        assertNotNull(region)
        assertEquals(0.25f, region!!.left, 0.001f)
        assertEquals(0.25f, region.top, 0.001f)
        assertEquals(0.75f, region.right, 0.001f)
        assertEquals(0.75f, region.bottom, 0.001f)
    }

    @Test
    fun computeVisibleNormalizedRegion_offscreenReturnsNull() {
        val rect = PageRect(left = 0f, top = 0f, width = 1000f, height = 1000f)
        val region = ReaderViewportMath.computeVisibleNormalizedRegion(
            viewportWidth = 1000f,
            viewportHeight = 1000f,
            pageRect = rect,
            scale = 2.0f,
            panX = 5000f,
            panY = 5000f
        )
        assertNull(region)
    }

    @Test
    fun computeVerticalScrollStep_preAbsorbsEdgeBeforeDispatching() {
        // At bottom edge (ty = -100), finger drags down (+160) -> absorb +100, dispatch remaining -60/2 = -30
        val bottomDragDown = ReaderViewportMath.computeVerticalScrollStep(
            currentTy = -100f,
            deltaY = 160f,
            scale = 2.0f
        )
        assertEquals(100f, bottomDragDown.preAbsorbTyDelta, 0.001f)
        assertEquals(-30f, bottomDragDown.listRawDeltaUnscaled, 0.001f)

        // At top edge (ty = +80), finger drags up (-200) -> absorb -80, dispatch remaining +120/2 = +60
        val topDragUp = ReaderViewportMath.computeVerticalScrollStep(
            currentTy = 80f,
            deltaY = -200f,
            scale = 2.0f
        )
        assertEquals(-80f, topDragUp.preAbsorbTyDelta, 0.001f)
        assertEquals(60f, topDragUp.listRawDeltaUnscaled, 0.001f)

        // In middle (ty = 0), finger drags up (-100) -> absorb 0, dispatch +50
        val midDrag = ReaderViewportMath.computeVerticalScrollStep(
            currentTy = 0f,
            deltaY = -100f,
            scale = 2.0f
        )
        assertEquals(0f, midDrag.preAbsorbTyDelta, 0.001f)
        assertEquals(50f, midDrag.listRawDeltaUnscaled, 0.001f)
    }

    @Test
    fun applyVerticalScrollRemainder_clampsToMaxTy() {
        assertEquals(120f, ReaderViewportMath.applyVerticalScrollRemainder(50f, 150f, 120f), 0.001f)
        assertEquals(-120f, ReaderViewportMath.applyVerticalScrollRemainder(-50f, -150f, 120f), 0.001f)
        assertEquals(70f, ReaderViewportMath.applyVerticalScrollRemainder(20f, 50f, 120f), 0.001f)
    }
}
