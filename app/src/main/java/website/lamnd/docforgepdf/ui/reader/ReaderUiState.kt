package website.lamnd.docforgepdf.ui.reader

import android.net.Uri
import androidx.compose.runtime.Immutable
import website.lamnd.docforgepdf.core.pdf.PdfPageData

enum class PageTransitionMode(val label: String) {
    VERTICAL_SCROLL("Cuộn dọc"),
    BUTTON_NAV("Nhấn nút"),
    HORIZONTAL_PAGER("Vuốt ngang")
}

@Immutable
data class ReaderUiState(
    val selectedUri: Uri? = null,
    val fileName: String = "",
    val pages: List<PdfPageData> = emptyList(),
    val currentPage: Int = 1,
    val totalPages: Int = 0,
    val scale: Float = 1.0f,
    val transitionMode: PageTransitionMode = PageTransitionMode.VERTICAL_SCROLL,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)
