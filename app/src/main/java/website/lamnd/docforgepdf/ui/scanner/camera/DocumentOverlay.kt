package website.lamnd.docforgepdf.ui.scanner.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import website.lamnd.docforgepdf.core.image.QuadPoints
import kotlin.math.max

@Composable
fun DocumentOverlay(
    quad: QuadPoints?,
    frameWidth: Int,
    frameHeight: Int,
    holdProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val currentQuad = quad ?: return@Canvas
        if (size.width <= 0f || size.height <= 0f) return@Canvas

        // Khớp tọa độ chuẩn hóa với PreviewView.ScaleType.FILL_CENTER
        val (drawnW, drawnH, offsetX, offsetY) = if (frameWidth > 0 && frameHeight > 0) {
            val scale = max(size.width / frameWidth.toFloat(), size.height / frameHeight.toFloat())
            val w = frameWidth * scale
            val h = frameHeight * scale
            floatArrayOf(w, h, (size.width - w) / 2f, (size.height - h) / 2f)
        } else {
            floatArrayOf(size.width, size.height, 0f, 0f)
        }

        val pts = listOf(
            currentQuad.topLeft,
            currentQuad.topRight,
            currentQuad.bottomRight,
            currentQuad.bottomLeft
        ).map { pt ->
            Offset(offsetX + pt.x * drawnW, offsetY + pt.y * drawnH)
        }

        val path = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            lineTo(pts[1].x, pts[1].y)
            lineTo(pts[2].x, pts[2].y)
            lineTo(pts[3].x, pts[3].y)
            close()
        }

        val strokeColor = lerp(Color(0xFF00E5FF), Color(0xFF00E676), holdProgress.coerceIn(0f, 1f))
        drawPath(path = path, color = strokeColor.copy(alpha = 0.22f))
        drawPath(path = path, color = strokeColor, style = Stroke(width = 6f))
        pts.forEach { pt ->
            drawCircle(color = Color.White, radius = 12f, center = pt)
            drawCircle(color = strokeColor, radius = 8f, center = pt)
        }
    }
}