package website.lamnd.docforgepdf.ui.reader

import android.net.Uri
import androidx.compose.runtime.Immutable

enum class PageTransitionMode(val label: String) {
    VERTICAL_SCROLL("Cuộn dọc"),
    BUTTON_NAV("Nhấn nút"),
    HORIZONTAL_PAGER("Vuốt ngang")
}

@Immutable
data class ReaderUiState(
    val selectedUri: Uri? = null,
    val fileName: String = "",
    val sessionId: Long = 0L,
    val defaultPageAspectRatio: Float = 0.707f,
    val currentPage: Int = 1,
    val totalPages: Int = 0,
    val scale: Float = 1.0f,
    val transitionMode: PageTransitionMode = PageTransitionMode.VERTICAL_SCROLL,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)
