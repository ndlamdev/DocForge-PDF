package website.lamnd.docforgepdf.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import website.lamnd.docforgepdf.core.data.local.saf.SafUriManager
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class PdfErrorCode {
    FILE_NOT_FOUND_OR_UNREADABLE,
    PERMISSION_DENIED,
    PASSWORD_PROTECTED,
    CORRUPTED_OR_INVALID_PDF,
    EMPTY_DOCUMENT,
    RENDER_FAILED,
    SESSION_CLOSED
}

class PdfLoadException(
    val code: PdfErrorCode,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause)

fun PdfErrorCode.toVietnameseMessage(): String = when (this) {
    PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE -> "Không thể mở tệp PDF đã chọn."
    PdfErrorCode.PERMISSION_DENIED -> "Không có quyền đọc tệp PDF đã chọn."
    PdfErrorCode.PASSWORD_PROTECTED -> "Tệp PDF được bảo vệ bằng mật khẩu, không thể mở."
    PdfErrorCode.CORRUPTED_OR_INVALID_PDF -> "Tệp PDF bị hỏng hoặc không đúng định dạng."
    PdfErrorCode.EMPTY_DOCUMENT -> "Tài liệu PDF không có trang nào."
    PdfErrorCode.RENDER_FAILED -> "Không thể hiển thị trang PDF."
    PdfErrorCode.SESSION_CLOSED -> "Phiên đọc tài liệu đã đóng."
}

data class PdfPageDimension(
    val pageIndex: Int,
    val widthPt: Int,
    val heightPt: Int
) {
    val aspectRatio: Float
        get() = if (heightPt > 0 && widthPt > 0) widthPt.toFloat() / heightPt.toFloat() else 0.707f
}

data class PdfNormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val isValid: Boolean get() = width > 0.001f && height > 0.001f
}

data class PdfRenderKey(
    val pageIndex: Int,
    val widthBucketPx: Int,
    val rotationDegrees: Int = 0
)

data class PdfSessionConfig(
    val maxCacheBytes: Long = defaultCacheBytes(),
    val maxRenderDimensionPx: Int = 2800,
    val maxRenderPixels: Int = 10_000_000,
    val widthBucketStepPx: Int = 128
) {
    companion object {
        fun defaultCacheBytes(
            maxHeapBytes: Long = Runtime.getRuntime().maxMemory(),
            fraction: Int = 8,
            minBytes: Long = 16L * 1024 * 1024,
            maxBytes: Long = 64L * 1024 * 1024
        ): Long = (maxHeapBytes / fraction).coerceIn(minBytes, maxBytes)

        fun thumbnailPreset(): PdfSessionConfig = PdfSessionConfig(
            maxCacheBytes = defaultCacheBytes(
                fraction = 16,
                minBytes = 12L * 1024 * 1024,
                maxBytes = 24L * 1024 * 1024
            ),
            maxRenderDimensionPx = 600,
            maxRenderPixels = 1_000_000,
            widthBucketStepPx = 64
        )
    }
}

class PdfDocumentSession private constructor(
    private var pfd: ParcelFileDescriptor?,
    private var renderer: PdfRenderer?,
    private val config: PdfSessionConfig,
    private val ownedFile: File?,
    private val deleteFileOnClose: Boolean,
    initialPageCount: Int,
    page0Dimension: PdfPageDimension
) : Closeable {

    val sessionId: Long = sessionIdGenerator.incrementAndGet()
    val pageCount: Int = initialPageCount
    val defaultAspectRatio: Float = page0Dimension.aspectRatio

    @Volatile
    var isClosed: Boolean = false
        private set

    // shortcut: single Mutex serializes PdfRenderer (no priority queue), upgrade to priority scheduler if fast-scroll thumbnail queues stall main page renders
    private val mutex = Mutex()
    private val dimensions = ConcurrentHashMap<Int, PdfPageDimension>().apply {
        put(0, page0Dimension)
    }

    private val maxCacheKb = (config.maxCacheBytes / 1024L).coerceAtLeast(1024L).toInt()
    private val cache = object : LruCache<PdfRenderKey, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: PdfRenderKey, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
        // Never recycle evicted bitmaps: Compose RenderThread may still draw the previous frame.
    }

    @Volatile
    private var prefetchJob: Job? = null

    fun bucketWidth(targetWidthPx: Int): Int = bucketWidth(targetWidthPx, config)

    fun getCachedPage(
        pageIndex: Int,
        targetWidthPx: Int,
        allowLowerResFallback: Boolean = false,
        rotationDegrees: Int = 0
    ): Bitmap? {
        if (isClosed || pageIndex !in 0 until pageCount) return null
        val normRot = normalizeRotation(rotationDegrees)
        val targetBucket = bucketWidth(targetWidthPx)
        val exact = cache.get(PdfRenderKey(pageIndex, targetBucket, normRot))
        if (exact != null && !exact.isRecycled) return exact

        val snapshot = cache.snapshot()
        var bestHigherKey: PdfRenderKey? = null
        var bestHigherBmp: Bitmap? = null
        var bestLowerKey: PdfRenderKey? = null
        var bestLowerBmp: Bitmap? = null

        for ([key, bmp] in snapshot) {
            if (key.pageIndex != pageIndex || key.rotationDegrees != normRot || bmp.isRecycled) continue
            if (key.widthBucketPx >= targetBucket) {
                if (bestHigherKey == null || key.widthBucketPx < bestHigherKey.widthBucketPx) {
                    bestHigherKey = key
                    bestHigherBmp = bmp
                }
            } else if (allowLowerResFallback) {
                if (bestLowerKey == null || key.widthBucketPx > bestLowerKey.widthBucketPx) {
                    bestLowerKey = key
                    bestLowerBmp = bmp
                }
            }
        }

        val chosenKey = bestHigherKey ?: bestLowerKey ?: return null
        // Touch via get() to refresh LRU recency on hit.
        return cache.get(chosenKey)?.takeIf { !it.isRecycled } ?: bestHigherBmp ?: bestLowerBmp
    }

    fun getCachedDimension(pageIndex: Int): PdfPageDimension? = dimensions[pageIndex]

    suspend fun getPageDimension(pageIndex: Int): PdfPageDimension? = withContext(Dispatchers.IO) {
        if (isClosed || pageIndex !in 0 until pageCount) return@withContext null
        dimensions[pageIndex]?.let { return@withContext it }

        mutex.withLock {
            coroutineContext.ensureActive()
            if (isClosed) return@withLock null
            dimensions[pageIndex]?.let { return@withLock it }
            val r = renderer ?: return@withLock null
            try {
                r.openPage(pageIndex).use { page ->
                    PdfPageDimension(pageIndex, page.width, page.height).also { dim ->
                        dimensions[pageIndex] = dim
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        rotationDegrees: Int = 0
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed || pageIndex !in 0 until pageCount) return@withContext null
        val normRot = normalizeRotation(rotationDegrees)
        val targetBucket = bucketWidth(targetWidthPx)
        getCachedPage(pageIndex, targetBucket, allowLowerResFallback = false, rotationDegrees = normRot)
            ?.let { return@withContext it }

        mutex.withLock {
            coroutineContext.ensureActive()
            if (isClosed) return@withLock null
            getCachedPage(pageIndex, targetBucket, allowLowerResFallback = false, rotationDegrees = normRot)
                ?.let { return@withLock it }
            val r = renderer ?: return@withLock null
            try {
                r.openPage(pageIndex).use { page ->
                    val pageW = page.width
                    val pageH = page.height
                    dimensions[pageIndex] = PdfPageDimension(pageIndex, pageW, pageH)
                    val isQuarterTurn = normRot == 90 || normRot == 270
                    val effW = if (isQuarterTurn) pageH else pageW
                    val effH = if (isQuarterTurn) pageW else pageH
                    val [outW, outH] = computeRenderSize(effW, effH, targetBucket, config)
                    // PdfRenderer requires ARGB_8888; white base prevents transparent PDFs from appearing dark.
                    val bitmap = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    val matrix = if (normRot == 0) {
                        null
                    } else {
                        buildRotationMatrix(pageW, pageH, normRot).apply {
                            postScale(
                                outW.toFloat() / effW.coerceAtLeast(1).toFloat(),
                                outH.toFloat() / effH.coerceAtLeast(1).toFloat()
                            )
                        }
                    }
                    page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    cache.put(PdfRenderKey(pageIndex, targetBucket, normRot), bitmap)
                    bitmap
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun renderPageRegion(
        pageIndex: Int,
        region: PdfNormalizedRect,
        outputWidthPx: Int,
        outputHeightPx: Int,
        rotationDegrees: Int = 0
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed || pageIndex !in 0 until pageCount) return@withContext null
        val normRot = normalizeRotation(rotationDegrees)
        val clampedLeft = region.left.coerceIn(0f, 1f)
        val clampedTop = region.top.coerceIn(0f, 1f)
        val clampedRight = region.right.coerceIn(0f, 1f)
        val clampedBottom = region.bottom.coerceIn(0f, 1f)
        val clampedRegion = PdfNormalizedRect(clampedLeft, clampedTop, clampedRight, clampedBottom)
        if (!clampedRegion.isValid) return@withContext null

        mutex.withLock {
            coroutineContext.ensureActive()
            if (isClosed) return@withLock null
            val r = renderer ?: return@withLock null
            try {
                r.openPage(pageIndex).use { page ->
                    val pageW = page.width
                    val pageH = page.height
                    dimensions[pageIndex] = PdfPageDimension(pageIndex, pageW, pageH)
                    val isQuarterTurn = normRot == 90 || normRot == 270
                    val effW = (if (isQuarterTurn) pageH else pageW).coerceAtLeast(1)
                    val effH = (if (isQuarterTurn) pageW else pageH).coerceAtLeast(1)
                    val effAspect = effW.toFloat() / effH.toFloat()
                    val [outW, outH] = computeRegionRenderSize(
                        regionWidthRatio = clampedRegion.width,
                        regionHeightRatio = clampedRegion.height,
                        effectivePageAspectRatio = effAspect,
                        requestedMaxWidthPx = outputWidthPx,
                        requestedMaxHeightPx = outputHeightPx
                    )
                    val bitmap = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)

                    val matrix = buildRotationMatrix(pageW, pageH, normRot)
                    val regionLeftPx = clampedRegion.left * effW
                    val regionTopPx = clampedRegion.top * effH
                    val regionWPx = (clampedRegion.width * effW).coerceAtLeast(0.001f)
                    val regionHPx = (clampedRegion.height * effH).coerceAtLeast(0.001f)
                    matrix.postTranslate(-regionLeftPx, -regionTopPx)
                    matrix.postScale(outW.toFloat() / regionWPx, outH.toFloat() / regionHPx)

                    page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    // Do not insert region tiles into the main LRU cache so full-page entries stay warm.
                    bitmap
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun buildRotationMatrix(pageW: Int, pageH: Int, normalizedRotation: Int): Matrix =
        Matrix().apply {
            when (normalizedRotation) {
                90 -> {
                    postRotate(90f)
                    postTranslate(pageH.toFloat(), 0f)
                }
                180 -> {
                    postRotate(180f)
                    postTranslate(pageW.toFloat(), pageH.toFloat())
                }
                270 -> {
                    postRotate(270f)
                    postTranslate(0f, pageW.toFloat())
                }
            }
        }

    suspend fun renderThumbnail(pageIndex: Int, targetWidthPx: Int = 240): Bitmap? =
        renderPage(pageIndex, targetWidthPx)

    fun prefetchPages(
        scope: CoroutineScope,
        centerPage: Int,
        radius: Int = 2,
        targetWidthPx: Int,
        rotationDegrees: Int = 0
    ) {
        if (isClosed || pageCount <= 1) return
        prefetchJob?.cancel()
        val indices = computePrefetchIndices(centerPage, radius, pageCount)
        if (indices.isEmpty()) return
        val normRot = normalizeRotation(rotationDegrees)

        prefetchJob = scope.launch(Dispatchers.IO) {
            val targetBucket = bucketWidth(targetWidthPx)
            for (idx in indices) {
                ensureActive()
                if (isClosed) break
                if (getCachedPage(idx, targetBucket, allowLowerResFallback = false, rotationDegrees = normRot) != null) continue
                yield()
                if (mutex.isLocked) continue
                renderPage(idx, targetBucket, normRot)
            }
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        prefetchJob?.cancel()
        prefetchJob = null
        // Drop references only; avoid recycling bitmaps Compose may still draw for a frame.
        cache.evictAll()
        try {
            renderer?.close()
        } catch (_: Exception) {
        }
        try {
            pfd?.close()
        } catch (_: Exception) {
        }
        renderer = null
        pfd = null
        if (deleteFileOnClose) {
            try {
                ownedFile?.delete()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private val sessionIdGenerator = AtomicLong(0L)

        suspend fun openFromUri(
            context: Context,
            uri: Uri,
            config: PdfSessionConfig = PdfSessionConfig()
        ): Result<PdfDocumentSession> = withContext(Dispatchers.IO) {
            val safManager = SafUriManager(context.applicationContext)
            var directPfd: ParcelFileDescriptor? = null
            try {
                directPfd = safManager.openReadOnlyDescriptor(uri)
                if (directPfd != null) {
                    return@withContext Result.success(
                        buildSession(
                            pfd = directPfd,
                            config = config,
                            ownedFile = null,
                            deleteFileOnClose = false
                        )
                    )
                }
            } catch (e: CancellationException) {
                directPfd?.closeQuietly()
                throw e
            } catch (e: SecurityException) {
                directPfd?.closeQuietly()
                return@withContext Result.failure(
                    PdfLoadException(
                        PdfErrorCode.PASSWORD_PROTECTED,
                        PdfErrorCode.PASSWORD_PROTECTED.toVietnameseMessage(),
                        e
                    )
                )
            } catch (e: PdfLoadException) {
                directPfd?.closeQuietly()
                return@withContext Result.failure(e)
            } catch (_: Exception) {
                // Non-seekable or quirked OEM descriptor (e.g., IOException/IllegalArgumentException); fall back to temp file.
                directPfd?.closeQuietly()
            }

            val tempResult = safManager.copyUriToTempFileSuspend(uri, prefix = "pdf_session_", suffix = ".pdf")
            val tempFile = tempResult.getOrElse { err ->
                return@withContext Result.failure(mapLoadError(err, fromRenderer = false))
            }
            openFromFile(tempFile, config = config, deleteFileOnClose = true)
        }

        suspend fun openFromFile(
            file: File,
            config: PdfSessionConfig = PdfSessionConfig(),
            deleteFileOnClose: Boolean = false
        ): Result<PdfDocumentSession> = withContext(Dispatchers.IO) {
            var pfd: ParcelFileDescriptor? = null
            try {
                if (!file.exists() || !file.canRead()) {
                    throw FileNotFoundException("Cannot read ${file.absolutePath}")
                }
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val session = buildSession(
                    pfd = pfd,
                    config = config,
                    ownedFile = file,
                    deleteFileOnClose = deleteFileOnClose
                )
                Result.success(session)
            } catch (e: CancellationException) {
                pfd?.closeQuietly()
                if (deleteFileOnClose) file.delete()
                throw e
            } catch (e: Exception) {
                pfd?.closeQuietly()
                if (deleteFileOnClose) file.delete()
                Result.failure(mapLoadError(e))
            }
        }

        private fun buildSession(
            pfd: ParcelFileDescriptor,
            config: PdfSessionConfig,
            ownedFile: File?,
            deleteFileOnClose: Boolean
        ): PdfDocumentSession {
            val renderer = PdfRenderer(pfd)
            try {
                val count = renderer.pageCount
                if (count <= 0) {
                    throw PdfLoadException(
                        PdfErrorCode.EMPTY_DOCUMENT,
                        PdfErrorCode.EMPTY_DOCUMENT.toVietnameseMessage()
                    )
                }
                val page0Dim = renderer.openPage(0).use { page ->
                    PdfPageDimension(0, page.width, page.height)
                }
                return PdfDocumentSession(
                    pfd = pfd,
                    renderer = renderer,
                    config = config,
                    ownedFile = ownedFile,
                    deleteFileOnClose = deleteFileOnClose,
                    initialPageCount = count,
                    page0Dimension = page0Dim
                )
            } catch (e: Throwable) {
                try {
                    renderer.close()
                } catch (_: Exception) {
                }
                throw e
            }
        }

        internal fun mapLoadError(err: Throwable, fromRenderer: Boolean = true): PdfLoadException = when (err) {
            is PdfLoadException -> err
            is SecurityException -> {
                val code = if (fromRenderer) PdfErrorCode.PASSWORD_PROTECTED else PdfErrorCode.PERMISSION_DENIED
                PdfLoadException(code, code.toVietnameseMessage(), err)
            }
            is FileNotFoundException -> PdfLoadException(
                PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE,
                PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE.toVietnameseMessage(),
                err
            )
            is IOException -> {
                val code = if (fromRenderer) PdfErrorCode.CORRUPTED_OR_INVALID_PDF else PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE
                PdfLoadException(code, code.toVietnameseMessage(), err)
            }
            else -> {
                val code = if (fromRenderer) PdfErrorCode.CORRUPTED_OR_INVALID_PDF else PdfErrorCode.FILE_NOT_FOUND_OR_UNREADABLE
                PdfLoadException(code, err.message ?: code.toVietnameseMessage(), err)
            }
        }

        private fun ParcelFileDescriptor.closeQuietly() {
            try {
                close()
            } catch (_: Exception) {
            }
        }

        fun normalizeRotation(degrees: Int): Int {
            val mod = ((degrees % 360) + 360) % 360
            return ((mod + 45) / 90 * 90) % 360
        }

        fun effectiveAspectRatio(rawAspectRatio: Float, rotationDegrees: Int): Float {
            val safeRaw = if (!rawAspectRatio.isFinite() || rawAspectRatio <= 0f) 0.707f else rawAspectRatio
            val normRot = normalizeRotation(rotationDegrees)
            return if (normRot == 90 || normRot == 270) 1f / safeRaw else safeRaw
        }

        fun computeRegionRenderSize(
            regionWidthRatio: Float,
            regionHeightRatio: Float,
            effectivePageAspectRatio: Float,
            requestedMaxWidthPx: Int,
            requestedMaxHeightPx: Int,
            maxDimensionPx: Int = 2048,
            maxPixels: Int = 4_000_000
        ): Pair<Int, Int> {
            val safeMaxDim = maxDimensionPx.coerceAtLeast(1)
            val safeMaxPixels = maxPixels.coerceAtLeast(1).toDouble()
            val safeReqW = requestedMaxWidthPx.coerceIn(1, safeMaxDim).toDouble()
            val safeReqH = requestedMaxHeightPx.coerceIn(1, safeMaxDim).toDouble()
            val safeEffAspect = if (!effectivePageAspectRatio.isFinite() || effectivePageAspectRatio <= 0f) {
                0.707
            } else {
                effectivePageAspectRatio.toDouble()
            }
            val safeRegW = regionWidthRatio.coerceAtLeast(0.001f).toDouble()
            val safeRegH = regionHeightRatio.coerceAtLeast(0.001f).toDouble()
            val regionAspect = (safeRegW * safeEffAspect) / safeRegH

            var outW: Double
            var outH: Double
            if (safeReqW / safeReqH > regionAspect) {
                outH = safeReqH
                outW = outH * regionAspect
            } else {
                outW = safeReqW
                outH = outW / regionAspect
            }

            val longest = maxOf(outW, outH)
            if (longest > safeMaxDim) {
                val scale = safeMaxDim / longest
                outW *= scale
                outH *= scale
            }

            val pixels = outW * outH
            if (pixels > safeMaxPixels) {
                val scale = sqrt(safeMaxPixels / pixels)
                outW *= scale
                outH *= scale
            }

            return outW.roundToInt().coerceAtLeast(1) to outH.roundToInt().coerceAtLeast(1)
        }

        fun bucketWidth(targetWidthPx: Int, config: PdfSessionConfig): Int {
            val step = config.widthBucketStepPx.coerceAtLeast(1)
            val maxDim = config.maxRenderDimensionPx.coerceAtLeast(100)
            val clamped = targetWidthPx.coerceIn(100, maxDim)
            val rounded = ceil(clamped.toDouble() / step.toDouble()).toInt() * step
            return rounded.coerceIn(100, maxDim)
        }

        fun computeRenderSize(
            srcWidth: Int,
            srcHeight: Int,
            targetWidthPx: Int,
            config: PdfSessionConfig
        ): Pair<Int, Int> {
            val safeSrcW = srcWidth.coerceAtLeast(1)
            val safeSrcH = srcHeight.coerceAtLeast(1)
            val maxDim = config.maxRenderDimensionPx.coerceAtLeast(1)
            val maxPixels = config.maxRenderPixels.coerceAtLeast(1).toDouble()

            val targetW = targetWidthPx.coerceIn(1, maxDim)
            var scale = targetW.toDouble() / safeSrcW.toDouble()

            val longestEdge = maxOf(safeSrcW, safeSrcH).toDouble()
            if (longestEdge * scale > maxDim) {
                scale = maxDim.toDouble() / longestEdge
            }

            var outW = (safeSrcW * scale).roundToInt().coerceAtLeast(1)
            var outH = (safeSrcH * scale).roundToInt().coerceAtLeast(1)

            val pixels = outW.toDouble() * outH.toDouble()
            if (pixels > maxPixels) {
                val pixelScale = sqrt(maxPixels / pixels)
                outW = (outW * pixelScale).roundToInt().coerceAtLeast(1)
                outH = (outH * pixelScale).roundToInt().coerceAtLeast(1)
            }

            return outW to outH
        }

        fun computePrefetchIndices(
            centerPage: Int,
            radius: Int,
            pageCount: Int
        ): List<Int> {
            if (pageCount <= 1 || radius <= 0) return emptyList()
            val result = ArrayList<Int>(radius * 2)
            for (offset in 1..radius) {
                val next = centerPage + offset
                if (next in 0 until pageCount) result.add(next)
                val prev = centerPage - offset
                if (prev in 0 until pageCount) result.add(prev)
            }
            return result
        }
    }
}
