package website.lamnd.docforgepdf.core.detector

import website.lamnd.docforgepdf.core.image.QuadPoints

data class ScanFrameResult(
    val quad: QuadPoints? = null,
    val confidence: Float = 0f,
    val engine: DetectorEngine = DetectorEngine.NONE,
    val inferenceTimeMs: Long = 0L,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0
)
