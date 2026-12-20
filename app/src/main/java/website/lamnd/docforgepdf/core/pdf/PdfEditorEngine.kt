package website.lamnd.docforgepdf.core.pdf

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color

enum class EditorTool {
    PEN, HIGHLIGHTER, ERASER, TEXT, RECTANGLE, CIRCLE, REDACTION
}

sealed class AnnotationPath(
    val tool: EditorTool,
    val color: Color,
    val strokeWidth: Float
) {
    class Freehand(
        val points: List<Offset>,
        tool: EditorTool,
        color: Color,
        strokeWidth: Float
    ) : AnnotationPath(tool, color, strokeWidth)

    class TextAnnotation(
        val text: String,
        val position: Offset,
        val fontSize: Float,
        color: Color
    ) : AnnotationPath(EditorTool.TEXT, color, 0f)

    class ShapeAnnotation(
        val start: Offset,
        val end: Offset,
        tool: EditorTool,
        color: Color,
        strokeWidth: Float
    ) : AnnotationPath(tool, color, strokeWidth)
}
