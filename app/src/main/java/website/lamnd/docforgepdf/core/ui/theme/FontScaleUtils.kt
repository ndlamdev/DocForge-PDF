package website.lamnd.docforgepdf.core.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

object FontScaleDefaults {
    const val MAX_CHROME_FONT_SCALE = 1.25f
    const val MAX_BADGE_FONT_SCALE = 1.2f
    const val MAX_FORMAT_BADGE_FONT_SCALE = 1.15f
    const val LARGE_FONT_SCALE_THRESHOLD = 1.3f
    const val EXTRA_LARGE_FONT_SCALE_THRESHOLD = 1.65f
}

fun cappedFontScale(
    currentFontScale: Float,
    maxFontScale: Float = FontScaleDefaults.MAX_CHROME_FONT_SCALE
): Float = currentFontScale.coerceAtMost(maxFontScale)

fun gridColumnsForFontScale(
    fontScale: Float,
    defaultColumns: Int = 2,
    singleColumnThreshold: Float = FontScaleDefaults.EXTRA_LARGE_FONT_SCALE_THRESHOLD
): Int = if (fontScale >= singleColumnThreshold) 1 else defaultColumns

@Composable
@ReadOnlyComposable
fun isLargeFontScale(
    threshold: Float = FontScaleDefaults.LARGE_FONT_SCALE_THRESHOLD
): Boolean = LocalDensity.current.fontScale >= threshold

@Composable
@ReadOnlyComposable
fun isExtraLargeFontScale(): Boolean =
    isLargeFontScale(FontScaleDefaults.EXTRA_LARGE_FONT_SCALE_THRESHOLD)

@Composable
fun ProvideCappedFontScale(
    maxFontScale: Float = FontScaleDefaults.MAX_CHROME_FONT_SCALE,
    content: @Composable () -> Unit
) {
    val currentDensity = LocalDensity.current
    val targetFontScale = cappedFontScale(currentDensity.fontScale, maxFontScale)
    val cappedDensity = remember(currentDensity, targetFontScale) {
        if (currentDensity.fontScale <= targetFontScale) {
            currentDensity
        } else {
            Density(density = currentDensity.density, fontScale = targetFontScale)
        }
    }
    CompositionLocalProvider(LocalDensity provides cappedDensity, content = content)
}
