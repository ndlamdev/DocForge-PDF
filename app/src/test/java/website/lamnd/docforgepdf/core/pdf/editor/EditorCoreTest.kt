package website.lamnd.docforgepdf.core.pdf.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class EditorCoreTest {

    private fun assertPairNear(expected: Pair<Float, Float>, actual: Pair<Float, Float>, eps: Float = 0.01f) {
        assertEquals("x mismatch: expected=${expected.first} actual=${actual.first}", expected.first, actual.first, eps)
        assertEquals("y mismatch: expected=${expected.second} actual=${actual.second}", expected.second, actual.second, eps)
    }

    @Test
    fun coordinateMapper_rotation0_withOffsetCropBox() {
        val cx = 36f; val cy = 72f; val cw = 595f; val ch = 842f
        val tr = PdfCoordinateMapper.computeVisualToPdfTransform(cx, cy, cw, ch, 0)
        assertEquals(cw, tr.visualWidth, 0.001f)
        assertEquals(ch, tr.visualHeight, 0.001f)

        val map = { nx: Float, ny: Float ->
            val [vx, vy] = PdfCoordinateMapper.normalizedToVisualPdf(NormalizedPoint(nx, ny), tr.visualWidth, tr.visualHeight)
            PdfCoordinateMapper.applyAffine(tr.matrixValues, vx, vy)
        }
        // Top-left visual (0,0) -> (cx, cy + ch)
        assertPairNear((cx) to (cy + ch), map(0f, 0f))
        // Top-right visual (1,0) -> (cx + cw, cy + ch)
        assertPairNear((cx + cw) to (cy + ch), map(1f, 0f))
        // Bottom-left visual (0,1) -> (cx, cy)
        assertPairNear(cx to cy, map(0f, 1f))
        // Bottom-right visual (1,1) -> (cx + cw, cy)
        assertPairNear((cx + cw) to cy, map(1f, 1f))
        // Center
        assertPairNear((cx + cw / 2f) to (cy + ch / 2f), map(0.5f, 0.5f))
    }

    @Test
    fun coordinateMapper_rotation90_180_270_mapsAllCorners() {
        val cx = 20f; val cy = 40f; val cw = 600f; val ch = 800f

        // 90° CW: visual width=ch, height=cw
        val t90 = PdfCoordinateMapper.computeVisualToPdfTransform(cx, cy, cw, ch, 90)
        assertEquals(ch, t90.visualWidth, 0.001f)
        assertEquals(cw, t90.visualHeight, 0.001f)
        val m90 = { nx: Float, ny: Float ->
            val [vx, vy] = PdfCoordinateMapper.normalizedToVisualPdf(NormalizedPoint(nx, ny), t90.visualWidth, t90.visualHeight)
            PdfCoordinateMapper.applyAffine(t90.matrixValues, vx, vy)
        }
        // Visual top-left (0,0) is PDF bottom-left rotated CW -> (cx, cy)
        assertPairNear(cx to cy, m90(0f, 0f))
        // Visual top-right (1,0) -> (cx, cy + ch)
        assertPairNear(cx to (cy + ch), m90(1f, 0f))
        // Visual bottom-left (0,1) -> (cx + cw, cy)
        assertPairNear((cx + cw) to cy, m90(0f, 1f))
        // Visual bottom-right (1,1) -> (cx + cw, cy + ch)
        assertPairNear((cx + cw) to (cy + ch), m90(1f, 1f))
        assertPairNear((cx + cw / 2f) to (cy + ch / 2f), m90(0.5f, 0.5f))

        // 180°
        val t180 = PdfCoordinateMapper.computeVisualToPdfTransform(cx, cy, cw, ch, 180)
        val m180 = { nx: Float, ny: Float ->
            val [vx, vy] = PdfCoordinateMapper.normalizedToVisualPdf(NormalizedPoint(nx, ny), t180.visualWidth, t180.visualHeight)
            PdfCoordinateMapper.applyAffine(t180.matrixValues, vx, vy)
        }
        assertPairNear((cx + cw) to cy, m180(0f, 0f))
        assertPairNear(cx to (cy + ch), m180(1f, 1f))
        assertPairNear((cx + cw / 2f) to (cy + ch / 2f), m180(0.5f, 0.5f))

        // 270° (and negative -90 normalization)
        val t270 = PdfCoordinateMapper.computeVisualToPdfTransform(cx, cy, cw, ch, -90)
        assertEquals(ch, t270.visualWidth, 0.001f)
        assertEquals(cw, t270.visualHeight, 0.001f)
        val m270 = { nx: Float, ny: Float ->
            val [vx, vy] = PdfCoordinateMapper.normalizedToVisualPdf(NormalizedPoint(nx, ny), t270.visualWidth, t270.visualHeight)
            PdfCoordinateMapper.applyAffine(t270.matrixValues, vx, vy)
        }
        assertPairNear((cx + cw) to (cy + ch), m270(0f, 0f))
        assertPairNear(cx to cy, m270(1f, 1f))
        assertPairNear((cx + cw / 2f) to (cy + ch / 2f), m270(0.5f, 0.5f))
    }

    @Test
    fun simplifyRdp_reducesCollinearPointsAndKeepsCorner() {
        val collinear = (0..10).map { i -> NormalizedPoint(i * 0.05f, 0.2f) }
        val reduced = AnnotationGeometry.simplifyRdp(collinear, epsilon = 0.001f)
        assertEquals(2, reduced.size)
        assertEquals(collinear.first(), reduced.first())
        assertEquals(collinear.last(), reduced.last())

        val lShape = listOf(
            NormalizedPoint(0.1f, 0.1f),
            NormalizedPoint(0.3f, 0.1f),
            NormalizedPoint(0.5f, 0.1f),
            NormalizedPoint(0.5f, 0.3f),
            NormalizedPoint(0.5f, 0.5f)
        )
        val kept = AnnotationGeometry.simplifyRdp(lShape, epsilon = 0.001f)
        assertEquals(3, kept.size)
        assertEquals(NormalizedPoint(0.5f, 0.1f), kept[1])
    }

    @Test
    fun computeArrowWings_symmetricLengthAndAngle() {
        val [l, r] = AnnotationGeometry.computeArrowWings(0f, 0f, 100f, 0f, headLength = 20f)
        assertEquals(20f, hypot(l.first - 100f, l.second), 0.01f)
        assertEquals(20f, hypot(r.first - 100f, r.second), 0.01f)
        assertEquals(l.first, r.first, 0.01f)
        assertEquals(abs(l.second), abs(r.second), 0.01f)
        assertTrue(l.first < 100f)
    }

    @Test
    fun hitTest_strokeArrowAndRotatedRect() {
        val arrow = PdfAnnotation.Shape(
            shapeType = ShapeType.ARROW,
            start = NormalizedPoint(0.2f, 0.2f),
            end = NormalizedPoint(0.8f, 0.2f),
            strokeColorArgb = 0xFF000000.toInt(),
            strokeWidthRatio = 0.006f
        )
        assertTrue(AnnotationGeometry.hitTest(arrow, NormalizedPoint(0.5f, 0.21f), 0.707f))
        assertFalse(AnnotationGeometry.hitTest(arrow, NormalizedPoint(0.5f, 0.5f), 0.707f))

        val rotatedText = PdfAnnotation.Text(
            text = "Test",
            bounds = NormalizedRect(0.3f, 0.4f, 0.7f, 0.5f),
            fontSizeRatio = 0.03f,
            colorArgb = 0xFF000000.toInt(),
            rotationDegrees = 45f
        )
        assertTrue(AnnotationGeometry.hitTest(rotatedText, NormalizedPoint(0.5f, 0.45f), 1.0f))
        assertFalse(AnnotationGeometry.hitTest(rotatedText, NormalizedPoint(0.1f, 0.1f), 1.0f))
    }

    @Test
    fun erasePartialFreehand_splitsMiddleAndRemovesShort() {
        val longStroke = PdfAnnotation.Freehand(
            points = (0..20).map { i -> NormalizedPoint(0.1f + i * 0.04f, 0.5f) },
            colorArgb = 0xFFE11D48.toInt(),
            strokeWidthRatio = 0.006f
        )
        val split = AnnotationGeometry.erasePartialFreehand(
            freehand = longStroke,
            eraserCenter = NormalizedPoint(0.5f, 0.5f),
            eraserRadiusRatio = 0.06f,
            pageAspectRatio = 1.0f
        )
        assertEquals(2, split.size)
        assertTrue(split[0].points.last().x < 0.45f)
        assertTrue(split[1].points.first().x > 0.55f)

        val untouched = AnnotationGeometry.erasePartialFreehand(
            freehand = longStroke,
            eraserCenter = NormalizedPoint(0.5f, 0.1f),
            eraserRadiusRatio = 0.04f,
            pageAspectRatio = 1.0f
        )
        assertEquals(1, untouched.size)
        assertEquals(longStroke.id, untouched[0].id)

        val shortStroke = PdfAnnotation.Freehand(
            points = listOf(NormalizedPoint(0.5f, 0.5f), NormalizedPoint(0.52f, 0.5f)),
            colorArgb = 0xFFE11D48.toInt(),
            strokeWidthRatio = 0.006f
        )
        val erased = AnnotationGeometry.erasePartialFreehand(
            freehand = shortStroke,
            eraserCenter = NormalizedPoint(0.51f, 0.5f),
            eraserRadiusRatio = 0.05f,
            pageAspectRatio = 1.0f
        )
        assertTrue(erased.isEmpty())
    }

    @Test
    fun transformAndDuplicate_preserveInvariants() {
        val rect = PdfAnnotation.Shape(
            shapeType = ShapeType.RECTANGLE,
            start = NormalizedPoint(0.2f, 0.2f),
            end = NormalizedPoint(0.4f, 0.4f),
            strokeColorArgb = 0xFF2563EB.toInt(),
            strokeWidthRatio = 0.006f
        )
        val moved = AnnotationGeometry.translateAnnotation(rect, 0.1f, 0.05f) as PdfAnnotation.Shape
        assertEquals(0.3f, moved.start.x, 0.001f)
        assertEquals(0.25f, moved.start.y, 0.001f)

        val resized = AnnotationGeometry.resizeAnnotation(rect, NormalizedRect(0.2f, 0.2f, 0.6f, 0.6f)) as PdfAnnotation.Shape
        assertEquals(0.6f, resized.end.x, 0.001f)
        assertEquals(0.6f, resized.end.y, 0.001f)

        val dup = AnnotationGeometry.duplicateAnnotation(rect) as PdfAnnotation.Shape
        assertNotEquals(rect.id, dup.id)
        assertEquals(0.23f, dup.start.x, 0.001f)
    }

    @Test
    fun historyManager_multiStepUndoRedo_pageIsolationAndCap() {
        val mgr = EditorHistoryManager(maxHistoryPerPage = 60)
        val a1 = PdfAnnotation.Redaction(rect = NormalizedRect(0.1f, 0.1f, 0.2f, 0.2f))
        val a2 = PdfAnnotation.Redaction(rect = NormalizedRect(0.3f, 0.3f, 0.4f, 0.4f))

        // Page 0 operations
        mgr.pushSnapshot(0, emptyList())
        mgr.pushSnapshot(0, listOf(a1))
        assertTrue(mgr.canUndo(0))
        assertFalse(mgr.canUndo(1))

        val undo1 = mgr.undo(0, listOf(a1, a2))
        assertNotNull(undo1)
        assertEquals(1, undo1!!.size)
        assertTrue(mgr.canRedo(0))

        val redo1 = mgr.redo(0, undo1)
        assertEquals(2, redo1!!.size)

        // New edit clears redo stack
        mgr.undo(0, redo1)
        mgr.pushSnapshot(0, listOf(a1))
        assertFalse(mgr.canRedo(0))

        // Cap enforcement at 60 snapshots
        val capped = EditorHistoryManager(maxHistoryPerPage = 60)
        repeat(75) { i ->
            capped.pushSnapshot(2, listOf(a1.copy(id = "s$i")))
        }
        var undoCount = 0
        var cur: List<PdfAnnotation> = listOf(a2)
        while (true) {
            val prev = capped.undo(2, cur) ?: break
            cur = prev
            undoCount++
        }
        assertEquals(60, undoCount)
        assertNull(capped.undo(2, cur))
    }
}
