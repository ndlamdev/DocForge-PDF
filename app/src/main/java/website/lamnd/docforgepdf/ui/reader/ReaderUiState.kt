package website.lamnd.docforgepdf.ui.reader

import android.net.Uri
import androidx.compose.runtime.Immutable

enum class PageTransitionMode(val label: String) {
    VERTICAL_SCROLL("Cuộn dọc"),
    BUTTON_NAV("Nhấn nút"),
    HORIZONTAL_PAGER("Vuốt ngang")
}

@Immutable
data class PageNavigationRequest(
    val targetPage: Int,
    val smooth: Boolean = true,
    val token: Long = 0L
)

@Immutable
data class ZoomCommand(
    val targetScale: Float,
    val animate: Boolean = true,
    val token: Long = 0L
)

@Immutable
data class ReaderUiState(
    val selectedUri: Uri? = null,
    val fileName: String = "",
    val sessionId: Long = 0L,
    val defaultPageAspectRatio: Float = 0.707f,
    val pageAspectRatios: Map<Int, Float> = emptyMap(),
    val currentPage: Int = 1,
    val totalPages: Int = 0,
    val scale: Float = ReaderViewportMath.MIN_SCALE,
    val transitionMode: PageTransitionMode = PageTransitionMode.VERTICAL_SCROLL,
    val fitMode: ReaderFitMode = ReaderFitMode.FIT_WIDTH,
    val rotationDegrees: Int = 0,
    val navigationRequest: PageNavigationRequest? = null,
    val zoomCommand: ZoomCommand? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)
