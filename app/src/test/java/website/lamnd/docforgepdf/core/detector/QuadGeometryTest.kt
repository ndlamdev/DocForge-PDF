package website.lamnd.docforgepdf.core.detector

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import website.lamnd.docforgepdf.core.image.QuadPoints

class QuadGeometryTest {

    @Test
    fun orderCornersHandlesRotatedRectangle() {
        val unordered = listOf(
            Offset(0.64f, 0.78f), // BR
            Offset(0.34f, 0.24f), // TL
            Offset(0.22f, 0.62f), // BL
            Offset(0.76f, 0.40f)  // TR
        )

        val ordered = QuadGeometry.orderCorners(unordered)

        assertEquals(0.34f, ordered.topLeft.x, 0.001f)
        assertEquals(0.76f, ordered.topRight.x, 0.001f)
        assertEquals(0.64f, ordered.bottomRight.x, 0.001f)
        assertEquals(0.22f, ordered.bottomLeft.x, 0.001f)
        assertTrue(QuadGeometry.isConvex(ordered))
        assertTrue(QuadGeometry.isValidQuad(ordered))
    }

    @Test
    fun rejectsConcaveAndSelfIntersectingQuads() {
        val concave = QuadPoints(
            topLeft = Offset(0.1f, 0.1f),
            topRight = Offset(0.9f, 0.1f),
            bottomRight = Offset(0.9f, 0.9f),
            bottomLeft = Offset(0.55f, 0.45f) // pushed inward across diagonal
        )
        assertFalse(QuadGeometry.isConvex(concave))
        assertFalse(QuadGeometry.isValidQuad(concave))

        val bowtie = QuadPoints(
            topLeft = Offset(0.1f, 0.1f),
            topRight = Offset(0.9f, 0.9f),
            bottomRight = Offset(0.9f, 0.1f),
            bottomLeft = Offset(0.1f, 0.9f)
        )
        assertFalse(QuadGeometry.isConvex(bowtie))
        assertFalse(QuadGeometry.isValidQuad(bowtie))
    }

    @Test
    fun rejectsSharpDiamondAndAcceptsPerspectiveTrapezoid() {
        val diamond = QuadGeometry.orderCorners(
            listOf(
                Offset(0.50f, 0.10f),
                Offset(0.90f, 0.50f),
                Offset(0.50f, 0.90f),
                Offset(0.42f, 0.50f)
            )
        )
        assertFalse(QuadGeometry.isValidQuad(diamond))

        val trapezoid = QuadPoints(
            topLeft = Offset(0.25f, 0.18f),
            topRight = Offset(0.75f, 0.18f),
            bottomRight = Offset(0.90f, 0.85f),
            bottomLeft = Offset(0.10f, 0.85f)
        )
        assertTrue(QuadGeometry.isValidQuad(trapezoid))
    }

    @Test
    fun rejectsTinyAndFullFrameQuads() {
        val tiny = QuadPoints(
            topLeft = Offset(0.45f, 0.45f),
            topRight = Offset(0.55f, 0.45f),
            bottomRight = Offset(0.55f, 0.55f),
            bottomLeft = Offset(0.45f, 0.55f)
        )
        assertFalse(QuadGeometry.isValidQuad(tiny))

        val fullFrame = QuadPoints(
            topLeft = Offset(0f, 0f),
            topRight = Offset(1f, 0f),
            bottomRight = Offset(1f, 1f),
            bottomLeft = Offset(0f, 1f)
        )
        assertFalse(QuadGeometry.isValidQuad(fullFrame))
    }

    @Test
    fun normalizeClampsAndOrdersPixelCoordinates() {
        val pixelPoints = listOf(
            Offset(1050f, 1020f), // clamped BR
            Offset(-20f, 100f),   // clamped TL
            Offset(900f, 120f),   // TR
            Offset(100f, 900f)    // BL
        )
        val quad = QuadGeometry.normalize(pixelPoints, width = 1000, height = 1000)

        assertEquals(0f, quad.topLeft.x, 0.001f)
        assertEquals(0.1f, quad.topLeft.y, 0.001f)
        assertEquals(0.9f, quad.topRight.x, 0.001f)
        assertEquals(1f, quad.bottomRight.x, 0.001f)
        assertEquals(1f, quad.bottomRight.y, 0.001f)
        assertEquals(0.1f, quad.bottomLeft.x, 0.001f)
    }
}
