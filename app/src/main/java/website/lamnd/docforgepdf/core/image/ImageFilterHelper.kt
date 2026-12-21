package website.lamnd.docforgepdf.core.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.core.graphics.createBitmap

enum class ImageFilterType(val displayName: String) {
    ORIGINAL("Original"),
    GRAYSCALE("Grayscale"),
    BW_HIGH_CONTRAST("B&W Document"),
    MAGIC_COLOR("Magic Color"),
    BRIGHTNESS_BOOST("Brighten")
}

object ImageFilterHelper {

    fun applyFilter(source: Bitmap, filterType: ImageFilterType): Bitmap {
        if (filterType == ImageFilterType.ORIGINAL) return source

        val result = createBitmap(source.width, source.height)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val colorMatrix = ColorMatrix()

        when (filterType) {
            ImageFilterType.ORIGINAL -> return source

            ImageFilterType.GRAYSCALE -> {
                colorMatrix.setSaturation(0f)
            }

            ImageFilterType.BW_HIGH_CONTRAST -> {
                val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
                val contrast = 2.5f
                val translate = -128f * contrast + 128f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                grayMatrix.postConcat(contrastMatrix)
                colorMatrix.set(grayMatrix)
            }

            ImageFilterType.MAGIC_COLOR -> {
                val satMatrix = ColorMatrix().apply { setSaturation(1.3f) }
                val contrast = 1.15f
                val translate = -128f * contrast + 128f + 10f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                satMatrix.postConcat(contrastMatrix)
                colorMatrix.set(satMatrix)
            }

            ImageFilterType.BRIGHTNESS_BOOST -> {
                val translate = 35f
                colorMatrix.set(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, translate,
                        0f, 1f, 0f, 0f, translate,
                        0f, 0f, 1f, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
        }

        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }
}
