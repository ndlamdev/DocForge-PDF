package website.lamnd.docforgepdf.core.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.ui.graphics.vector.ImageVector

sealed class NavRoute(val route: String, val title: String, val icon: ImageVector) {
    object Home : NavRoute("home", "Home", Icons.Rounded.Home)
    object Scanner : NavRoute("scanner", "Scanner", Icons.Rounded.DocumentScanner)
    object Organizer : NavRoute("organizer", "Organizer", Icons.Rounded.Folder)
    object SplitMerge : NavRoute("split_merge", "Split & Merge", Icons.AutoMirrored.Rounded.CallSplit)
    object Converter : NavRoute("converter", "Converter", Icons.Rounded.Transform)
    object Editor : NavRoute("editor", "Editor", Icons.Rounded.Edit)
    object Merge : NavRoute("merge", "Merge PDFs", Icons.Rounded.Merge)
    object Split : NavRoute("split", "Split PDF", Icons.AutoMirrored.Rounded.CallSplit)

    companion object {
        val bottomNavItems = listOf(
            Home,
            Scanner,
            Organizer,
            SplitMerge,
            Converter,
            Editor
        )
    }
}
