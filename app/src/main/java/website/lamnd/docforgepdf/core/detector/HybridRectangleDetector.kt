package website.lamnd.docforgepdf.core.detector

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Bộ điều phối Hybrid: ưu tiên [primary] (ONNX DocAligner), tự động fallback sang [fallback]
 * (Enhanced OpenCV) khi Primary không tìm thấy, bị lỗi, hoặc confidence thấp hơn [minPrimaryConfidence].
 */
class HybridRectangleDetector(
    private val primary: RectangleDetector,
    private val fallback: RectangleDetector,
    private val minPrimaryConfidence: Float = 0.45f
) : RectangleDetector {

    override suspend fun detect(bitmap: Bitmap): DetectionResult = withContext(Dispatchers.Default) {
        detectSync(bitmap)
    }

    override fun detectSync(bitmap: Bitmap): DetectionResult {
        val primaryResult = primary.detectSync(bitmap)
        if (primaryResult is DetectionResult.Found && primaryResult.confidence >= minPrimaryConfidence) {
            return primaryResult
        }

        val fallbackResult = fallback.detectSync(bitmap)
        return when {
            fallbackResult is DetectionResult.Found -> {
                if (primaryResult is DetectionResult.Found && primaryResult.confidence > fallbackResult.confidence) {
                    primaryResult
                } else {
                    fallbackResult
                }
            }
            primaryResult is DetectionResult.Found -> primaryResult
            primaryResult is DetectionResult.Error && fallbackResult is DetectionResult.Error -> primaryResult
            else -> DetectionResult.NotFound()
        }
    }

    override fun warmup() {
        try {
            primary.warmup()
        } catch (_: Throwable) {
        }
    }

    override fun close() {
        try {
            primary.close()
        } catch (_: Throwable) {
        }
        try {
            fallback.close()
        } catch (_: Throwable) {
        }
    }
}
