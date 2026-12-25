package website.lamnd.docforgepdf.ui.common.component

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

@Composable
fun LazyPdfPageImage(
    sessionId: Long,
    pageIndex: Int,
    targetWidthPx: Int,
    aspectRatio: Float? = null,
    contentDescription: String? = null,
    getCachedBitmap: (pageIndex: Int, targetWidthPx: Int) -> Bitmap?,
    loadBitmap: suspend (pageIndex: Int, targetWidthPx: Int) -> Bitmap?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    rotationDegrees: Float = 0f,
    renderKey: Any = Unit,
    placeholder: @Composable BoxScope.() -> Unit = { DefaultPdfPagePlaceholder() }
) {
    // Keep existing bitmap while only targetWidthPx or renderKey changes (zoom/rotate upgrade) to avoid flicker.
    var bitmap by remember(sessionId, pageIndex) {
        mutableStateOf(getCachedBitmap(pageIndex, targetWidthPx))
    }

    LaunchedEffect(sessionId, pageIndex, targetWidthPx, renderKey) {
        val cached = getCachedBitmap(pageIndex, targetWidthPx)
        if (cached != null && !cached.isRecycled && cached.width >= targetWidthPx - 128) {
            bitmap = cached
            return@LaunchedEffect
        }
        if (cached != null && !cached.isRecycled && bitmap == null) {
            bitmap = cached
        }
        val loaded = loadBitmap(pageIndex, targetWidthPx)
        if (loaded != null && !loaded.isRecycled) {
            bitmap = loaded
        }
    }

    Box(
        modifier = modifier
            .let { if (aspectRatio != null && aspectRatio > 0f) it.aspectRatio(aspectRatio) else it }
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier
                    .fillMaxSize()
                    .let { if (rotationDegrees != 0f) it.rotate(rotationDegrees) else it }
            )
        } else {
            placeholder()
        }
    }
}

@Composable
fun DefaultPdfPagePlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp
        )
    }
}
