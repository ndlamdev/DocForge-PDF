package website.lamnd.docforgepdf.core.detector

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.nio.FloatBuffer

enum class ColorOrder { RGB, BGR }

/**
 * Engine nhận diện chính sử dụng ONNX Runtime Mobile + DocAligner LCNet100 Heatmap Regression.
 * - Tải model lazy, thread-safe qua [sessionLock].
 * - Tái sử dụng buffer preprocess/postprocess để giảm GC churn trên luồng camera real-time.
 * - Không bao giờ throw unchecked exception ra caller; trả [DetectionResult.Error] khi gặp sự cố.
 */
class OnnxDocAlignerDetector(
    context: Context,
    private val assetPath: String = DEFAULT_ASSET_PATH,
    private val heatmapThreshold: Float = 0.30f,
    private val colorOrder: ColorOrder = ColorOrder.RGB
) : RectangleDetector {

    private val appContext = context.applicationContext
    private val sessionLock = Any()

    @Volatile
    private var isClosed: Boolean = false

    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var inputName: String = "img"
    private var inputHeight: Int = DEFAULT_INPUT_SIZE
    private var inputWidth: Int = DEFAULT_INPUT_SIZE
    private var lastLoadError: DetectionResult.Error? = null

    private var pixelBuffer: IntArray = IntArray(0)
    private var inputFloatBuffer: FloatArray = FloatArray(0)
    private var outputFloatBuffer: FloatArray = FloatArray(0)

    override suspend fun detect(bitmap: Bitmap): DetectionResult = withContext(Dispatchers.Default) {
        detectSync(bitmap)
    }

    override fun detectSync(bitmap: Bitmap): DetectionResult {
        if (isClosed) {
            return DetectionResult.Error(
                code = DetectorErrorCode.DETECTOR_CLOSED,
                message = "OnnxDocAlignerDetector đã bị đóng",
                engine = DetectorEngine.ONNX_DOC_ALIGNER
            )
        }
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return DetectionResult.Error(
                code = DetectorErrorCode.INVALID_INPUT_BITMAP,
                message = "Bitmap đầu vào không hợp lệ",
                engine = DetectorEngine.ONNX_DOC_ALIGNER
            )
        }

        val startMs = SystemClock.elapsedRealtime()
        var workingBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null

        return try {
            synchronized(sessionLock) {
                if (isClosed) {
                    return DetectionResult.Error(
                        code = DetectorErrorCode.DETECTOR_CLOSED,
                        message = "OnnxDocAlignerDetector đã bị đóng",
                        engine = DetectorEngine.ONNX_DOC_ALIGNER
                    )
                }

                val loadError = ensureSessionLocked()
                if (loadError != null) return loadError

                val env = ortEnv ?: return DetectionResult.Error(
                    code = DetectorErrorCode.MODEL_LOAD_FAILED,
                    message = "OrtEnvironment chưa sẵn sàng",
                    engine = DetectorEngine.ONNX_DOC_ALIGNER
                )
                val session = ortSession ?: return DetectionResult.Error(
                    code = DetectorErrorCode.MODEL_LOAD_FAILED,
                    message = "OrtSession chưa sẵn sàng",
                    engine = DetectorEngine.ONNX_DOC_ALIGNER
                )

                val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false).also { workingBitmap = it }
                } else {
                    bitmap
                }

                val targetW = inputWidth
                val targetH = inputHeight
                val resized = if (source.width == targetW && source.height == targetH) {
                    source
                } else {
                    Bitmap.createScaledBitmap(source, targetW, targetH, true).also {
                        scaledBitmap = it
                    }
                }

                val planeSize = targetW * targetH
                if (pixelBuffer.size != planeSize) {
                    pixelBuffer = IntArray(planeSize)
                }
                if (inputFloatBuffer.size != planeSize * 3) {
                    inputFloatBuffer = FloatArray(planeSize * 3)
                }

                resized.getPixels(pixelBuffer, 0, targetW, 0, 0, targetW, targetH)
                fillInputBuffer(pixelBuffer, inputFloatBuffer, planeSize, colorOrder)

                val shape = longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
                val decoded = OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(inputFloatBuffer),
                    shape
                ).use { inputTensor ->
                    session.run(mapOf(inputName to inputTensor)).use { results ->
                        val outputTensor = results.get(0) as? OnnxTensor
                            ?: return DetectionResult.Error(
                                code = DetectorErrorCode.INFERENCE_FAILED,
                                message = "Output ONNX không phải OnnxTensor",
                                engine = DetectorEngine.ONNX_DOC_ALIGNER
                            )

                        val outShape = outputTensor.info.shape
                        val channels: Int
                        val outH: Int
                        val outW: Int
                        when (outShape.size) {
                            4 -> {
                                channels = outShape[1].toInt()
                                outH = outShape[2].toInt()
                                outW = outShape[3].toInt()
                            }
                            3 -> {
                                channels = outShape[0].toInt()
                                outH = outShape[1].toInt()
                                outW = outShape[2].toInt()
                            }
                            else -> return DetectionResult.Error(
                                code = DetectorErrorCode.INFERENCE_FAILED,
                                message = "Output shape không hỗ trợ: ${outShape.contentToString()}",
                                engine = DetectorEngine.ONNX_DOC_ALIGNER
                            )
                        }

                        val totalFloats = channels * outH * outW
                        if (totalFloats <= 0) {
                            return DetectionResult.NotFound(
                                engine = DetectorEngine.ONNX_DOC_ALIGNER,
                                inferenceTimeMs = SystemClock.elapsedRealtime() - startMs
                            )
                        }
                        if (outputFloatBuffer.size != totalFloats) {
                            outputFloatBuffer = FloatArray(totalFloats)
                        }

                        val fb = outputTensor.floatBuffer
                        fb.rewind()
                        fb.get(outputFloatBuffer, 0, totalFloats)

                        HeatmapDecoder.decode(
                            heatmaps = outputFloatBuffer,
                            channels = channels,
                            height = outH,
                            width = outW,
                            heatmapThreshold = heatmapThreshold
                        )
                    }
                }

                val elapsedMs = SystemClock.elapsedRealtime() - startMs
                if (decoded != null) {
                    DetectionResult.Found(
                        quad = decoded.quad,
                        confidence = decoded.confidence,
                        engine = DetectorEngine.ONNX_DOC_ALIGNER,
                        inferenceTimeMs = elapsedMs
                    )
                } else {
                    DetectionResult.NotFound(
                        engine = DetectorEngine.ONNX_DOC_ALIGNER,
                        inferenceTimeMs = elapsedMs
                    )
                }
            }
        } catch (t: Throwable) {
            DetectionResult.Error(
                code = DetectorErrorCode.INFERENCE_FAILED,
                message = "Lỗi suy luận ONNX: ${t.message ?: t.javaClass.simpleName}",
                engine = DetectorEngine.ONNX_DOC_ALIGNER,
                cause = t
            )
        } finally {
            if (scaledBitmap != null && scaledBitmap !== workingBitmap && scaledBitmap !== bitmap) {
                scaledBitmap.recycle()
            }
            if (workingBitmap != null && workingBitmap !== bitmap) {
                workingBitmap.recycle()
            }
        }
    }

    override fun warmup() {
        if (isClosed) return
        synchronized(sessionLock) {
            if (!isClosed) {
                ensureSessionLocked()
            }
        }
    }

    override fun close() {
        isClosed = true
        synchronized(sessionLock) {
            try {
                ortSession?.close()
            } catch (_: Throwable) {
            } finally {
                ortSession = null
                pixelBuffer = IntArray(0)
                inputFloatBuffer = FloatArray(0)
                outputFloatBuffer = FloatArray(0)
            }
        }
    }

    private fun ensureSessionLocked(): DetectionResult.Error? {
        if (ortSession != null) return null
        lastLoadError?.let { return it }

        return try {
            val modelBytes = appContext.assets.open(assetPath).use { it.readBytes() }
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(2)
            }
            val session = options.use { env.createSession(modelBytes, it) }

            val resolvedInputName = session.inputNames.firstOrNull() ?: "img"
            val inputInfo = session.inputInfo[resolvedInputName]?.info as? TensorInfo
            val shape = inputInfo?.shape
            val h = if (shape != null && shape.size >= 4 && shape[2] > 0) shape[2].toInt() else DEFAULT_INPUT_SIZE
            val w = if (shape != null && shape.size >= 4 && shape[3] > 0) shape[3].toInt() else DEFAULT_INPUT_SIZE

            ortEnv = env
            ortSession = session
            inputName = resolvedInputName
            inputHeight = h
            inputWidth = w
            lastLoadError = null
            null
        } catch (e: FileNotFoundException) {
            DetectionResult.Error(
                code = DetectorErrorCode.MODEL_NOT_FOUND,
                message = "Không tìm thấy model ONNX tại assets/$assetPath",
                engine = DetectorEngine.ONNX_DOC_ALIGNER,
                cause = e
            ).also { lastLoadError = it }
        } catch (t: Throwable) {
            DetectionResult.Error(
                code = DetectorErrorCode.MODEL_LOAD_FAILED,
                message = "Không thể nạp model ONNX: ${t.message ?: t.javaClass.simpleName}",
                engine = DetectorEngine.ONNX_DOC_ALIGNER,
                cause = t
            ).also { lastLoadError = it }
        }
    }

    private fun fillInputBuffer(
        pixels: IntArray,
        out: FloatArray,
        planeSize: Int,
        order: ColorOrder
    ) {
        val inv255 = 1f / 255f
        val c0Offset = 0
        val c1Offset = planeSize
        val c2Offset = planeSize * 2

        if (order == ColorOrder.RGB) {
            for (i in 0 until planeSize) {
                val argb = pixels[i]
                out[c0Offset + i] = ((argb shr 16) and 0xFF) * inv255
                out[c1Offset + i] = ((argb shr 8) and 0xFF) * inv255
                out[c2Offset + i] = (argb and 0xFF) * inv255
            }
        } else {
            for (i in 0 until planeSize) {
                val argb = pixels[i]
                out[c0Offset + i] = (argb and 0xFF) * inv255
                out[c1Offset + i] = ((argb shr 8) and 0xFF) * inv255
                out[c2Offset + i] = ((argb shr 16) and 0xFF) * inv255
            }
        }
    }

    companion object {
        const val DEFAULT_ASSET_PATH = "models/lcnet100_h_e_bifpn_256_fp32.onnx"
        private const val DEFAULT_INPUT_SIZE = 256
    }
}
