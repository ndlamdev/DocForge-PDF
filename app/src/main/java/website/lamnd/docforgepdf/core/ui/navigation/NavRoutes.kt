package website.lamnd.docforgepdf.core.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.ui.graphics.vector.ImageVector

sealed class NavRoute(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String? = null
) {
    object Home : NavRoute("home", "Trang chủ", "Tổng quan & thao tác nhanh", Icons.Rounded.Home)
    object Scanner : NavRoute(
        "scanner",
        "Quét tài liệu",
        "Chụp & quét tài liệu sang PDF",
        Icons.Rounded.DocumentScanner,
        "HOT"
    )

    object Organizer : NavRoute(
        "organizer",
        "Quản lý trang",
        "Xoay, sắp xếp & xóa trang PDF",
        Icons.Rounded.Folder
    )

    object Split : NavRoute(
        "split",
        "Tách file PDF",
        "Tách file PDF thành nhiều phần",
        Icons.AutoMirrored.Rounded.CallSplit
    )

    object Merge :
        NavRoute("merge", "Gộp file PDF", "Kết hợp nhiều file PDF làm một", Icons.Rounded.Merge)

    object Reader : NavRoute(
        "reader",
        "Đọc PDF",
        "Xem & đọc tài liệu PDF",
        Icons.AutoMirrored.Rounded.MenuBook,
        "NEW"
    )

    object Converter : NavRoute(
        "converter",
        "Chuyển đổi PDF",
        "Chuyển Ảnh & Tài liệu sang PDF",
        Icons.Rounded.Transform,
        "Coming soon!"
    )

    object Editor : NavRoute(
        "editor",
        "Chỉnh sửa PDF",
        "Vẽ, ghi chú & tô màu PDF",
        Icons.Rounded.Edit,
        "Coming soon!"
    )

    companion object {
        val drawerNavItems: List<NavRoute> by lazy {
            listOf(
                Home,
                Reader,
                Scanner,
                Organizer,
                Split,
                Merge,
                Converter,
                Editor
            )
        }
    }
}
