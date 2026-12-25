package website.lamnd.docforgepdf.core.image

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import website.lamnd.docforgepdf.core.detector.OpenCvInitializer
import kotlin.math.max

/**
 * Pipeline cân bằng màu & tái tạo chất lượng scan PDF dùng OpenCV 5.1.0:
 * - Khử bóng đổ & cân bằng trắng cục bộ bằng chia nền ước lượng (MORPH_CLOSE trên lưới <= 320px).
 * - Đẩy trắng nền giấy mượt qua LUT, bảo vệ vùng ảnh tối bằng giới hạn maxGain.
 * - Đen trắng PDF dùng Fast Sauvola O(1) qua boxFilter kèm anti-aliased soft ramp.
 */
internal object OpenCvDocumentEnhancer {

    private const val BG_MAX_DIM = 320.0

    fun enhance(
        source: Bitmap,
        filterType: ImageFilterType,
        options: EnhancementOptions
    ): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        if (!OpenCvInitializer.ensureInitialized()) return null

        var working: Bitmap? = null
        val rgba = Mat()
        val bgr = Mat()
        var processed: Mat? = null
        val outRgba = Mat()

        return try {
            val readable = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false).also { working = it }
            } else {
                source
            }
            Utils.bitmapToMat(readable, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)

            val result = when (filterType) {
                ImageFilterType.AUTO_SCAN -> enhanceAutoScan(bgr)
                ImageFilterType.MAGIC_COLOR -> enhanceMagicColor(bgr)
                ImageFilterType.BW_DOCUMENT -> enhanceBwSauvola(bgr)
                ImageFilterType.GRAYSCALE -> enhanceGrayscale(bgr)
                ImageFilterType.BRIGHTEN -> enhanceBrighten(bgr)
                ImageFilterType.ORIGINAL -> bgr.clone()
            }
            processed = result

            if (!options.isNeutral) {
                applyLut(result, ImageFilterHelper.buildBrightnessContrastLut(options.brightness, options.contrast))
            }

            val convCode = if (result.channels() == 1) Imgproc.COLOR_GRAY2RGBA else Imgproc.COLOR_BGR2RGBA
            Imgproc.cvtColor(result, outRgba, convCode)

            val outBitmap = createBitmap(source.width, source.height)
            Utils.matToBitmap(outRgba, outBitmap)
            outBitmap
        } catch (_: Throwable) {
            null
        } finally {
            outRgba.release()
            processed?.release()
            bgr.release()
            rgba.release()
            if (working != null && working !== source) {
                working.recycle()
            }
        }
    }

    private fun enhanceAutoScan(bgr: Mat): Mat {
        val bg = estimateIllumination(bgr)
        return try {
            val norm = divideByIllumination(bgr, bg, floor = 40.0, maxGain = 2.8)
            try {
                applyLut(norm, ImageFilterHelper.buildDocumentToneLut(blackPoint = 16, whitePoint = 218, gamma = 0.92))
                applyUnsharpMask(norm, amount = 0.35, sigma = 1.2)
            } finally {
                norm.release()
            }
        } finally {
            bg.release()
        }
    }

    private fun enhanceMagicColor(bgr: Mat): Mat {
        val bg = estimateIllumination(bgr)
        val hsv = Mat()
        val hsvChannels = ArrayList<Mat>()
        return try {
            val norm = divideByIllumination(bgr, bg, floor = 38.0, maxGain = 3.0)
            try {
                applyLut(norm, ImageFilterHelper.buildDocumentToneLut(blackPoint = 22, whitePoint = 212, gamma = 0.90))
                Imgproc.cvtColor(norm, hsv, Imgproc.COLOR_BGR2HSV)
                Core.split(hsv, hsvChannels)
                hsvChannels[1].convertTo(hsvChannels[1], CvType.CV_8U, 1.25, 0.0)
                Core.merge(hsvChannels, hsv)
                Imgproc.cvtColor(hsv, norm, Imgproc.COLOR_HSV2BGR)
                applyUnsharpMask(norm, amount = 0.40, sigma = 1.1)
            } finally {
                norm.release()
            }
        } finally {
            hsvChannels.forEach { it.release() }
            hsv.release()
            bg.release()
        }
    }

    private fun enhanceBwSauvola(bgr: Mat): Mat {
        val l = extractLChannel(bgr)
        val bg = estimateIllumination(l)
        return try {
            val lNorm = divideByIllumination(l, bg, floor = 36.0, maxGain = 3.0)
            try {
                applyFastSauvola(lNorm, winSize = 31, k = 0.20, halfBand = 12.0)
            } finally {
                lNorm.release()
            }
        } finally {
            bg.release()
            l.release()
        }
    }

    private fun enhanceGrayscale(bgr: Mat): Mat {
        val l = extractLChannel(bgr)
        val bg = estimateIllumination(l)
        return try {
            val lNorm = divideByIllumination(l, bg, floor = 38.0, maxGain = 2.8)
            try {
                applyLut(lNorm, ImageFilterHelper.buildDocumentToneLut(blackPoint = 18, whitePoint = 218, gamma = 0.95))
                applyUnsharpMask(lNorm, amount = 0.30, sigma = 1.2)
            } finally {
                lNorm.release()
            }
        } finally {
            bg.release()
            l.release()
        }
    }

    private fun enhanceBrighten(bgr: Mat): Mat {
        val balanced = applyLabWhiteBalance(bgr)
        val lab = Mat()
        val channels = ArrayList<Mat>()
        val lClahe = Mat()
        val out = Mat()
        return try {
            Imgproc.cvtColor(balanced, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, channels)
            Imgproc.createCLAHE(1.8, Size(8.0, 8.0)).apply(channels[0], lClahe)
            applyLut(lClahe, ImageFilterHelper.buildDocumentToneLut(blackPoint = 4, whitePoint = 248, gamma = 0.86))
            channels[0].release()
            channels[0] = lClahe
            Core.merge(channels, lab)
            Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2BGR)
            out
        } finally {
            // Avoid double-releasing lClahe if swapped into channels[0].
            if (channels.firstOrNull() !== lClahe) lClahe.release()
            channels.forEach { it.release() }
            lab.release()
            balanced.release()
        }
    }

    private fun extractLChannel(bgr: Mat): Mat {
        val lab = Mat()
        val channels = ArrayList<Mat>()
        return try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, channels)
            channels[0].clone()
        } finally {
            channels.forEach { it.release() }
            lab.release()
        }
    }

    /** MORPH_CLOSE xóa chữ tối trên giấy sáng để giữ nguyên bề mặt giấy và bóng đổ. */
    private fun estimateIllumination(src: Mat): Mat {
        val maxDim = max(src.cols(), src.rows()).toDouble()
        val scale = if (maxDim > BG_MAX_DIM) BG_MAX_DIM / maxDim else 1.0
        val small = Mat()
        val closed = Mat()
        val blurred = Mat()
        val fullBg = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(17.0, 17.0))

        return try {
            if (scale < 1.0) {
                Imgproc.resize(
                    src,
                    small,
                    Size(
                        (src.cols() * scale).coerceAtLeast(1.0),
                        (src.rows() * scale).coerceAtLeast(1.0)
                    ),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA
                )
            } else {
                src.copyTo(small)
            }
            Imgproc.morphologyEx(small, closed, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.GaussianBlur(closed, blurred, Size(21.0, 21.0), 0.0)
            if (scale < 1.0) {
                Imgproc.resize(blurred, fullBg, src.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
                fullBg.clone()
            } else {
                blurred.clone()
            }
        } finally {
            fullBg.release()
            kernel.release()
            blurred.release()
            closed.release()
            small.release()
        }
    }

    private fun divideByIllumination(
        src8u: Mat,
        bg8u: Mat,
        floor: Double,
        maxGain: Double
    ): Mat {
        val ch = src8u.channels()
        val floatType = if (ch == 1) CvType.CV_32FC1 else CvType.CV_32FC3
        val floorScalar = if (ch == 1) Scalar(floor) else Scalar(floor, floor, floor)
        val gainScalar = if (ch == 1) Scalar(maxGain) else Scalar(maxGain, maxGain, maxGain)

        val src32 = Mat()
        val bg32 = Mat()
        val safeBg = Mat()
        val gain = Mat()
        val scaled = Mat()
        val out = Mat()

        return try {
            src8u.convertTo(src32, floatType)
            bg8u.convertTo(bg32, floatType)
            Core.max(bg32, floorScalar, safeBg)
            Core.divide(255.0, safeBg, gain)
            Core.min(gain, gainScalar, gain)
            Core.multiply(src32, gain, scaled)
            scaled.convertTo(out, src8u.type())
            out
        } finally {
            scaled.release()
            gain.release()
            safeBg.release()
            bg32.release()
            src32.release()
        }
    }

    private fun applyFastSauvola(lNorm8u: Mat, winSize: Int, k: Double, halfBand: Double): Mat {
        val l32 = Mat()
        val mean = Mat()
        val sq = Mat()
        val meanSq = Mat()
        val meanMean = Mat()
        val variance = Mat()
        val std = Mat()
        val factor = Mat()
        val thresh = Mat()
        val diff = Mat()
        val out = Mat()

        return try {
            val size = Size(winSize.toDouble(), winSize.toDouble())
            lNorm8u.convertTo(l32, CvType.CV_32FC1)
            Imgproc.boxFilter(l32, mean, CvType.CV_32FC1, size)
            Core.multiply(l32, l32, sq)
            Imgproc.boxFilter(sq, meanSq, CvType.CV_32FC1, size)
            Core.multiply(mean, mean, meanMean)
            Core.subtract(meanSq, meanMean, variance)
            Core.max(variance, Scalar(0.0), variance)
            Core.sqrt(variance, std)

            std.convertTo(factor, CvType.CV_32FC1, k / 128.0, 1.0 - k)
            Core.multiply(mean, factor, thresh)
            Core.subtract(l32, thresh, diff)
            // Soft ramp quanh ngưỡng T giúp chữ sắc nét và không bị răng cưa trên PDF.
            diff.convertTo(out, CvType.CV_8UC1, 255.0 / (2.0 * halfBand), 127.5)
            out
        } finally {
            diff.release()
            thresh.release()
            factor.release()
            std.release()
            variance.release()
            meanMean.release()
            meanSq.release()
            sq.release()
            mean.release()
            l32.release()
        }
    }

    private fun applyLabWhiteBalance(bgr: Mat): Mat {
        val lab = Mat()
        val channels = ArrayList<Mat>()
        val brightMask = Mat()
        val out = Mat()
        return try {
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, channels)
            Core.compare(channels[0], Scalar(160.0), brightMask, Core.CMP_GE)
            val useMask = Core.countNonZero(brightMask) >= (bgr.rows() * bgr.cols()) / 20
            val meanA = (if (useMask) Core.mean(channels[1], brightMask) else Core.mean(channels[1])).`val`[0]
            val meanB = (if (useMask) Core.mean(channels[2], brightMask) else Core.mean(channels[2])).`val`[0]
            val shiftA = (meanA - 128.0) * 0.85
            val shiftB = (meanB - 128.0) * 0.85
            Core.subtract(channels[1], Scalar(shiftA), channels[1])
            Core.subtract(channels[2], Scalar(shiftB), channels[2])
            Core.merge(channels, lab)
            Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2BGR)
            out
        } finally {
            brightMask.release()
            channels.forEach { it.release() }
            lab.release()
        }
    }

    private fun applyLut(mat8u: Mat, lutBytes: ByteArray) {
        val lut = Mat(1, 256, CvType.CV_8UC1)
        try {
            lut.put(0, 0, lutBytes)
            Core.LUT(mat8u, lut, mat8u)
        } finally {
            lut.release()
        }
    }

    private fun applyUnsharpMask(src: Mat, amount: Double, sigma: Double): Mat {
        val blurred = Mat()
        val dst = Mat()
        return try {
            Imgproc.GaussianBlur(src, blurred, Size(0.0, 0.0), sigma)
            Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, dst)
            dst
        } finally {
            blurred.release()
        }
    }
}
