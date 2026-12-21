package website.lamnd.docforgepdf.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

data class FeatureColorSpec(
    val primary: Color,
    val gradientColors: List<Color>,
    val containerLight: Color,
    val onContainerLight: Color,
    val containerDark: Color,
    val onContainerDark: Color
) {
    @Composable
    fun containerColor(isDark: Boolean = isSystemInDarkTheme()): Color {
        return if (isDark) containerDark else containerLight
    }

    @Composable
    fun onContainerColor(isDark: Boolean = isSystemInDarkTheme()): Color {
        return if (isDark) onContainerDark else onContainerLight
    }
}

object FeatureTheme {
    val Scanner = FeatureColorSpec(
        primary = ScannerEmerald,
        gradientColors = listOf(ScannerEmerald, Color(0xFF059669)),
        containerLight = Color(0xFFD1FAE5),
        onContainerLight = Color(0xFF065F46),
        containerDark = Color(0xFF064E3B),
        onContainerDark = Color(0xFFA7F3D0)
    )

    val Organizer = FeatureColorSpec(
        primary = OrganizerAmber,
        gradientColors = listOf(OrganizerAmber, Color(0xFFD97706)),
        containerLight = Color(0xFFFEF3C7),
        onContainerLight = Color(0xFF92400E),
        containerDark = Color(0xFF78350F),
        onContainerDark = Color(0xFFFDE68A)
    )

    val Split = FeatureColorSpec(
        primary = SplitOrange,
        gradientColors = listOf(SplitOrange, Color(0xFFEA580C)),
        containerLight = Color(0xFFFFEDD5),
        onContainerLight = Color(0xFF9A3412),
        containerDark = Color(0xFF7C2D12),
        onContainerDark = Color(0xFFFED7AA)
    )

    val Merge = FeatureColorSpec(
        primary = MergeCyan,
        gradientColors = listOf(MergeCyan, Color(0xFF0891B2)),
        containerLight = Color(0xFFCFFAFE),
        onContainerLight = Color(0xFF155E75),
        containerDark = Color(0xFF164E63),
        onContainerDark = Color(0xFFA5F3FC)
    )

    val Converter = FeatureColorSpec(
        primary = ConverterBlue,
        gradientColors = listOf(ConverterBlue, Color(0xFF2563EB)),
        containerLight = Color(0xFFDBEAFE),
        onContainerLight = Color(0xFF1E40AF),
        containerDark = Color(0xFF1E3A8A),
        onContainerDark = Color(0xFFBFDBFE)
    )

    val Editor = FeatureColorSpec(
        primary = EditorPink,
        gradientColors = listOf(EditorPink, Color(0xFFDB2777)),
        containerLight = Color(0xFFFCE7F3),
        onContainerLight = Color(0xFF9D174D),
        containerDark = Color(0xFF831843),
        onContainerDark = Color(0xFFFBCFE8)
    )
}
