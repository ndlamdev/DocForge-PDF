package website.lamnd.docforgepdf.ui.theme

import androidx.compose.runtime.Composable
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme as CoreDocForgePDFTheme

@Composable
fun DocForgePDFTheme(
    darkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    CoreDocForgePDFTheme(
        darkTheme = darkTheme,
        dynamicColor = dynamicColor,
        content = content
    )
}
