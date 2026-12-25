package website.lamnd.docforgepdf.core.detector

import android.util.Log
import org.opencv.android.OpenCVLoader

/**
 * Khởi tạo OpenCV lazy, thread-safe trên background thread (tuyệt đối không chạy trên Main thread).
 */
object OpenCvInitializer {
    private const val TAG = "OpenCvInitializer"

    @Volatile
    private var initialized: Boolean = false

    fun ensureInitialized(): Boolean {
        if (initialized) return true
        synchronized(this) {
            if (initialized) return true
            return try {
                val ok = OpenCVLoader.initLocal()
                initialized = ok
                if (ok) {
                    Log.i(TAG, "OpenCV initialized lazily")
                } else {
                    Log.e(TAG, "OpenCV lazy initialization returned false")
                }
                ok
            } catch (t: Throwable) {
                Log.e(TAG, "OpenCV lazy initialization failed", t)
                false
            }
        }
    }
}
