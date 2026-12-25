package website.lamnd.docforgepdf.core.detector

import android.graphics.Bitmap
import java.io.Closeable

interface RectangleDetector : Closeable {
    /**
     * Phiên bản suspend chạy trên Dispatchers.Default — dùng trong ViewModel (Gallery import, Auto-detect Edit).
     */
    suspend fun detect(bitmap: Bitmap): DetectionResult

    /**
     * Phiên bản đồng bộ — dùng trong CameraX ImageAnalysis (chạy trên background ExecutorService).
     */
    fun detectSync(bitmap: Bitmap): DetectionResult

    /**
     * Khởi tạo trước model/native runtime trên background thread.
     * Idempotent và an toàn khi gọi nhiều lần.
     */
    fun warmup()

    override fun close()
}
