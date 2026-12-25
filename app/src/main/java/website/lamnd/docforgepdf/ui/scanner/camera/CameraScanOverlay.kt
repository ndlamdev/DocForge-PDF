package website.lamnd.docforgepdf.ui.scanner.camera

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import website.lamnd.docforgepdf.core.image.QuadPoints

@Composable
fun CameraScanOverlay(
    quad: QuadPoints?,
    frameWidth: Int,
    frameHeight: Int,
    holdProgress: Float,
    modifier: Modifier = Modifier
) {
    if (quad == null) return

    DocumentOverlay(
        quad = quad,
        frameWidth = frameWidth,
        frameHeight = frameHeight,
        holdProgress = holdProgress,
        modifier = modifier
    )
}