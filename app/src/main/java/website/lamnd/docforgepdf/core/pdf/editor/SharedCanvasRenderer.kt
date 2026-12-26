package website.lamnd.docforgepdf.core.pdf.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.createBitmap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation

/**
 * Shared Skia Canvas renderer used for live preview, FLATTENED_SECURE export,
 * and emoji/missing-glyph fallback bitmaps in VECTOR_OVERLAY export.
 */
object SharedCanvasRenderer {

    @Volatile
    private var fontRegular: Typeface? = null
    @Volatile
    private var fontBold: Typeface? = null
    @Volatile
    private var fontItalic: Typeface? = null
    @Volatile
    private var fontBoldItalic: Typeface? = null

    fun getTypeface(context: Context, isBold: Boolean, isItalic: Boolean): Typeface {
        ensureFontsLoaded(context)
        return when {
            isBold && isItalic -> fontBoldItalic ?: Typeface.defaultFromStyle(Typeface.BOLD_ITALIC)
            isBold -> fontBold ?: Typeface.defaultFromStyle(Typeface.BOLD)
            isItalic -> fontItalic ?: Typeface.defaultFromStyle(Typeface.ITALIC)
            else -> fontRegular ?: Typeface.SANS_SERIF
        }
    }

    private fun ensureFontsLoaded(context: Context) {
        if (fontRegular != null) return
        synchronized(this) {
            if (fontRegular != null) return
            val assets = context.applicationContext.assets
            fontRegular = loadAssetTypeface(assets, "fonts/NotoSans-Regular.ttf")
            fontBold = loadAssetTypeface(assets, "fonts/NotoSans-Bold.ttf")
            fontItalic = loadAssetTypeface(assets, "fonts/NotoSans-Italic.ttf")
            fontBoldItalic = loadAssetTypeface(assets, "fonts/NotoSans-BoldItalic.ttf")
        }
    }

    private fun loadAssetTypeface(assets: android.content.res.AssetManager, path: String): Typeface? =
        try {
            Typeface.createFromAsset(assets, path)
        } catch (_: Exception) {
            null
        }

    fun drawPageAnnotations(
        canvas: Canvas,
        pageWidthPx: Float,
        pageHeightPx: Float,
        annotations: List<PdfAnnotation>,
        context: Context,
        bitmapResolver: (String) -> Bitmap?
    ) {
        if (annotations.isEmpty() || pageWidthPx <= 0f || pageHeightPx <= 0f) return
        canvas.withClip(0f, 0f, pageWidthPx, pageHeightPx) {
            for (annotation in annotations) {
                drawAnnotation(this, pageWidthPx, pageHeightPx, annotation, context, bitmapResolver)
            }
        }
    }

    fun drawAnnotation(
        canvas: Canvas,
        pageWidthPx: Float,
        pageHeightPx: Float,
        annotation: PdfAnnotation,
        context: Context,
        bitmapResolver: (String) -> Bitmap?
    ) {
        val box = AnnotationGeometry.boundingBox(annotation)
        val cx = box.center.x * pageWidthPx
        val cy = box.center.y * pageHeightPx

        canvas.withSave {
            if (abs(annotation.rotationDegrees) >= 0.01f) {
                rotate(annotation.rotationDegrees, cx, cy)
            }

            when (annotation) {
                is PdfAnnotation.Freehand -> drawFreehand(
                    this,
                    pageWidthPx,
                    pageHeightPx,
                    annotation
                )

                is PdfAnnotation.Shape -> drawShape(this, pageWidthPx, pageHeightPx, annotation)
                is PdfAnnotation.Text -> drawText(
                    this,
                    pageWidthPx,
                    pageHeightPx,
                    annotation,
                    context
                )

                is PdfAnnotation.Redaction -> drawRedaction(
                    this,
                    pageWidthPx,
                    pageHeightPx,
                    annotation
                )

                is PdfAnnotation.Signature -> drawSignature(
                    this,
                    pageWidthPx,
                    pageHeightPx,
                    annotation
                )

                is PdfAnnotation.Stamp -> drawStamp(
                    this,
                    pageWidthPx,
                    pageHeightPx,
                    annotation,
                    context
                )

                is PdfAnnotation.ImageOverlay -> drawImageOverlay(
                    this,
                    pageWidthPx,
                    pageHeightPx,
                    annotation,
                    bitmapResolver
                )
            }
        }
    }

    private fun applyAlpha(colorArgb: Int, opacity: Float): Int {
        val baseA = Color.alpha(colorArgb) / 255f
        val finalA = (baseA * opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        return Color.argb(finalA, Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
    }

    private fun createDashEffect(style: StrokeStyle, strokePx: Float): DashPathEffect? {
        val w = max(strokePx, 2f)
        return when (style) {
            StrokeStyle.SOLID -> null
            StrokeStyle.DASHED -> DashPathEffect(floatArrayOf(w * 4f, w * 2.4f), 0f)
            StrokeStyle.DOTTED -> DashPathEffect(floatArrayOf(0.5f, w * 2.2f), 0f)
        }
    }

    private fun buildSmoothPath(
        points: List<NormalizedPoint>,
        toX: (NormalizedPoint) -> Float,
        toY: (NormalizedPoint) -> Float
    ): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(toX(points[0]), toY(points[0]))
        if (points.size == 2) {
            path.lineTo(toX(points[1]), toY(points[1]))
            return path
        }
        for (i in 1 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            val midX = (toX(p1) + toX(p2)) * 0.5f
            val midY = (toY(p1) + toY(p2)) * 0.5f
            path.quadTo(toX(p1), toY(p1), midX, midY)
        }
        val last = points.last()
        path.lineTo(toX(last), toY(last))
        return path
    }

    private fun drawFreehand(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        ann: PdfAnnotation.Freehand
    ) {
        if (ann.points.isEmpty()) return
        val strokePx = max(1f, ann.strokeWidthRatio * pageW)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(ann.colorArgb, ann.opacity)
            strokeWidth = strokePx
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            pathEffect = createDashEffect(ann.strokeStyle, strokePx)
            if (ann.isHighlighter) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
            }
        }

        if (ann.points.size == 1) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(ann.points[0].x * pageW, ann.points[0].y * pageH, strokePx * 0.5f, paint)
            return
        }

        if (ann.straightLine) {
            val s = ann.points.first()
            val e = ann.points.last()
            canvas.drawLine(s.x * pageW, s.y * pageH, e.x * pageW, e.y * pageH, paint)
            return
        }

        val path = buildSmoothPath(ann.points, { it.x * pageW }, { it.y * pageH })
        canvas.drawPath(path, paint)
    }

    private fun drawShape(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        ann: PdfAnnotation.Shape
    ) {
        val sx = ann.start.x * pageW
        val sy = ann.start.y * pageH
        val ex = ann.end.x * pageW
        val ey = ann.end.y * pageH
        val left = min(sx, ex)
        val top = min(sy, ey)
        val right = max(sx, ex)
        val bottom = max(sy, ey)
        val rectW = right - left
        val rectH = bottom - top
        val strokePx = max(1f, ann.strokeWidthRatio * pageW)

        val fillPaint = ann.fillColorArgb?.let { fillArgb ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = applyAlpha(fillArgb, ann.opacity)
                style = Paint.Style.FILL
            }
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(ann.strokeColorArgb, ann.opacity)
            strokeWidth = strokePx
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            pathEffect = createDashEffect(ann.strokeStyle, strokePx)
        }

        when (ann.shapeType) {
            ShapeType.LINE -> canvas.drawLine(sx, sy, ex, ey, strokePaint)

            ShapeType.ARROW, ShapeType.DOUBLE_ARROW -> {
                val len = hypot(ex - sx, ey - sy)
                val headLen = min(max(strokePx * 3.8f, min(pageW, pageH) * 0.025f), len * 0.42f)
                canvas.drawLine(sx, sy, ex, ey, strokePaint)
                if (headLen > 1f) {
                    val arrowPaint = Paint(strokePaint).apply { pathEffect = null }
                    val [l1, r1] = AnnotationGeometry.computeArrowWings(sx, sy, ex, ey, headLen)
                    canvas.drawLine(ex, ey, l1.first, l1.second, arrowPaint)
                    canvas.drawLine(ex, ey, r1.first, r1.second, arrowPaint)
                    if (ann.shapeType == ShapeType.DOUBLE_ARROW) {
                        val [l2, r2] = AnnotationGeometry.computeArrowWings(ex, ey, sx, sy, headLen)
                        canvas.drawLine(sx, sy, l2.first, l2.second, arrowPaint)
                        canvas.drawLine(sx, sy, r2.first, r2.second, arrowPaint)
                    }
                }
            }

            ShapeType.RECTANGLE -> {
                val r = RectF(left, top, right, bottom)
                fillPaint?.let { canvas.drawRect(r, it) }
                canvas.drawRect(r, strokePaint)
            }

            ShapeType.ROUNDED_RECT -> {
                val r = RectF(left, top, right, bottom)
                val radius = min(rectW, rectH) * 0.18f
                fillPaint?.let { canvas.drawRoundRect(r, radius, radius, it) }
                canvas.drawRoundRect(r, radius, radius, strokePaint)
            }

            ShapeType.OVAL -> {
                val r = RectF(left, top, right, bottom)
                fillPaint?.let { canvas.drawOval(r, it) }
                canvas.drawOval(r, strokePaint)
            }

            ShapeType.TRIANGLE -> {
                val path = Path().apply {
                    moveTo((left + right) * 0.5f, top)
                    lineTo(right, bottom)
                    lineTo(left, bottom)
                    close()
                }
                fillPaint?.let { canvas.drawPath(path, it) }
                canvas.drawPath(path, strokePaint)
            }

            ShapeType.CHECK -> {
                val path = Path().apply {
                    moveTo(left + rectW * 0.15f, top + rectH * 0.55f)
                    lineTo(left + rectW * 0.42f, top + rectH * 0.82f)
                    lineTo(left + rectW * 0.88f, top + rectH * 0.20f)
                }
                canvas.drawPath(path, strokePaint)
            }

            ShapeType.CROSS -> {
                canvas.drawLine(left + rectW * 0.15f, top + rectH * 0.15f, left + rectW * 0.85f, top + rectH * 0.85f, strokePaint)
                canvas.drawLine(left + rectW * 0.85f, top + rectH * 0.15f, left + rectW * 0.15f, top + rectH * 0.85f, strokePaint)
            }
        }
    }

    private fun drawText(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        ann: PdfAnnotation.Text,
        context: Context
    ) {
        val left = ann.bounds.left * pageW
        val top = ann.bounds.top * pageH
        val boxW = max(12f, ann.bounds.width * pageW)
        val boxH = max(12f, ann.bounds.height * pageH)
        val pad = max(2f, pageW * 0.008f)

        ann.backgroundColorArgb?.let { bg ->
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = applyAlpha(bg, ann.opacity)
                style = Paint.Style.FILL
            }
            val r = max(2f, pageW * 0.006f)
            canvas.drawRoundRect(RectF(left, top, left + boxW, top + boxH), r, r, bgPaint)
        }

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(ann.colorArgb, ann.opacity)
            textSize = max(6f, ann.fontSizeRatio * pageW)
            typeface = getTypeface(context, ann.isBold, ann.isItalic)
        }

        val layoutAlign = when (ann.align) {
            TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        val innerW = max(8, (boxW - pad * 2f).toInt())
        val layout = StaticLayout.Builder
            .obtain(ann.text, 0, ann.text.length, textPaint, innerW)
            .setAlignment(layoutAlign)
            .setIncludePad(false)
            .build()

        canvas.withTranslation(left + pad, top + pad * 0.6f) {
            layout.draw(this)
        }
    }

    private fun drawRedaction(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        ann: PdfAnnotation.Redaction
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(ann.colorArgb, 1f)
            style = Paint.Style.FILL
        }
        canvas.drawRect(
            ann.rect.left * pageW,
            ann.rect.top * pageH,
            ann.rect.right * pageW,
            ann.rect.bottom * pageH,
            paint
        )
    }

    private fun drawSignature(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        ann: PdfAnnotation.Signature
    ) {
        val left = ann.bounds.left * pageW
        val top = ann.bounds.top * pageH
        val bw = max(1f, ann.bounds.width * pageW)
        val bh = max(1f, ann.bounds.height * pageH)
        val strokePx = max(1.5f, ann.strokeWidthRatio * pageW)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(ann.colorArgb, ann.opacity)
            strokeWidth = strokePx
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        for (stroke in ann.strokes) {
            if (stroke.isEmpty()) continue
            if (stroke.size == 1) {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(left + stroke[0].x * bw, top + stroke[0].y * bh, strokePx * 0.5f, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val path = buildSmoothPath(stroke, { left + it.x * bw }, { top + it.y * bh })
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun drawStamp(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        ann: PdfAnnotation.Stamp,
        context: Context
    ) {
        val left = ann.bounds.left * pageW
        val top = ann.bounds.top * pageH
        val right = ann.bounds.right * pageW
        val bottom = ann.bounds.bottom * pageH
        val bw = max(10f, right - left)
        val bh = max(10f, bottom - top)
        val color = applyAlpha(ann.colorArgb, ann.opacity)
        val borderW = max(1.5f, bh * 0.055f)
        val radius = min(bw, bh) * 0.14f

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = borderW
            style = Paint.Style.STROKE
        }
        canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, borderPaint)

        val inset = borderW * 1.9f
        borderPaint.strokeWidth = max(1f, borderW * 0.45f)
        canvas.drawRoundRect(
            RectF(left + inset, top + inset, right - inset, bottom - inset),
            max(1f, radius * 0.65f),
            max(1f, radius * 0.65f),
            borderPaint
        )

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            typeface = getTypeface(context, isBold = true, isItalic = false)
            textAlign = Paint.Align.CENTER
            textSize = bh * if (ann.subLabel.isNullOrBlank()) 0.44f else 0.34f
        }
        val maxTextW = (bw - inset * 3.2f).coerceAtLeast(8f)
        val measured = labelPaint.measureText(ann.label)
        if (measured > maxTextW) {
            labelPaint.textSize *= (maxTextW / measured)
        }

        val cx = (left + right) * 0.5f
        val fm = labelPaint.fontMetrics
        if (ann.subLabel.isNullOrBlank()) {
            val cy = (top + bottom) * 0.5f - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(ann.label, cx, cy, labelPaint)
        } else {
            val labelY = top + bh * 0.42f - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(ann.label, cx, labelY, labelPaint)

            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                typeface = getTypeface(context, isBold = false, isItalic = false)
                textAlign = Paint.Align.CENTER
                textSize = bh * 0.19f
            }
            val subMeasured = subPaint.measureText(ann.subLabel)
            if (subMeasured > maxTextW) subPaint.textSize *= (maxTextW / subMeasured)
            val sfm = subPaint.fontMetrics
            val subY = top + bh * 0.72f - (sfm.ascent + sfm.descent) * 0.5f
            canvas.drawText(ann.subLabel, cx, subY, subPaint)
        }
    }

    private fun drawImageOverlay(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        ann: PdfAnnotation.ImageOverlay,
        bitmapResolver: (String) -> Bitmap?
    ) {
        val bmp = bitmapResolver(ann.imagePath) ?: return
        if (bmp.isRecycled) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (ann.opacity.coerceIn(0f, 1f) * 255f).toInt()
        }
        canvas.drawBitmap(
            bmp,
            null,
            RectF(ann.bounds.left * pageW, ann.bounds.top * pageH, ann.bounds.right * pageW, ann.bounds.bottom * pageH),
            paint
        )
    }

    /** Renders a single Text or Stamp annotation into a transparent bitmap for missing-glyph fallback. */
    fun renderAnnotationFallbackBitmap(
        ann: PdfAnnotation,
        pageWidthPt: Float,
        pageHeightPt: Float,
        context: Context,
        scale: Float = 3f
    ): Bitmap {
        val box = AnnotationGeometry.boundingBox(ann)
        val bw = max(16, (box.width * pageWidthPt * scale).toInt())
        val bh = max(16, (box.height * pageHeightPt * scale).toInt())
        val bmp = createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.translate(-box.left * pageWidthPt * scale, -box.top * pageHeightPt * scale)
        // Draw without rotation because caller rotates the PDF graphics state.
        when (val unrotated = AnnotationGeometry.rotateAnnotation(ann, 0f)) {
            is PdfAnnotation.Text -> drawText(canvas, pageWidthPt * scale, pageHeightPt * scale, unrotated, context)
            is PdfAnnotation.Stamp -> drawStamp(canvas, pageWidthPt * scale, pageHeightPt * scale, unrotated, context)
            else -> {}
        }
        return bmp
    }
}
