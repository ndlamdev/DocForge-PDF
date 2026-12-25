package website.lamnd.docforgepdf.core.pdf.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import kotlin.math.roundToInt

/** Keeps a single PdfRenderer open per editing session with LRU caches for pages and thumbnails. */
class PdfPageRenderer(private val pdfFile: File) : Closeable {

    private val mutex = Mutex()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var isClosed = false

    private val pageCache = LruCache<Int, Bitmap>(5)
    private val pageRenderWidths = mutableMapOf<Int, Int>()
    private val thumbCache = LruCache<Int, Bitmap>(48)

    var pageCount: Int = 0
        private set

    var metadata: List<PageMetadata> = emptyList()
        private set

    suspend fun open(): Result<List<PageMetadata>> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(descriptor)
                pfd = descriptor
                renderer = pdfRenderer
                pageCount = pdfRenderer.pageCount

                // Read true CropBox & /Rotate from PDFBox so visual aspect ratios and exporter match.
                val metaList = loadMetadataWithPdfBox(pdfRenderer)
                metadata = metaList
                metaList
            }.onFailure {
                closeLocked()
            }
        }
    }

    private fun loadMetadataWithPdfBox(pdfRenderer: PdfRenderer): List<PageMetadata> {
        return try {
            PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                (0 until doc.numberOfPages).map { idx ->
                    val page = doc.getPage(idx)
                    val crop = page.cropBox ?: page.mediaBox
                    val rot = ((page.rotation % 360) + 360) % 360
                    val tr = PdfCoordinateMapper.computeVisualToPdfTransform(
                        crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height, rot
                    )
                    PageMetadata(
                        pageIndex = idx,
                        visualWidthPt = tr.visualWidth,
                        visualHeightPt = tr.visualHeight,
                        rotation = rot
                    )
                }
            }
        } catch (_: Exception) {
            (0 until pdfRenderer.pageCount).map { idx ->
                pdfRenderer.openPage(idx).use { page ->
                    PageMetadata(
                        pageIndex = idx,
                        visualWidthPt = page.width.toFloat(),
                        visualHeightPt = page.height.toFloat(),
                        rotation = 0
                    )
                }
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int = 1800): Bitmap? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (isClosed) return@withLock null
                val r = renderer ?: return@withLock null
                if (pageIndex !in 0 until pageCount) return@withLock null

                val cached = pageCache.get(pageIndex)
                val cachedW = pageRenderWidths[pageIndex] ?: 0
                if (cached != null && !cached.isRecycled && cachedW >= targetWidthPx - 120) {
                    return@withLock cached
                }

                renderPageLocked(r, pageIndex, targetWidthPx)?.also { bmp ->
                    pageCache.put(pageIndex, bmp)
                    pageRenderWidths[pageIndex] = bmp.width
                }
            }
        }

    suspend fun renderThumbnail(pageIndex: Int, targetWidthPx: Int = 200): Bitmap? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (isClosed) return@withLock null
                val r = renderer ?: return@withLock null
                if (pageIndex !in 0 until pageCount) return@withLock null

                thumbCache.get(pageIndex)?.takeIf { !it.isRecycled }?.let { return@withLock it }
                renderPageLocked(r, pageIndex, targetWidthPx)?.also { bmp ->
                    thumbCache.put(pageIndex, bmp)
                }
            }
        }

    private fun renderPageLocked(r: PdfRenderer, pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return try {
            r.openPage(pageIndex).use { page ->
                val srcW = page.width.coerceAtLeast(1)
                val srcH = page.height.coerceAtLeast(1)
                val maxDim = targetWidthPx.coerceIn(100, 3000)
                val scale = if (srcW >= srcH) {
                    maxDim.toFloat() / srcW
                } else {
                    (maxDim.toFloat() / srcW).coerceAtMost(3000f / srcH)
                }
                val outW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val outH = (srcH * scale).roundToInt().coerceAtLeast(1)

                val bitmap = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                // White base prevents transparent PDF pages from appearing dark on canvas.
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun close() {
        closeLocked()
    }

    private fun closeLocked() {
        if (isClosed) return
        isClosed = true
        // Drop references only; avoid recycling bitmaps Compose may still draw for one frame.
        pageCache.evictAll()
        pageRenderWidths.clear()
        thumbCache.evictAll()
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
    }
}
