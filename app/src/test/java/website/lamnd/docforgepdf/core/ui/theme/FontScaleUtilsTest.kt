package website.lamnd.docforgepdf.core.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class FontScaleUtilsTest {

    @Test
    fun cappedFontScale_keepsValuesAtOrBelowCap() {
        assertEquals(0.85f, cappedFontScale(0.85f, 1.25f), 0.0001f)
        assertEquals(1.0f, cappedFontScale(1.0f, 1.25f), 0.0001f)
        assertEquals(1.25f, cappedFontScale(1.25f, 1.25f), 0.0001f)
    }

    @Test
    fun cappedFontScale_capsValuesAboveCap() {
        assertEquals(1.25f, cappedFontScale(1.5f, 1.25f), 0.0001f)
        assertEquals(1.2f, cappedFontScale(2.0f, 1.2f), 0.0001f)
        assertEquals(1.15f, cappedFontScale(1.8f, 1.15f), 0.0001f)
    }

    @Test
    fun gridColumnsForFontScale_switchesToSingleColumnAtThreshold() {
        assertEquals(2, gridColumnsForFontScale(0.85f))
        assertEquals(2, gridColumnsForFontScale(1.0f))
        assertEquals(2, gridColumnsForFontScale(1.5f))
        assertEquals(2, gridColumnsForFontScale(1.64f))
        assertEquals(1, gridColumnsForFontScale(1.65f))
        assertEquals(1, gridColumnsForFontScale(2.0f))
    }
}
