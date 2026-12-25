package website.lamnd.docforgepdf.core.pdf.editor

import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/** Normalized point in visual top-left origin page space: x, y in [0f..1f]. */
data class NormalizedPoint(val x: Float, val y: Float) {
    fun coerceInPage(): NormalizedPoint = NormalizedPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

/** Normalized rectangle in visual top-left origin page space. */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val center: NormalizedPoint get() = NormalizedPoint((left + right) * 0.5f, (top + bottom) * 0.5f)

    fun normalized(): NormalizedRect = NormalizedRect(
        left = min(left, right),
        top = min(top, bottom),
        right = max(left, right),
        bottom = max(top, bottom)
    )

    fun contains(p: NormalizedPoint, margin: Float = 0f): Boolean =
        p.x >= left - margin && p.x <= right + margin && p.y >= top - margin && p.y <= bottom + margin

    fun translated(dx: Float, dy: Float): NormalizedRect {
        val w = width
        val h = height
        val clampedLeft = (left + dx).coerceIn(-0.02f, max(-0.02f, 1.02f - w))
        val clampedTop = (top + dy).coerceIn(-0.02f, max(-0.02f, 1.02f - h))
        return NormalizedRect(clampedLeft, clampedTop, clampedLeft + w, clampedTop + h)
    }

    fun expanded(padX: Float, padY: Float = padX): NormalizedRect =
        NormalizedRect(left - padX, top - padY, right + padX, bottom + padY)
}

enum class EditorTool {
    SELECT,
    PEN,
    HIGHLIGHTER,
    SHAPE,
    TEXT,
    ERASER,
    REDACTION,
    SIGNATURE,
    STAMP,
    IMAGE
}

enum class ShapeType {
    LINE,
    ARROW,
    DOUBLE_ARROW,
    RECTANGLE,
    ROUNDED_RECT,
    OVAL,
    TRIANGLE,
    CHECK,
    CROSS
}

enum class StrokeStyle {
    SOLID,
    DASHED,
    DOTTED
}

enum class EraserMode {
    PARTIAL,
    OBJECT
}

enum class TextAlignMode {
    LEFT,
    CENTER,
    RIGHT
}

enum class StampPreset(val defaultLabel: String, val defaultColorArgb: Int) {
    APPROVED("ĐÃ DUYỆT", 0xFF16A34A.toInt()),
    CONFIDENTIAL("BẢO MẬT", 0xFFDC2626.toInt()),
    DRAFT("BẢN NHÁP", 0xFF64748B.toInt()),
    URGENT("KHẨN CẤP", 0xFFEA580C.toInt()),
    SIGNED("ĐÃ KÝ", 0xFF2563EB.toInt()),
    CUSTOM("TÙY CHỈNH", 0xFF7C3AED.toInt())
}

enum class ExportMode {
    VECTOR_OVERLAY,
    FLATTENED_SECURE
}

sealed interface PdfAnnotation {
    val id: String
    val opacity: Float
    val rotationDegrees: Float

    data class Freehand(
        override val id: String = UUID.randomUUID().toString(),
        val points: List<NormalizedPoint>,
        val colorArgb: Int,
        val strokeWidthRatio: Float,
        val strokeStyle: StrokeStyle = StrokeStyle.SOLID,
        val isHighlighter: Boolean = false,
        val straightLine: Boolean = false,
        override val opacity: Float = 1f,
        override val rotationDegrees: Float = 0f
    ) : PdfAnnotation

    data class Shape(
        override val id: String = UUID.randomUUID().toString(),
        val shapeType: ShapeType,
        val start: NormalizedPoint,
        val end: NormalizedPoint,
        val strokeColorArgb: Int,
        val fillColorArgb: Int? = null,
        val strokeWidthRatio: Float,
        val strokeStyle: StrokeStyle = StrokeStyle.SOLID,
        override val opacity: Float = 1f,
        override val rotationDegrees: Float = 0f
    ) : PdfAnnotation

    data class Text(
        override val id: String = UUID.randomUUID().toString(),
        val text: String,
        val bounds: NormalizedRect,
        val fontSizeRatio: Float,
        val colorArgb: Int,
        val backgroundColorArgb: Int? = null,
        val isBold: Boolean = false,
        val isItalic: Boolean = false,
        val align: TextAlignMode = TextAlignMode.LEFT,
        override val opacity: Float = 1f,
        override val rotationDegrees: Float = 0f
    ) : PdfAnnotation

    data class Redaction(
        override val id: String = UUID.randomUUID().toString(),
        val rect: NormalizedRect,
        val colorArgb: Int = 0xFF000000.toInt(),
        override val opacity: Float = 1f,
        override val rotationDegrees: Float = 0f
    ) : PdfAnnotation

    /** Each stroke point is normalized [0..1] relative to [bounds]. */
    data class Signature(
        override val id: String = UUID.randomUUID().toString(),
        val strokes: List<List<NormalizedPoint>>,
        val bounds: NormalizedRect,
        val colorArgb: Int,
        val strokeWidthRatio: Float,
        override val opacity: Float = 1f,
        override val rotationDegrees: Float = 0f
    ) : PdfAnnotation

    data class Stamp(
        override val id: String = UUID.randomUUID().toString(),
        val label: String,
        val subLabel: String? = null,
        val bounds: NormalizedRect,
        val colorArgb: Int,
        override val opacity: Float = 0.92f,
        override val rotationDegrees: Float = -12f
    ) : PdfAnnotation

    data class ImageOverlay(
        override val id: String = UUID.randomUUID().toString(),
        val imagePath: String,
        val bounds: NormalizedRect,
        val aspectRatio: Float,
        override val opacity: Float = 1f,
        override val rotationDegrees: Float = 0f
    ) : PdfAnnotation
}

data class SavedSignature(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val strokes: List<List<NormalizedPoint>>,
    val aspectRatio: Float,
    val defaultColorArgb: Int,
    val createdAt: Long = System.currentTimeMillis()
)

data class PageMetadata(
    val pageIndex: Int,
    val visualWidthPt: Float,
    val visualHeightPt: Float,
    val rotation: Int
) {
    val aspectRatio: Float
        get() = if (visualHeightPt > 0f) visualWidthPt / visualHeightPt else 0.707f
}

data class ExportConfig(
    val outputFileName: String,
    val mode: ExportMode = ExportMode.VECTOR_OVERLAY,
    val flattenDpi: Int = 200
)

/** Maps normalized visual top-left coords to PDF user-space accounting for CropBox & /Rotate. */
object PdfCoordinateMapper {

    /** [matrixValues] = [a, b, c, d, e, f] matching PDFBox Matrix(a, b, c, d, e, f). */
    data class VisualPageTransform(
        val visualWidth: Float,
        val visualHeight: Float,
        val matrixValues: FloatArray
    ) {
        override fun equals(other: Any?): Boolean =
            other is VisualPageTransform &&
                visualWidth == other.visualWidth &&
                visualHeight == other.visualHeight &&
                matrixValues.contentEquals(other.matrixValues)

        override fun hashCode(): Int {
            var result = visualWidth.hashCode()
            result = 31 * result + visualHeight.hashCode()
            result = 31 * result + matrixValues.contentHashCode()
            return result
        }
    }

    fun computeVisualToPdfTransform(
        cropX: Float,
        cropY: Float,
        cropW: Float,
        cropH: Float,
        rotationDegrees: Int
    ): VisualPageTransform {
        val rot = ((rotationDegrees % 360) + 360) % 360
        return when (rot) {
            90 -> VisualPageTransform(
                visualWidth = cropH,
                visualHeight = cropW,
                matrixValues = floatArrayOf(0f, 1f, -1f, 0f, cropX + cropW, cropY)
            )

            180 -> VisualPageTransform(
                visualWidth = cropW,
                visualHeight = cropH,
                matrixValues = floatArrayOf(-1f, 0f, 0f, -1f, cropX + cropW, cropY + cropH)
            )

            270 -> VisualPageTransform(
                visualWidth = cropH,
                visualHeight = cropW,
                matrixValues = floatArrayOf(0f, -1f, 1f, 0f, cropX, cropY + cropH)
            )

            else -> VisualPageTransform(
                visualWidth = cropW,
                visualHeight = cropH,
                matrixValues = floatArrayOf(1f, 0f, 0f, 1f, cropX, cropY)
            )
        }
    }

    fun normalizedToVisualPdf(
        point: NormalizedPoint,
        visualWidth: Float,
        visualHeight: Float
    ): Pair<Float, Float> = (point.x * visualWidth) to ((1f - point.y) * visualHeight)

    fun applyAffine(matrixValues: FloatArray, vx: Float, vy: Float): Pair<Float, Float> {
        val a = matrixValues[0]
        val b = matrixValues[1]
        val c = matrixValues[2]
        val d = matrixValues[3]
        val e = matrixValues[4]
        val f = matrixValues[5]
        return (a * vx + c * vy + e) to (b * vx + d * vy + f)
    }

    fun screenToNormalized(
        screenX: Float,
        screenY: Float,
        pageLeft: Float,
        pageTop: Float,
        pageWidth: Float,
        pageHeight: Float
    ): NormalizedPoint {
        if (pageWidth <= 0f || pageHeight <= 0f) return NormalizedPoint(0f, 0f)
        return NormalizedPoint(
            x = (screenX - pageLeft) / pageWidth,
            y = (screenY - pageTop) / pageHeight
        )
    }
}

/** Per-page undo/redo snapshot manager capped at [maxHistoryPerPage]. */
class EditorHistoryManager(private val maxHistoryPerPage: Int = 60) {
    private class PageHistory {
        val undoStack = ArrayDeque<List<PdfAnnotation>>()
        val redoStack = ArrayDeque<List<PdfAnnotation>>()
    }

    private val histories = mutableMapOf<Int, PageHistory>()

    private fun getOrCreate(pageIndex: Int): PageHistory =
        histories.getOrPut(pageIndex) { PageHistory() }

    fun pushSnapshot(pageIndex: Int, beforeList: List<PdfAnnotation>) {
        val h = getOrCreate(pageIndex)
        h.undoStack.addLast(beforeList.toList())
        while (h.undoStack.size > maxHistoryPerPage) {
            h.undoStack.removeFirst()
        }
        h.redoStack.clear()
    }

    fun undo(pageIndex: Int, currentList: List<PdfAnnotation>): List<PdfAnnotation>? {
        val h = histories[pageIndex] ?: return null
        if (h.undoStack.isEmpty()) return null
        val previous = h.undoStack.removeLast()
        h.redoStack.addLast(currentList.toList())
        return previous
    }

    fun redo(pageIndex: Int, currentList: List<PdfAnnotation>): List<PdfAnnotation>? {
        val h = histories[pageIndex] ?: return null
        if (h.redoStack.isEmpty()) return null
        val next = h.redoStack.removeLast()
        h.undoStack.addLast(currentList.toList())
        return next
    }

    fun canUndo(pageIndex: Int): Boolean = histories[pageIndex]?.undoStack?.isNotEmpty() == true

    fun canRedo(pageIndex: Int): Boolean = histories[pageIndex]?.redoStack?.isNotEmpty() == true

    fun clearPage(pageIndex: Int) {
        histories.remove(pageIndex)
    }

    fun clearAll() {
        histories.clear()
    }
}
