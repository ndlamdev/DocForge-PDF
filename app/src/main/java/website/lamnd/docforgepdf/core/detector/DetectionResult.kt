package website.lamnd.docforgepdf.core.detector

import website.lamnd.docforgepdf.core.image.QuadPoints

enum class DetectorEngine {
    ONNX_DOC_ALIGNER,
    OPENCV_ENHANCED,
    NONE
}

enum class DetectorErrorCode {
    MODEL_NOT_FOUND,
    MODEL_LOAD_FAILED,
    OPENCV_NOT_INITIALIZED,
    INVALID_INPUT_BITMAP,
    INFERENCE_FAILED,
    DETECTOR_CLOSED
}

sealed interface DetectionResult {
    data class Found(
        val quad: QuadPoints,
        val confidence: Float,
        val engine: DetectorEngine,
        val inferenceTimeMs: Long
    ) : DetectionResult

    data class NotFound(
        val engine: DetectorEngine = DetectorEngine.NONE,
        val inferenceTimeMs: Long = 0L
    ) : DetectionResult

    data class Error(
        val code: DetectorErrorCode,
        val message: String,
        val engine: DetectorEngine = DetectorEngine.NONE,
        val cause: Throwable? = null
    ) : DetectionResult
}
