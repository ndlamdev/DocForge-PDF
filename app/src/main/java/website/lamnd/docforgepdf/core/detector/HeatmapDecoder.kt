package website.lamnd.docforgepdf.core.detector

import androidx.compose.ui.geometry.Offset
import website.lamnd.docforgepdf.core.image.QuadPoints
import kotlin.math.max
import kotlin.math.min

data class DecodedHeatmapQuad(
    val quad: QuadPoints,
    val confidence: Float
)

/**
 * Giải mã heatmap 4 góc (shape [C, H, W] phẳng) thành tọa độ góc chuẩn hóa [0f..1f]
 * bằng weighted centroid cục bộ quanh peak để đạt độ chính xác sub-pixel và kháng nhiễu xa.
 */
object HeatmapDecoder {

    fun decode(
        heatmaps: FloatArray,
        channels: Int,
        height: Int,
        width: Int,
        heatmapThreshold: Float = 0.30f,
        windowRadius: Int = 6
    ): DecodedHeatmapQuad? {
        if (channels < 4 || height <= 0 || width <= 0) return null
        val channelSize = height.toLong() * width.toLong()
        if (channelSize <= 0L || heatmaps.size.toLong() < channelSize * 4L) return null

        val planeSize = channelSize.toInt()
        val corners = ArrayList<Offset>(4)
        var peakSum = 0f

        for (c in 0 until 4) {
            val base = c * planeSize
            var maxVal = Float.NEGATIVE_INFINITY
            var maxX = 0
            var maxY = 0

            for (y in 0 until height) {
                val rowBase = base + y * width
                for (x in 0 until width) {
                    val v = heatmaps[rowBase + x]
                    if (v > maxVal) {
                        maxVal = v
                        maxX = x
                        maxY = y
                    }
                }
            }

            if (!maxVal.isFinite() || maxVal < heatmapThreshold) {
                return null
            }

            val minWeight = max(heatmapThreshold, maxVal * 0.5f)
            val yStart = max(0, maxY - windowRadius)
            val yEnd = min(height - 1, maxY + windowRadius)
            val xStart = max(0, maxX - windowRadius)
            val xEnd = min(width - 1, maxX + windowRadius)

            var weightSum = 0.0
            var sumX = 0.0
            var sumY = 0.0

            for (y in yStart..yEnd) {
                val rowBase = base + y * width
                for (x in xStart..xEnd) {
                    val v = heatmaps[rowBase + x]
                    if (v.isFinite() && v >= minWeight) {
                        val w = v.toDouble()
                        weightSum += w
                        sumX += x.toDouble() * w
                        sumY += y.toDouble() * w
                    }
                }
            }

            val cx = if (weightSum > 0.0) (sumX / weightSum).toFloat() else maxX.toFloat()
            val cy = if (weightSum > 0.0) (sumY / weightSum).toFloat() else maxY.toFloat()

            corners.add(
                Offset(
                    x = ((cx + 0.5f) / width.toFloat()).coerceIn(0f, 1f),
                    y = ((cy + 0.5f) / height.toFloat()).coerceIn(0f, 1f)
                )
            )
            peakSum += maxVal
        }

        val ordered = QuadGeometry.orderCorners(corners)
        if (!QuadGeometry.isValidQuad(ordered)) return null

        val confidence = (peakSum / 4f).coerceIn(0f, 1f)
        return DecodedHeatmapQuad(quad = ordered, confidence = confidence)
    }
}
