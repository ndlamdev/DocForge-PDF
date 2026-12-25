package website.lamnd.docforgepdf.core.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import kotlin.math.pow
import kotlin.math.roundToInt

enum class ImageFilterType(val displayName: String) {
    AUTO_SCAN("Tự động Scan"),
    MAGIC_COLOR("Màu sắc nét"),
    BW_DOCUMENT("Đen trắng PDF"),
    GRAYSCALE("Xám tài liệu"),
    BRIGHTEN("Sáng rõ"),
    ORIGINAL("Ảnh gốc")
}

data class EnhancementOptions(
    val brightness: Float = 0f, // [-1f..1f]
    val contrast: Float = 0f    // [-1f..1f]
) {
    val isNeutral: Boolean
        get() = brightness == 0f && contrast == 0f

    fun clamped(): EnhancementOptions = copy(
        brightness = brightness.coerceIn(-1f, 1f),
        contrast = contrast.coerceIn(-1f, 1f)
    )

    companion object {
        val DEFAULT = EnhancementOptions()
    }
}

object ImageFilterHelper {

    fun applyFilter(
        source: Bitmap,
        filterType: ImageFilterType,
        options: EnhancementOptions = EnhancementOptions.DEFAULT
    ): Bitmap {
        val clamped = options.clamped()
        if (filterType == ImageFilterType.ORIGINAL && clamped.isNeutral) return source

        OpenCvDocumentEnhancer.enhance(source, filterType, clamped)?.let { return it }
        return applyColorMatrixFallback(source, filterType, clamped)
    }

    /** LUT 256 mức kéo nền >= whitePoint về 255, mực <= blackPoint về 0, uốn gamma mượt ở giữa. */
    internal fun buildDocumentToneLut(
        blackPoint: Int,
        whitePoint: Int,
        gamma: Double = 1.0
    ): ByteArray {
        val bp = blackPoint.coerceIn(0, 254)
        val wp = whitePoint.coerceIn(bp + 1, 255)
        val span = (wp - bp).toDouble()
        val safeGamma = gamma.coerceAtLeast(0.1)

        return ByteArray(256) { i ->
            val v = when {
                i <= bp -> 0
                i >= wp -> 255
                else -> (((i - bp) / span).pow(safeGamma) * 255.0).roundToInt().coerceIn(0, 255)
            }
            v.toByte()
        }
    }

    /** LUT 256 mức cho tinh chỉnh thủ công brightness [-1..1] và contrast [-1..1]. */
    internal fun buildBrightnessContrastLut(brightness: Float, contrast: Float): ByteArray {
        val b = brightness.coerceIn(-1f, 1f) * 65.0
        val c = 2.0.pow(contrast.coerceIn(-1f, 1f) * 0.85)

        return ByteArray(256) { i ->
            ((i - 128.0) * c + 128.0 + b).roundToInt().coerceIn(0, 255).toByte()
        }
    }

    private fun applyColorMatrixFallback(
        source: Bitmap,
        filterType: ImageFilterType,
        options: EnhancementOptions
    ): Bitmap {
        val result = createBitmap(source.width, source.height)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val colorMatrix = ColorMatrix()

        when (filterType) {
            ImageFilterType.ORIGINAL -> Unit

            ImageFilterType.GRAYSCALE -> colorMatrix.setSaturation(0f)

            ImageFilterType.BW_DOCUMENT -> {
                colorMatrix.setSaturation(0f)
                val contrast = 2.5f
                val translate = -128f * contrast + 128f
                colorMatrix.postConcat(contrastMatrix(contrast, translate))
            }

            ImageFilterType.AUTO_SCAN -> {
                colorMatrix.setSaturation(1.05f)
                val contrast = 1.25f
                val translate = -128f * contrast + 128f + 16f
                colorMatrix.postConcat(contrastMatrix(contrast, translate))
            }

            ImageFilterType.MAGIC_COLOR -> {
                colorMatrix.setSaturation(1.3f)
                val contrast = 1.18f
                val translate = -128f * contrast + 128f + 12f
                colorMatrix.postConcat(contrastMatrix(contrast, translate))
            }

            ImageFilterType.BRIGHTEN -> {
                colorMatrix.postConcat(contrastMatrix(1f, 35f))
            }
        }

        if (!options.isNeutral) {
            val c = 2.0.pow(options.contrast * 0.85).toFloat()
            val b = options.brightness * 65f
            colorMatrix.postConcat(contrastMatrix(c, -128f * c + 128f + b))
        }

        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    private fun contrastMatrix(scale: Float, translate: Float) = ColorMatrix(
        floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
}
