package website.lamnd.docforgepdf.core.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import kotlin.math.hypot
import kotlin.math.max
import androidx.core.graphics.createBitmap

data class QuadPoints(
    val topLeft: Offset = Offset(0.11f, 0.05f),
    val topRight: Offset = Offset(0.89f, 0.05f),
    val bottomRight: Offset = Offset(0.89f, 0.95f),
    val bottomLeft: Offset = Offset(0.11f, 0.95f)
) {
    fun getPoint(index: Int): Offset = when (index) {
        0 -> topLeft
        1 -> topRight
        2 -> bottomRight
        3 -> bottomLeft
        else -> topLeft
    }

    fun updatePoint(index: Int, point: Offset): QuadPoints = when (index) {
        0 -> copy(topLeft = point)
        1 -> copy(topRight = point)
        2 -> copy(bottomRight = point)
        3 -> copy(bottomLeft = point)
        else -> this
    }

    companion object {
        fun default(): QuadPoints = QuadPoints()
    }
}

object PerspectiveTransformHelper {

    fun cropPerspective(source: Bitmap, quad: QuadPoints): Bitmap {
        val width = source.width.toFloat()
        val height = source.height.toFloat()

        val tl = Offset(quad.topLeft.x * width, quad.topLeft.y * height)
        val tr = Offset(quad.topRight.x * width, quad.topRight.y * height)
        val br = Offset(quad.bottomRight.x * width, quad.bottomRight.y * height)
        val bl = Offset(quad.bottomLeft.x * width, quad.bottomLeft.y * height)

        val topWidth = hypot(tr.x - tl.x, tr.y - tl.y)
        val bottomWidth = hypot(br.x - bl.x, br.y - bl.y)
        val targetWidth = max(topWidth, bottomWidth).coerceAtLeast(100f)

        val leftHeight = hypot(bl.x - tl.x, bl.y - tl.y)
        val rightHeight = hypot(br.x - tr.x, br.y - tr.y)
        val targetHeight = max(leftHeight, rightHeight).coerceAtLeast(100f)

        val srcPoints = floatArrayOf(
            tl.x, tl.y,
            tr.x, tr.y,
            br.x, br.y,
            bl.x, bl.y
        )

        val dstPoints = floatArrayOf(
            0f, 0f,
            targetWidth, 0f,
            targetWidth, targetHeight,
            0f, targetHeight
        )

        val matrix = Matrix()
        val success = matrix.setPolyToPoly(srcPoints, 0, dstPoints, 0, 4)
        if (!success) return source

        val resultBitmap = createBitmap(targetWidth.toInt(), targetHeight.toInt())

        val canvas = Canvas(resultBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)

        return resultBitmap
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        if (degrees % 360f == 0f) return source
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}
