package website.lamnd.docforgepdf.core.detector

import android.content.Context

object DetectorFactory {
    fun create(context: Context): RectangleDetector {
        val appContext = context.applicationContext
        return HybridRectangleDetector(
            primary = OnnxDocAlignerDetector(appContext),
            fallback = EnhancedOpenCvDetector()
        )
    }
}
