package website.lamnd.docforgepdf.core.detector

import android.graphics.Bitmap
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import website.lamnd.docforgepdf.core.image.PerspectiveTransformHelper

class ScanAnalyzer(
    private val detector: RectangleDetector,
    private val minIntervalMs: Long = 80L,
    private val onResult: (ScanFrameResult) -> Unit
) : ImageAnalysis.Analyzer {

    @Volatile
    var isPaused: Boolean = false

    @Volatile
    private var isBusy = false
    private var lastRunMs = 0L

    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (isPaused || isBusy || now - lastRunMs < minIntervalMs) {
            imageProxy.close()
            return
        }

        isBusy = true
        lastRunMs = now

        var rawBitmap: Bitmap? = null
        var uprightBitmap: Bitmap? = null

        try {
            val bitmap = imageProxy.toBitmap()
            rawBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false).also { bitmap.recycle() }
            } else {
                bitmap
            }

            val rotation = (((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360).toFloat()
            val rotated = PerspectiveTransformHelper.rotateBitmap(rawBitmap, rotation)
            uprightBitmap = if (rotated !== rawBitmap) {
                rawBitmap.recycle()
                rawBitmap = null
                rotated
            } else {
                rawBitmap
            }

            val fw = uprightBitmap.width
            val fh = uprightBitmap.height
            when (val detection = detector.detectSync(uprightBitmap)) {
                is DetectionResult.Found -> onResult(
                    ScanFrameResult(
                        quad = detection.quad,
                        confidence = detection.confidence,
                        engine = detection.engine,
                        inferenceTimeMs = detection.inferenceTimeMs,
                        frameWidth = fw,
                        frameHeight = fh
                    )
                )
                is DetectionResult.NotFound -> onResult(
                    ScanFrameResult(
                        engine = detection.engine,
                        inferenceTimeMs = detection.inferenceTimeMs,
                        frameWidth = fw,
                        frameHeight = fh
                    )
                )
                is DetectionResult.Error -> onResult(
                    ScanFrameResult(
                        engine = detection.engine,
                        frameWidth = fw,
                        frameHeight = fh
                    )
                )
            }
        } catch (_: Throwable) {
            onResult(ScanFrameResult())
        } finally {
            if (uprightBitmap != null && uprightBitmap !== rawBitmap && !uprightBitmap.isRecycled) {
                uprightBitmap.recycle()
            }
            if (rawBitmap != null && !rawBitmap.isRecycled) {
                rawBitmap.recycle()
            }
            isBusy = false
            imageProxy.close()
        }
    }
}
