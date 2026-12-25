package website.lamnd.docforgepdf.ui.scanner.camera

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Offset
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.core.detector.DetectionResult
import website.lamnd.docforgepdf.core.detector.DetectorEngine
import website.lamnd.docforgepdf.core.detector.DetectorFactory
import website.lamnd.docforgepdf.core.detector.RectangleDetector
import website.lamnd.docforgepdf.core.detector.ScanAnalyzer
import website.lamnd.docforgepdf.core.detector.ScanFrameResult
import website.lamnd.docforgepdf.core.image.PerspectiveTransformHelper
import website.lamnd.docforgepdf.core.image.QuadPoints
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

data class CameraUiState(
    val detectedQuad: QuadPoints? = null,
    val detectionConfidence: Float = 0f,
    val activeEngine: DetectorEngine = DetectorEngine.NONE,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val holdProgress: Float = 0f,
    val remainingSeconds: Float = 0f,
    val statusMessage: String = STATUS_IDLE,
    val isAutoCaptureEnabled: Boolean = true,
    val autoCaptureDelayMs: Long = DEFAULT_AUTO_CAPTURE_DELAY_MS,
    val flashMode: Int = ImageCapture.FLASH_MODE_OFF,
    val isCapturing: Boolean = false,
    val isImporting: Boolean = false,
    val shouldCapture: Boolean = false,
    val errorMessage: String? = null
) {
    val autoCaptureLabel: String
        get() = if (!isAutoCaptureEnabled) {
            "Tắt"
        } else if (autoCaptureDelayMs % 1000L == 0L) {
            "${autoCaptureDelayMs / 1000L}s"
        } else {
            String.format(Locale.US, "%.1fs", autoCaptureDelayMs / 1000f)
        }

    companion object {
        const val DEFAULT_AUTO_CAPTURE_DELAY_MS = 1500L
        val DELAY_OPTIONS_MS = listOf(1000L, 1500L, 2000L, 3000L, 5000L)

        const val STATUS_IDLE = "Điều chỉnh vật thể hình chữ nhật vào khung"
        const val STATUS_EDGE_CLIPPED = "Đưa toàn bộ 4 góc vào trong khung hình"
        const val STATUS_HOLD_STEADY = "Giữ yên thiết bị..."
        const val STATUS_READY_MANUAL = "Đã nhận diện khung — nhấn nút để chụp"
        const val STATUS_AUTO_CAPTURING = "Đang tự động chụp..."
    }
}

internal class AutoCaptureTracker(
    private val gracePeriodMs: Long = 300L,
    private val stabilityThreshold: Float = 0.065f,
    private val snapThreshold: Float = 0.14f,
    private val smoothingAlpha: Float = 0.45f,
    private val edgeMargin: Float = 0.015f
) {
    data class StepOutput(
        val detectedQuad: QuadPoints?,
        val holdProgress: Float,
        val remainingSeconds: Float,
        val statusMessage: String,
        val triggerAutoCapture: Boolean
    )

    private var smoothedQuad: QuadPoints? = null
    private var anchorQuad: QuadPoints? = null
    private var lastSeenMs: Long = 0L
    private var stableSinceMs: Long = 0L
    private var cooldownUntilMs: Long = 0L

    fun reset(cooldownUntil: Long = 0L) {
        smoothedQuad = null
        anchorQuad = null
        lastSeenMs = 0L
        stableSinceMs = 0L
        if (cooldownUntil > cooldownUntilMs) {
            cooldownUntilMs = cooldownUntil
        }
    }

    fun resetTimerOnly() {
        anchorQuad = smoothedQuad
        stableSinceMs = 0L
    }

    fun currentQuad(): QuadPoints? = smoothedQuad

    fun onFrame(
        rawQuad: QuadPoints?,
        nowMs: Long,
        autoCaptureEnabled: Boolean,
        autoCaptureDelayMs: Long
    ): StepOutput {
        if (rawQuad == null) {
            val existing = smoothedQuad
            if (existing != null && nowMs - lastSeenMs <= gracePeriodMs) {
                return buildSteadyOutput(
                    quad = existing,
                    nowMs = nowMs,
                    autoCaptureEnabled = autoCaptureEnabled,
                    autoCaptureDelayMs = autoCaptureDelayMs
                )
            }
            reset()
            return StepOutput(
                detectedQuad = null,
                holdProgress = 0f,
                remainingSeconds = 0f,
                statusMessage = CameraUiState.STATUS_IDLE,
                triggerAutoCapture = false
            )
        }

        lastSeenMs = nowMs
        val prev = smoothedQuad
        val nextQuad = if (prev == null || maxCornerDistance(prev, rawQuad) >= snapThreshold) {
            rawQuad
        } else {
            lerpQuad(prev, rawQuad, smoothingAlpha)
        }
        smoothedQuad = nextQuad

        if (!isInsideFrame(rawQuad) || !isInsideFrame(nextQuad)) {
            anchorQuad = null
            stableSinceMs = 0L
            return StepOutput(
                detectedQuad = nextQuad,
                holdProgress = 0f,
                remainingSeconds = 0f,
                statusMessage = CameraUiState.STATUS_EDGE_CLIPPED,
                triggerAutoCapture = false
            )
        }

        val anchor = anchorQuad
        if (anchor == null || maxCornerDistance(anchor, nextQuad) > stabilityThreshold) {
            anchorQuad = nextQuad
            stableSinceMs = nowMs
            return StepOutput(
                detectedQuad = nextQuad,
                holdProgress = 0f,
                remainingSeconds = autoCaptureDelayMs / 1000f,
                statusMessage = if (autoCaptureEnabled) {
                    CameraUiState.STATUS_HOLD_STEADY
                } else {
                    CameraUiState.STATUS_READY_MANUAL
                },
                triggerAutoCapture = false
            )
        }

        return buildSteadyOutput(
            quad = nextQuad,
            nowMs = nowMs,
            autoCaptureEnabled = autoCaptureEnabled,
            autoCaptureDelayMs = autoCaptureDelayMs
        )
    }

    private fun buildSteadyOutput(
        quad: QuadPoints,
        nowMs: Long,
        autoCaptureEnabled: Boolean,
        autoCaptureDelayMs: Long
    ): StepOutput {
        if (!autoCaptureEnabled) {
            return StepOutput(
                detectedQuad = quad,
                holdProgress = 0f,
                remainingSeconds = 0f,
                statusMessage = CameraUiState.STATUS_READY_MANUAL,
                triggerAutoCapture = false
            )
        }

        if (nowMs < cooldownUntilMs) {
            stableSinceMs = nowMs
            return StepOutput(
                detectedQuad = quad,
                holdProgress = 0f,
                remainingSeconds = autoCaptureDelayMs / 1000f,
                statusMessage = CameraUiState.STATUS_HOLD_STEADY,
                triggerAutoCapture = false
            )
        }

        if (stableSinceMs == 0L) {
            stableSinceMs = nowMs
        }
        val safeDelay = autoCaptureDelayMs.coerceAtLeast(300L)
        val elapsed = (nowMs - stableSinceMs).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / safeDelay.toFloat()).coerceIn(0f, 1f)

        if (elapsed >= safeDelay) {
            return StepOutput(
                detectedQuad = quad,
                holdProgress = 1f,
                remainingSeconds = 0f,
                statusMessage = CameraUiState.STATUS_AUTO_CAPTURING,
                triggerAutoCapture = true
            )
        }

        val remainingSec = (safeDelay - elapsed) / 1000f
        return StepOutput(
            detectedQuad = quad,
            holdProgress = progress,
            remainingSeconds = remainingSec,
            statusMessage = String.format(Locale.US, "Giữ yên %.1fs để tự động chụp", remainingSec),
            triggerAutoCapture = false
        )
    }

    private fun isInsideFrame(q: QuadPoints): Boolean {
        val min = edgeMargin
        val max = 1f - edgeMargin
        return listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).all { pt ->
            pt.x in min..max && pt.y in min..max
        }
    }

    companion object {
        fun maxCornerDistance(a: QuadPoints, b: QuadPoints): Float = maxOf(
            hypot(a.topLeft.x - b.topLeft.x, a.topLeft.y - b.topLeft.y),
            hypot(a.topRight.x - b.topRight.x, a.topRight.y - b.topRight.y),
            hypot(a.bottomRight.x - b.bottomRight.x, a.bottomRight.y - b.bottomRight.y),
            hypot(a.bottomLeft.x - b.bottomLeft.x, a.bottomLeft.y - b.bottomLeft.y)
        )

        private fun lerpOffset(a: Offset, b: Offset, t: Float): Offset = Offset(
            x = a.x + (b.x - a.x) * t,
            y = a.y + (b.y - a.y) * t
        )

        private fun lerpQuad(a: QuadPoints, b: QuadPoints, t: Float): QuadPoints = QuadPoints(
            topLeft = lerpOffset(a.topLeft, b.topLeft, t),
            topRight = lerpOffset(a.topRight, b.topRight, t),
            bottomRight = lerpOffset(a.bottomRight, b.bottomRight, t),
            bottomLeft = lerpOffset(a.bottomLeft, b.bottomLeft, t)
        )

        fun alignQuadToBitmapAspect(
            quad: QuadPoints,
            frameWidth: Int,
            frameHeight: Int,
            bitmapWidth: Int,
            bitmapHeight: Int
        ): QuadPoints {
            if (frameWidth <= 0 || frameHeight <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) {
                return quad
            }
            val frameAspect = frameWidth.toFloat() / frameHeight.toFloat()
            val bitmapAspect = bitmapWidth.toFloat() / bitmapHeight.toFloat()
            if (abs(frameAspect - bitmapAspect) < 0.01f) return quad

            fun mapPoint(pt: Offset): Offset {
                return if (bitmapAspect < frameAspect) {
                    val ratio = bitmapAspect / frameAspect
                    Offset(((pt.x - 0.5f) / ratio + 0.5f).coerceIn(0f, 1f), pt.y.coerceIn(0f, 1f))
                } else {
                    val ratio = frameAspect / bitmapAspect
                    Offset(pt.x.coerceIn(0f, 1f), ((pt.y - 0.5f) / ratio + 0.5f).coerceIn(0f, 1f))
                }
            }

            return QuadPoints(
                topLeft = mapPoint(quad.topLeft),
                topRight = mapPoint(quad.topRight),
                bottomRight = mapPoint(quad.bottomRight),
                bottomLeft = mapPoint(quad.bottomLeft)
            )
        }
    }
}

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val trackerLock = Any()
    private val tracker = AutoCaptureTracker()

    private var lockedQuadForCapture: QuadPoints? = null
    private var lockedFrameWidth: Int = 0
    private var lockedFrameHeight: Int = 0

    private val _uiState = MutableStateFlow(
        CameraUiState(
            isAutoCaptureEnabled = prefs.getBoolean(KEY_AUTO_CAPTURE_ENABLED, true),
            autoCaptureDelayMs = prefs.getLong(
                KEY_AUTO_CAPTURE_DELAY_MS,
                CameraUiState.DEFAULT_AUTO_CAPTURE_DELAY_MS
            )
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val detector: RectangleDetector = DetectorFactory.create(application)

    val analyzerExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    val scanAnalyzer = ScanAnalyzer(
        detector = detector,
        onResult = ::onFrameAnalyzed
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            detector.warmup()
        }
    }

    fun onCameraResumed() {
        val now = System.currentTimeMillis()
        synchronized(trackerLock) {
            tracker.reset(cooldownUntil = now + RESUME_SETTLE_MS)
        }
        scanAnalyzer.isPaused = false
        _uiState.update {
            it.copy(
                detectedQuad = null,
                holdProgress = 0f,
                remainingSeconds = 0f,
                isCapturing = false,
                shouldCapture = false,
                statusMessage = CameraUiState.STATUS_IDLE
            )
        }
    }

    fun onCameraPaused() {
        scanAnalyzer.isPaused = true
        synchronized(trackerLock) {
            tracker.reset()
        }
    }

    fun cycleFlashMode() {
        _uiState.update { current ->
            val next = when (current.flashMode) {
                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_ON
                ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_AUTO
                else -> ImageCapture.FLASH_MODE_OFF
            }
            current.copy(flashMode = next)
        }
    }

    fun setAutoCaptureEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_CAPTURE_ENABLED, enabled) }
        synchronized(trackerLock) {
            tracker.resetTimerOnly()
        }
        _uiState.update {
            it.copy(
                isAutoCaptureEnabled = enabled,
                holdProgress = 0f,
                remainingSeconds = 0f,
                statusMessage = if (it.detectedQuad != null) {
                    if (enabled) CameraUiState.STATUS_HOLD_STEADY else CameraUiState.STATUS_READY_MANUAL
                } else {
                    CameraUiState.STATUS_IDLE
                }
            )
        }
    }

    fun setAutoCaptureDelay(delayMs: Long) {
        prefs.edit {
            putLong(KEY_AUTO_CAPTURE_DELAY_MS, delayMs)
                .putBoolean(KEY_AUTO_CAPTURE_ENABLED, true)
        }
        synchronized(trackerLock) {
            tracker.resetTimerOnly()
        }
        _uiState.update {
            it.copy(
                isAutoCaptureEnabled = true,
                autoCaptureDelayMs = delayMs,
                holdProgress = 0f,
                remainingSeconds = delayMs / 1000f
            )
        }
    }

    fun requestManualCapture() {
        val current = _uiState.value
        if (current.isCapturing || current.shouldCapture) return
        lockAndTriggerCapture(
            quad = synchronized(trackerLock) { tracker.currentQuad() },
            frameWidth = current.frameWidth,
            frameHeight = current.frameHeight
        )
    }

    fun onFrameAnalyzed(result: ScanFrameResult) {
        val snapshot = _uiState.value
        if (snapshot.isCapturing || snapshot.shouldCapture) return

        val rawQuad = if (result.quad != null && result.frameWidth > 0 && result.frameHeight > 0) {
            result.quad
        } else {
            null
        }

        val step = synchronized(trackerLock) {
            tracker.onFrame(
                rawQuad = rawQuad,
                nowMs = System.currentTimeMillis(),
                autoCaptureEnabled = snapshot.isAutoCaptureEnabled,
                autoCaptureDelayMs = snapshot.autoCaptureDelayMs
            )
        }

        if (step.triggerAutoCapture) {
            lockAndTriggerCapture(
                quad = step.detectedQuad,
                frameWidth = result.frameWidth,
                frameHeight = result.frameHeight
            )
        } else {
            _uiState.update { current ->
                if (current.isCapturing || current.shouldCapture) {
                    current
                } else {
                    current.copy(
                        detectedQuad = step.detectedQuad,
                        detectionConfidence = if (step.detectedQuad != null) result.confidence else 0f,
                        activeEngine = if (step.detectedQuad != null) result.engine else DetectorEngine.NONE,
                        frameWidth = if (result.frameWidth > 0) result.frameWidth else current.frameWidth,
                        frameHeight = if (result.frameHeight > 0) result.frameHeight else current.frameHeight,
                        holdProgress = step.holdProgress,
                        remainingSeconds = step.remainingSeconds,
                        statusMessage = step.statusMessage
                    )
                }
            }
        }
    }

    private fun lockAndTriggerCapture(quad: QuadPoints?, frameWidth: Int, frameHeight: Int) {
        scanAnalyzer.isPaused = true
        lockedQuadForCapture = quad
        lockedFrameWidth = frameWidth
        lockedFrameHeight = frameHeight
        _uiState.update {
            it.copy(
                detectedQuad = quad,
                holdProgress = if (quad != null) 1f else 0f,
                shouldCapture = true,
                statusMessage = CameraUiState.STATUS_AUTO_CAPTURING
            )
        }
    }

    fun onCaptureStarted() {
        _uiState.update {
            it.copy(isCapturing = true, shouldCapture = false)
        }
    }

    fun processCapturedImage(
        imageProxy: ImageProxy,
        onPageCaptured: (Bitmap, QuadPoints?) -> Unit
    ) {
        val capturedQuad = lockedQuadForCapture
        val fw = lockedFrameWidth
        val fh = lockedFrameHeight

        viewModelScope.launch {
            val decoded = withContext(Dispatchers.Default) {
                try {
                    val buffer = imageProxy.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                    val rotation = imageProxy.imageInfo.rotationDegrees.toFloat()
                    val rotated = PerspectiveTransformHelper.rotateBitmap(raw, rotation)
                    if (rotated !== raw) raw.recycle()
                    val alignedQuad = capturedQuad?.let {
                        AutoCaptureTracker.alignQuadToBitmapAspect(
                            quad = it,
                            frameWidth = fw,
                            frameHeight = fh,
                            bitmapWidth = rotated.width,
                            bitmapHeight = rotated.height
                        )
                    }
                    rotated to alignedQuad
                } catch (_: Exception) {
                    null
                } finally {
                    imageProxy.close()
                }
            }

            finishCaptureCycle()
            if (decoded != null) {
                onPageCaptured(decoded.first, decoded.second)
            } else {
                _uiState.update { it.copy(errorMessage = "Không thể xử lý ảnh chụp") }
            }
        }
    }

    fun onCaptureError(message: String?) {
        finishCaptureCycle()
        _uiState.update {
            it.copy(errorMessage = "Chụp ảnh thất bại: ${message ?: "Lỗi không xác định"}")
        }
    }

    private fun finishCaptureCycle() {
        val now = System.currentTimeMillis()
        synchronized(trackerLock) {
            tracker.reset(cooldownUntil = now + POST_CAPTURE_COOLDOWN_MS)
        }
        lockedQuadForCapture = null
        scanAnalyzer.isPaused = false
        _uiState.update {
            it.copy(
                detectedQuad = null,
                holdProgress = 0f,
                remainingSeconds = 0f,
                isCapturing = false,
                shouldCapture = false,
                statusMessage = CameraUiState.STATUS_IDLE
            )
        }
    }

    fun importFromGallery(
        uris: List<Uri>,
        onPagesImported: (List<Pair<Bitmap, QuadPoints?>>) -> Unit
    ) {
        if (uris.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        _uiState.update { it.copy(isImporting = true) }

        viewModelScope.launch {
            val bitmaps = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    try {
                        val source = ImageDecoder.createSource(resolver, uri)
                        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            decoder.isMutableRequired = true
                            val w = info.size.width
                            val h = info.size.height
                            val maxDim = max(w, h)
                            if (maxDim > GALLERY_IMPORT_MAX_DIM) {
                                val scale = GALLERY_IMPORT_MAX_DIM.toFloat() / maxDim.toFloat()
                                decoder.setTargetSize(
                                    (w * scale).toInt().coerceAtLeast(1),
                                    (h * scale).toInt().coerceAtLeast(1)
                                )
                            }
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            val detectedItems = withContext(Dispatchers.Default) {
                bitmaps.map { bitmap ->
                    val quad = (detector.detect(bitmap) as? DetectionResult.Found)?.quad
                    bitmap to quad
                }
            }
            _uiState.update { it.copy(isImporting = false) }
            if (detectedItems.isNotEmpty()) {
                onPagesImported(detectedItems)
            } else {
                _uiState.update { it.copy(errorMessage = "Không thể tải ảnh đã chọn") }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        scanAnalyzer.isPaused = true
        analyzerExecutor.shutdown()
        detector.close()
    }

    companion object {
        private const val PREFS_NAME = "scanner_camera_prefs"
        private const val KEY_AUTO_CAPTURE_ENABLED = "auto_capture_enabled"
        private const val KEY_AUTO_CAPTURE_DELAY_MS = "auto_capture_delay_ms"
        private const val RESUME_SETTLE_MS = 600L
        private const val POST_CAPTURE_COOLDOWN_MS = 1200L
        private const val GALLERY_IMPORT_MAX_DIM = 3000
    }
}
