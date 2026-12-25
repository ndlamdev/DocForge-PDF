package website.lamnd.docforgepdf.core.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageFilterHelperTest {

    @Test
    fun documentToneLutClipsAndIsMonotonic() {
        val lut = ImageFilterHelper.buildDocumentToneLut(blackPoint = 20, whitePoint = 220, gamma = 0.9)
        assertEquals(256, lut.size)
        assertEquals(0, lut[0].toInt() and 0xFF)
        assertEquals(0, lut[20].toInt() and 0xFF)
        assertEquals(255, lut[220].toInt() and 0xFF)
        assertEquals(255, lut[255].toInt() and 0xFF)

        for (i in 1 until 256) {
            val prev = lut[i - 1].toInt() and 0xFF
            val curr = lut[i].toInt() and 0xFF
            assertTrue("LUT must be non-decreasing at $i ($prev > $curr)", curr >= prev)
        }

        // gamma < 1.0 brightens midtones vs linear ramp (120 is midpoint of 20..220).
        val mid = lut[120].toInt() and 0xFF
        assertTrue("Expected midtone > 128 for gamma=0.9, got $mid", mid > 128)
    }

    @Test
    fun brightnessContrastLutHandlesNeutralAndAdjustments() {
        val identity = ImageFilterHelper.buildBrightnessContrastLut(0f, 0f)
        for (i in 0 until 256) {
            assertEquals(i, identity[i].toInt() and 0xFF)
        }

        val brighter = ImageFilterHelper.buildBrightnessContrastLut(brightness = 0.5f, contrast = 0f)
        assertTrue((brighter[128].toInt() and 0xFF) > 128)
        assertEquals(255, brighter[255].toInt() and 0xFF)

        val higherContrast = ImageFilterHelper.buildBrightnessContrastLut(brightness = 0f, contrast = 0.6f)
        assertTrue((higherContrast[64].toInt() and 0xFF) < 64)
        assertTrue((higherContrast[192].toInt() and 0xFF) > 192)
    }

    @Test
    fun enhancementOptionsClampsAndReportsNeutral() {
        assertTrue(EnhancementOptions.DEFAULT.isNeutral)
        val raw = EnhancementOptions(brightness = 2.5f, contrast = -3.0f)
        assertFalse(raw.isNeutral)
        val clamped = raw.clamped()
        assertEquals(1f, clamped.brightness, 0.0001f)
        assertEquals(-1f, clamped.contrast, 0.0001f)
    }
}
