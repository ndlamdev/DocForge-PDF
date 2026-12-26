package website.lamnd.docforgepdf.core.pdf.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.utils.helper.FileHelper
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Exports annotated PDFs in VECTOR_OVERLAY (default) or FLATTENED_SECURE mode with WYSIWYG parity. */
object PdfAnnotationExporter {

    private class FontSet(
        val regular: PDType0Font,
        val bold: PDType0Font,
        val italic: PDType0Font,
        val boldItalic: PDType0Font
    ) {
        fun pick(isBold: Boolean, isItalic: Boolean): PDType0Font = when {
            isBold && isItalic -> boldItalic
            isBold -> bold
            isItalic -> italic
            else -> regular
        }
    }

    suspend fun export(
        context: Context,
        sourceFile: File,
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        config: ExportConfig,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        val sanitizedBase = config.outputFileName
            .removeSuffix(".pdf")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "DocForge_Edited_${System.currentTimeMillis()}" }

        val outDir = FileHelper.getDocForgeOutputDir()
        val finalFile = File(outDir, "$sanitizedBase.pdf")
        val tmpFile = File(outDir, "$sanitizedBase.${System.currentTimeMillis()}.tmp")

        try {
            when (config.mode) {
                ExportMode.VECTOR_OVERLAY -> exportVectorOverlay(context, sourceFile, tmpFile, annotationsByPage, onProgress)
                ExportMode.FLATTENED_SECURE -> exportFlattened(context, sourceFile, tmpFile, annotationsByPage, config.flattenDpi, onProgress)
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            Result.success(finalFile)
        } catch (_: InvalidPasswordException) {
            tmpFile.delete()
            Result.failure(Exception("Tệp PDF được bảo vệ bằng mật khẩu, không thể chỉnh sửa."))
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(Exception(e.message ?: "Không thể xuất tệp PDF."))
        }
    }

    private fun exportVectorOverlay(
        context: Context,
        sourceFile: File,
        tmpFile: File,
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        onProgress: (Int, Int) -> Unit
    ) {
        PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val needsFonts = annotationsByPage.values.flatten().any {
                it is PdfAnnotation.Text || it is PdfAnnotation.Stamp
            }
            val fonts = if (needsFonts) loadFontSet(context, doc) else null
            val imageCache = mutableMapOf<String, Bitmap>()
            val total = doc.numberOfPages

            try {
                for (pageIndex in 0 until total) {
                    onProgress(pageIndex + 1, total)
                    val pageAnns = annotationsByPage[pageIndex]
                    if (pageAnns.isNullOrEmpty()) continue

                    val page = doc.getPage(pageIndex)
                    val crop = page.cropBox ?: page.mediaBox
                    val transform = PdfCoordinateMapper.computeVisualToPdfTransform(
                        crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height, page.rotation
                    )
                    val vw = transform.visualWidth
                    val vh = transform.visualHeight
                    val mv = transform.matrixValues

                    // resetContext=true isolates any unclosed CTM from source page content streams.
                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        cs.saveGraphicsState()
                        cs.transform(Matrix(mv[0], mv[1], mv[2], mv[3], mv[4], mv[5]))
                        cs.addRect(0f, 0f, vw, vh)
                        cs.clip()

                        for (ann in pageAnns) {
                            writeAnnotation(doc, cs, vw, vh, ann, fonts, context, imageCache)
                        }
                        cs.restoreGraphicsState()
                    }
                }
                doc.save(tmpFile)
            } finally {
                imageCache.values.forEach { if (!it.isRecycled) it.recycle() }
                imageCache.clear()
            }
        }
    }

    private fun loadFontSet(context: Context, doc: PDDocument): FontSet {
        val assets = context.applicationContext.assets
        fun load(name: String): PDType0Font = assets.open("fonts/$name").use { stream ->
            PDType0Font.load(doc, stream, true)
        }
        return FontSet(
            regular = load("NotoSans-Regular.ttf"),
            bold = load("NotoSans-Bold.ttf"),
            italic = load("NotoSans-Italic.ttf"),
            boldItalic = load("NotoSans-BoldItalic.ttf")
        )
    }

    private fun applyGraphicsState(
        cs: PDPageContentStream,
        opacity: Float,
        isHighlighter: Boolean = false
    ) {
        val alpha = opacity.coerceIn(0f, 1f)
        if (alpha < 0.999f || isHighlighter) {
            val gs = PDExtendedGraphicsState().apply {
                strokingAlphaConstant = alpha
                nonStrokingAlphaConstant = alpha
                blendMode = if (isHighlighter) BlendMode.MULTIPLY else BlendMode.NORMAL
            }
            cs.setGraphicsStateParameters(gs)
        }
    }

    private fun setStrokeColor(cs: PDPageContentStream, argb: Int) {
        cs.setStrokingColor(Color.red(argb) / 255f, Color.green(argb) / 255f, Color.blue(argb) / 255f)
    }

    private fun setFillColor(cs: PDPageContentStream, argb: Int) {
        cs.setNonStrokingColor(Color.red(argb) / 255f, Color.green(argb) / 255f, Color.blue(argb) / 255f)
    }

    private fun setDash(cs: PDPageContentStream, style: StrokeStyle, widthPt: Float) {
        val w = max(widthPt, 1f)
        when (style) {
            StrokeStyle.SOLID -> cs.setLineDashPattern(floatArrayOf(), 0f)
            StrokeStyle.DASHED -> cs.setLineDashPattern(floatArrayOf(w * 4f, w * 2.4f), 0f)
            StrokeStyle.DOTTED -> cs.setLineDashPattern(floatArrayOf(0.5f, w * 2.2f), 0f)
        }
    }

    private fun writeAnnotation(
        doc: PDDocument,
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation,
        fonts: FontSet?,
        context: Context,
        imageCache: MutableMap<String, Bitmap>
    ) {
        val box = AnnotationGeometry.boundingBox(ann)
        val [cx, cy] = PdfCoordinateMapper.normalizedToVisualPdf(box.center, vw, vh)

        cs.saveGraphicsState()
        if (abs(ann.rotationDegrees) >= 0.01f) {
            // PDF visual Y-up CW rotation is negative radians (opposite of Android Canvas Y-down).
            cs.transform(Matrix.getTranslateInstance(cx, cy))
            cs.transform(Matrix.getRotateInstance(Math.toRadians(-ann.rotationDegrees.toDouble()), 0f, 0f))
            cs.transform(Matrix.getTranslateInstance(-cx, -cy))
        }

        when (ann) {
            is PdfAnnotation.Freehand -> writeFreehand(cs, vw, vh, ann)
            is PdfAnnotation.Shape -> writeShape(cs, vw, vh, ann)
            is PdfAnnotation.Text -> writeText(doc, cs, vw, vh, ann, fonts, context)
            is PdfAnnotation.Redaction -> writeRedaction(cs, vw, vh, ann)
            is PdfAnnotation.Signature -> writeSignature(cs, vw, vh, ann)
            is PdfAnnotation.Stamp -> writeStamp(doc, cs, vw, vh, ann, fonts, context)
            is PdfAnnotation.ImageOverlay -> writeImage(doc, cs, vw, vh, ann, imageCache)
        }
        cs.restoreGraphicsState()
    }

    private fun drawSmoothQuadraticStroke(
        cs: PDPageContentStream,
        points: List<Pair<Float, Float>>
    ) {
        if (points.size < 2) return
        cs.moveTo(points[0].first, points[0].second)
        if (points.size == 2) {
            cs.lineTo(points[1].first, points[1].second)
            cs.stroke()
            return
        }
        var curX = points[0].first
        var curY = points[0].second
        for (i in 1 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            val midX = (p1.first + p2.first) * 0.5f
            val midY = (p1.second + p2.second) * 0.5f
            // Exact degree elevation from quadratic Bezier (cur, p1, mid) to cubic Bezier.
            val c1x = curX + (2f / 3f) * (p1.first - curX)
            val c1y = curY + (2f / 3f) * (p1.second - curY)
            val c2x = midX + (2f / 3f) * (p1.first - midX)
            val c2y = midY + (2f / 3f) * (p1.second - midY)
            cs.curveTo(c1x, c1y, c2x, c2y, midX, midY)
            curX = midX
            curY = midY
        }
        cs.lineTo(points.last().first, points.last().second)
        cs.stroke()
    }

    private fun writeFreehand(
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation.Freehand
    ) {
        if (ann.points.isEmpty()) return
        val combinedAlpha = (Color.alpha(ann.colorArgb) / 255f) * ann.opacity
        applyGraphicsState(cs, combinedAlpha, ann.isHighlighter)
        val w = max(0.5f, ann.strokeWidthRatio * vw)
        cs.setLineWidth(w)
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)
        setStrokeColor(cs, ann.colorArgb)
        setDash(cs, ann.strokeStyle, w)

        if (ann.points.size == 1) {
            setFillColor(cs, ann.colorArgb)
            val [px, py] = PdfCoordinateMapper.normalizedToVisualPdf(ann.points[0], vw, vh)
            val r = w * 0.5f
            val [start, segs] = AnnotationGeometry.computeOvalCubicSegments(px - r, py - r, px + r, py + r)
            cs.moveTo(start.first, start.second)
            segs.forEach { cs.curveTo(it.c1x, it.c1y, it.c2x, it.c2y, it.ex, it.ey) }
            cs.fill()
            return
        }

        if (ann.straightLine) {
            val [sx, sy] = PdfCoordinateMapper.normalizedToVisualPdf(ann.points.first(), vw, vh)
            val [ex, ey] = PdfCoordinateMapper.normalizedToVisualPdf(ann.points.last(), vw, vh)
            cs.moveTo(sx, sy)
            cs.lineTo(ex, ey)
            cs.stroke()
            return
        }

        val pts = ann.points.map { PdfCoordinateMapper.normalizedToVisualPdf(it, vw, vh) }
        drawSmoothQuadraticStroke(cs, pts)
    }

    private fun addRoundedRectPath(
        cs: PDPageContentStream,
        left: Float,
        bottom: Float,
        width: Float,
        height: Float,
        radius: Float
    ) {
        val r = min(radius, min(width, height) * 0.5f).coerceAtLeast(0f)
        if (r <= 0.1f) {
            cs.addRect(left, bottom, width, height)
            return
        }
        val k = r * AnnotationGeometry.OVAL_KAPPA
        val right = left + width
        val top = bottom + height
        cs.moveTo(left + r, bottom)
        cs.lineTo(right - r, bottom)
        cs.curveTo(right - r + k, bottom, right, bottom + r - k, right, bottom + r)
        cs.lineTo(right, top - r)
        cs.curveTo(right, top - r + k, right - r + k, top, right - r, top)
        cs.lineTo(left + r, top)
        cs.curveTo(left + r - k, top, left, top - r + k, left, top - r)
        cs.lineTo(left, bottom + r)
        cs.curveTo(left, bottom + r - k, left + r - k, bottom, left + r, bottom)
        cs.closePath()
    }

    private fun writeShape(
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation.Shape
    ) {
        val [sx, sy] = PdfCoordinateMapper.normalizedToVisualPdf(ann.start, vw, vh)
        val [ex, ey] = PdfCoordinateMapper.normalizedToVisualPdf(ann.end, vw, vh)
        val left = min(sx, ex)
        val bottom = min(sy, ey)
        val right = max(sx, ex)
        val top = max(sy, ey)
        val rw = right - left
        val rh = top - bottom
        val w = max(0.5f, ann.strokeWidthRatio * vw)

        applyGraphicsState(cs, ann.opacity)
        cs.setLineWidth(w)
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)
        setStrokeColor(cs, ann.strokeColorArgb)
        setDash(cs, ann.strokeStyle, w)

        val hasFill = ann.fillColorArgb != null
        if (hasFill) {
            setFillColor(cs, ann.fillColorArgb)
        }

        when (ann.shapeType) {
            ShapeType.LINE -> {
                cs.moveTo(sx, sy)
                cs.lineTo(ex, ey)
                cs.stroke()
            }

            ShapeType.ARROW, ShapeType.DOUBLE_ARROW -> {
                val len = hypot(ex - sx, ey - sy)
                val headLen = min(max(w * 3.8f, min(vw, vh) * 0.025f), len * 0.42f)
                cs.moveTo(sx, sy)
                cs.lineTo(ex, ey)
                cs.stroke()
                if (headLen > 0.5f) {
                    cs.setLineDashPattern(floatArrayOf(), 0f)
                    val [l1, r1] = AnnotationGeometry.computeArrowWings(sx, sy, ex, ey, headLen)
                    cs.moveTo(ex, ey)
                    cs.lineTo(l1.first, l1.second)
                    cs.moveTo(ex, ey)
                    cs.lineTo(r1.first, r1.second)
                    if (ann.shapeType == ShapeType.DOUBLE_ARROW) {
                        val [l2, r2] = AnnotationGeometry.computeArrowWings(ex, ey, sx, sy, headLen)
                        cs.moveTo(sx, sy)
                        cs.lineTo(l2.first, l2.second)
                        cs.moveTo(sx, sy)
                        cs.lineTo(r2.first, r2.second)
                    }
                    cs.stroke()
                }
            }

            ShapeType.RECTANGLE -> {
                cs.addRect(left, bottom, rw, rh)
                if (hasFill) cs.fillAndStroke() else cs.stroke()
            }

            ShapeType.ROUNDED_RECT -> {
                addRoundedRectPath(cs, left, bottom, rw, rh, min(rw, rh) * 0.18f)
                if (hasFill) cs.fillAndStroke() else cs.stroke()
            }

            ShapeType.OVAL -> {
                val [start, segs] = AnnotationGeometry.computeOvalCubicSegments(left, bottom, right, top)
                cs.moveTo(start.first, start.second)
                segs.forEach { cs.curveTo(it.c1x, it.c1y, it.c2x, it.c2y, it.ex, it.ey) }
                cs.closePath()
                if (hasFill) cs.fillAndStroke() else cs.stroke()
            }

            ShapeType.TRIANGLE -> {
                cs.moveTo((left + right) * 0.5f, top)
                cs.lineTo(right, bottom)
                cs.lineTo(left, bottom)
                cs.closePath()
                if (hasFill) cs.fillAndStroke() else cs.stroke()
            }

            ShapeType.CHECK -> {
                cs.moveTo(left + rw * 0.15f, top - rh * 0.55f)
                cs.lineTo(left + rw * 0.42f, top - rh * 0.82f)
                cs.lineTo(left + rw * 0.88f, top - rh * 0.20f)
                cs.stroke()
            }

            ShapeType.CROSS -> {
                cs.moveTo(left + rw * 0.15f, top - rh * 0.15f)
                cs.lineTo(left + rw * 0.85f, top - rh * 0.85f)
                cs.moveTo(left + rw * 0.85f, top - rh * 0.15f)
                cs.lineTo(left + rw * 0.15f, top - rh * 0.85f)
                cs.stroke()
            }
        }
    }

    private fun canEncode(font: PDType0Font, text: String): Boolean = try {
        text.split('\n').forEach { line ->
            if (line.isNotEmpty()) font.encode(line)
        }
        true
    } catch (_: Exception) {
        false
    }

    private fun wrapText(font: PDType0Font, text: String, fontSizePt: Float, maxWidthPt: Float): List<String> {
        val result = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            if (paragraph.isEmpty()) {
                result.add("")
                continue
            }
            val words = paragraph.split(' ')
            var line = ""
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                val w = font.getStringWidth(candidate) / 1000f * fontSizePt
                if (w <= maxWidthPt || line.isEmpty()) {
                    line = candidate
                } else {
                    result.add(line)
                    line = word
                }
            }
            if (line.isNotEmpty()) result.add(line)
        }
        return result
    }

    private fun writeText(
        doc: PDDocument,
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation.Text,
        fonts: FontSet?,
        context: Context
    ) {
        val font = fonts?.pick(ann.isBold, ann.isItalic)
        val left = ann.bounds.left * vw
        val top = (1f - ann.bounds.top) * vh
        val bw = max(12f, ann.bounds.width * vw)
        val bh = max(12f, ann.bounds.height * vh)
        val bottom = top - bh

        if (font == null || !canEncode(font, ann.text)) {
            // Fallback PNG keeps emoji/non-TTF glyphs 100% WYSIWYG without crashing PDFBox.
            val bmp = SharedCanvasRenderer.renderAnnotationFallbackBitmap(ann, vw, vh, context, scale = 3f)
            try {
                applyGraphicsState(cs, ann.opacity)
                val pdImg = LosslessFactory.createFromImage(doc, bmp)
                cs.drawImage(pdImg, left, bottom, bw, bh)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
            return
        }

        val pad = max(2f, vw * 0.008f)
        applyGraphicsState(cs, ann.opacity)

        ann.backgroundColorArgb?.let { bg ->
            setFillColor(cs, bg)
            addRoundedRectPath(cs, left, bottom, bw, bh, max(2f, vw * 0.006f))
            cs.fill()
        }

        val fontSizePt = max(5f, ann.fontSizeRatio * vw)
        val innerW = max(8f, bw - pad * 2f)
        val lines = wrapText(font, ann.text, fontSizePt, innerW)
        val ascent = (font.fontDescriptor?.ascent ?: 800f) / 1000f * fontSizePt
        val descent = abs((font.fontDescriptor?.descent ?: -200f) / 1000f * fontSizePt)
        val lineHeight = (ascent + descent) * 1.18f

        setFillColor(cs, ann.colorArgb)
        cs.setFont(font, fontSizePt)
        for ([i, line] in lines.withIndex()) {
            if (line.isEmpty()) continue
            val lineW = font.getStringWidth(line) / 1000f * fontSizePt
            val tx = when (ann.align) {
                TextAlignMode.LEFT -> left + pad
                TextAlignMode.CENTER -> left + pad + (innerW - lineW) * 0.5f
                TextAlignMode.RIGHT -> left + pad + (innerW - lineW)
            }
            val ty = top - pad * 0.6f - ascent - i * lineHeight
            cs.beginText()
            cs.newLineAtOffset(tx, ty)
            cs.showText(line)
            cs.endText()
        }
    }

    private fun writeRedaction(
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation.Redaction
    ) {
        val left = ann.rect.left * vw
        val bottom = (1f - ann.rect.bottom) * vh
        val rw = ann.rect.width * vw
        val rh = ann.rect.height * vh
        setFillColor(cs, ann.colorArgb)
        cs.addRect(left, bottom, rw, rh)
        cs.fill()
    }

    private fun writeSignature(
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation.Signature
    ) {
        val left = ann.bounds.left * vw
        val top = (1f - ann.bounds.top) * vh
        val bw = max(1f, ann.bounds.width * vw)
        val bh = max(1f, ann.bounds.height * vh)
        val w = max(0.8f, ann.strokeWidthRatio * vw)

        applyGraphicsState(cs, ann.opacity)
        cs.setLineWidth(w)
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)
        setStrokeColor(cs, ann.colorArgb)
        setDash(cs, StrokeStyle.SOLID, w)

        for (stroke in ann.strokes) {
            if (stroke.isEmpty()) continue
            if (stroke.size == 1) {
                setFillColor(cs, ann.colorArgb)
                val px = left + stroke[0].x * bw
                val py = top - stroke[0].y * bh
                val r = w * 0.5f
                val [start, segs] = AnnotationGeometry.computeOvalCubicSegments(px - r, py - r, px + r, py + r)
                cs.moveTo(start.first, start.second)
                segs.forEach { cs.curveTo(it.c1x, it.c1y, it.c2x, it.c2y, it.ex, it.ey) }
                cs.fill()
            } else {
                val pts = stroke.map { (left + it.x * bw) to (top - it.y * bh) }
                drawSmoothQuadraticStroke(cs, pts)
            }
        }
    }

    private fun writeStamp(
        doc: PDDocument,
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation.Stamp,
        fonts: FontSet?,
        context: Context
    ) {
        val boldFont = fonts?.bold
        val regularFont = fonts?.regular
        val left = ann.bounds.left * vw
        val bottom = (1f - ann.bounds.bottom) * vh
        val bw = max(10f, ann.bounds.width * vw)
        val bh = max(10f, ann.bounds.height * vh)

        val encodable = boldFont != null && regularFont != null &&
            canEncode(boldFont, ann.label) &&
            (ann.subLabel.isNullOrBlank() || canEncode(regularFont, ann.subLabel))

        if (!encodable) {
            val bmp = SharedCanvasRenderer.renderAnnotationFallbackBitmap(ann, vw, vh, context, scale = 3f)
            try {
                applyGraphicsState(cs, ann.opacity)
                val pdImg = LosslessFactory.createFromImage(doc, bmp)
                cs.drawImage(pdImg, left, bottom, bw, bh)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
            return
        }

        applyGraphicsState(cs, ann.opacity)
        setStrokeColor(cs, ann.colorArgb)
        setFillColor(cs, ann.colorArgb)

        val borderW = max(1f, bh * 0.055f)
        val radius = min(bw, bh) * 0.14f
        cs.setLineWidth(borderW)
        addRoundedRectPath(cs, left, bottom, bw, bh, radius)
        cs.stroke()

        val inset = borderW * 1.9f
        cs.setLineWidth(max(0.6f, borderW * 0.45f))
        addRoundedRectPath(cs, left + inset, bottom + inset, bw - inset * 2f, bh - inset * 2f, max(0.5f, radius * 0.65f))
        cs.stroke()

        val maxTextW = (bw - inset * 3.2f).coerceAtLeast(8f)
        var labelSize = bh * if (ann.subLabel.isNullOrBlank()) 0.44f else 0.34f
        var labelW = boldFont.getStringWidth(ann.label) / 1000f * labelSize
        if (labelW > maxTextW) {
            labelSize *= (maxTextW / labelW)
            labelW = maxTextW
        }

        val cx = left + bw * 0.5f
        val top = bottom + bh
        val labelY = if (ann.subLabel.isNullOrBlank()) {
            bottom + bh * 0.5f - labelSize * 0.32f
        } else {
            top - bh * 0.42f - labelSize * 0.32f
        }

        cs.setFont(boldFont, labelSize)
        cs.beginText()
        cs.newLineAtOffset(cx - labelW * 0.5f, labelY)
        cs.showText(ann.label)
        cs.endText()

        if (!ann.subLabel.isNullOrBlank()) {
            var subSize = bh * 0.19f
            var subW = regularFont.getStringWidth(ann.subLabel) / 1000f * subSize
            if (subW > maxTextW) {
                subSize *= (maxTextW / subW)
                subW = maxTextW
            }
            val subY = top - bh * 0.72f - subSize * 0.32f
            cs.setFont(regularFont, subSize)
            cs.beginText()
            cs.newLineAtOffset(cx - subW * 0.5f, subY)
            cs.showText(ann.subLabel)
            cs.endText()
        }
    }

    private fun writeImage(
        doc: PDDocument,
        cs: PDPageContentStream,
        vw: Float,
        vh: Float,
        ann: PdfAnnotation.ImageOverlay,
        cache: MutableMap<String, Bitmap>
    ) {
        val bmp = cache.getOrPut(ann.imagePath) {
            BitmapFactory.decodeFile(ann.imagePath) ?: return
        }
        applyGraphicsState(cs, ann.opacity)
        val pdImg = if (bmp.hasAlpha()) {
            LosslessFactory.createFromImage(doc, bmp)
        } else {
            JPEGFactory.createFromImage(doc, bmp, 0.9f)
        }
        val left = ann.bounds.left * vw
        val bottom = (1f - ann.bounds.bottom) * vh
        cs.drawImage(pdImg, left, bottom, ann.bounds.width * vw, ann.bounds.height * vh)
    }

    private fun exportFlattened(
        context: Context,
        sourceFile: File,
        tmpFile: File,
        annotationsByPage: Map<Int, List<PdfAnnotation>>,
        dpi: Int,
        onProgress: (Int, Int) -> Unit
    ) {
        val safeDpi = dpi.coerceIn(120, 300)
        val directImages = mutableMapOf<String, Bitmap>()
        val resolver: (String) -> Bitmap? = { path ->
            directImages[path] ?: BitmapFactory.decodeFile(path)?.also { directImages[path] = it }
        }

        try {
            ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    PDDocument().use { outDoc ->
                        val count = renderer.pageCount
                        for (pageIndex in 0 until count) {
                            onProgress(pageIndex + 1, count)
                            renderer.openPage(pageIndex).use { page ->
                                val vwPt = page.width.toFloat()
                                val vhPt = page.height.toFloat()
                                val rawScale = safeDpi / 72f
                                val maxDim = 3200f
                                val scale = min(rawScale, min(maxDim / max(1f, vwPt), maxDim / max(1f, vhPt)))
                                val outW = (vwPt * scale).roundToInt().coerceAtLeast(1)
                                val outH = (vhPt * scale).roundToInt().coerceAtLeast(1)

                                val bmp = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                try {
                                    bmp.eraseColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                    val pageAnns = annotationsByPage[pageIndex]
                                    if (!pageAnns.isNullOrEmpty()) {
                                        SharedCanvasRenderer.drawPageAnnotations(
                                            Canvas(bmp),
                                            outW.toFloat(),
                                            outH.toFloat(),
                                            pageAnns,
                                            context,
                                            resolver
                                        )
                                    }

                                    val newPage = PDPage(PDRectangle(vwPt, vhPt))
                                    outDoc.addPage(newPage)
                                    val pdImg = JPEGFactory.createFromImage(outDoc, bmp, 0.92f)
                                    PDPageContentStream(outDoc, newPage).use { cs ->
                                        cs.drawImage(pdImg, 0f, 0f, vwPt, vhPt)
                                    }
                                } finally {
                                    bmp.recycle()
                                }
                            }
                        }
                        outDoc.save(tmpFile)
                    }
                }
            }
        } finally {
            directImages.values.forEach { if (!it.isRecycled) it.recycle() }
            directImages.clear()
        }
    }
}
