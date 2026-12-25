package website.lamnd.docforgepdf.core.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import website.lamnd.docforgepdf.ui.converter.ConverterScreen
import website.lamnd.docforgepdf.ui.editor.EditorScreen
import website.lamnd.docforgepdf.ui.help.AboutAppDialog
import website.lamnd.docforgepdf.ui.help.UserGuideDialog
import website.lamnd.docforgepdf.ui.home.HomeScreen
import website.lamnd.docforgepdf.ui.merge.MergeScreen
import website.lamnd.docforgepdf.ui.organizer.OrganizerScreen
import website.lamnd.docforgepdf.ui.reader.ReaderScreen
import website.lamnd.docforgepdf.ui.scanner.ScannerScreen
import website.lamnd.docforgepdf.ui.split.SplitScreen

@Composable
fun NavigationScaffold(
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    var isDrawerOpen by remember { mutableStateOf(false) }
    var showUserGuideDialog by remember { mutableStateOf(false) }
    var showAboutAppDialog by remember { mutableStateOf(false) }

    val navigateToReader: (Uri) -> Unit = { uri ->
        val route = "${NavRoute.Reader.route}?uri=${Uri.encode(uri.toString())}"
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToEditor: (Uri) -> Unit = { uri ->
        val route = "${NavRoute.Editor.route}?uri=${Uri.encode(uri.toString())}"
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    NavHost(
        navController = navController,
        startDestination = NavRoute.Home.route,
        modifier = Modifier.fillMaxSize()
    ) {
        composable(NavRoute.Home.route) {
            HomeScreen(
                onNavigate = { route ->
                    if (currentRoute != route) {
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                onOpenDrawer = { isDrawerOpen = true },
                onOpenUserGuide = { showUserGuideDialog = true },
            )
        }
        composable(
            route = "${NavRoute.Reader.route}?uri={uri}",
            arguments = listOf(
                navArgument("uri") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("uri")
            val initialUri = encodedUri?.let { Uri.parse(Uri.decode(it)) }
            ReaderScreen(
                initialUri = initialUri,
                onBack = { navController.popBackStack() },
                onOpenDrawer = { isDrawerOpen = true },
                onEditPdf = navigateToEditor
            )
        }
        composable(NavRoute.Scanner.route) {
            ScannerScreen(
                onBack = { navController.popBackStack() },
                onOpenDrawer = { isDrawerOpen = true },
                onOpenReader = navigateToReader
            )
        }
        composable(NavRoute.Organizer.route) {
            OrganizerScreen(
                onBack = { navController.popBackStack() },
                onOpenDrawer = { isDrawerOpen = true },
                onOpenReader = navigateToReader
            )
        }
        composable(NavRoute.Merge.route) {
            MergeScreen(
                onBack = { navController.popBackStack() },
                onOpenDrawer = { isDrawerOpen = true },
                onOpenReader = navigateToReader
            )
        }
        composable(NavRoute.Split.route) {
            SplitScreen(
                onBack = { navController.popBackStack() },
                onOpenDrawer = { isDrawerOpen = true }
            )
        }
        composable(NavRoute.Converter.route) {
            ConverterScreen(
                onBack = { navController.popBackStack() },
                onOpenDrawer = { isDrawerOpen = true },
                onOpenReader = navigateToReader
            )
        }
        composable(
            route = "${NavRoute.Editor.route}?uri={uri}",
            arguments = listOf(
                navArgument("uri") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("uri")
            val initialUri = encodedUri?.let { Uri.parse(Uri.decode(it)) }
            EditorScreen(
                initialUri = initialUri,
                onBack = { navController.popBackStack() },
                onOpenDrawer = { isDrawerOpen = true },
                onOpenReader = navigateToReader
            )
        }
    }

    // Right Drawer Menu Overlay
    RightDrawerMenu(
        isOpen = isDrawerOpen,
        currentRoute = currentRoute,
        onClose = { isDrawerOpen = false },
        onNavigate = { route ->
            if (currentRoute != route) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        },
        onOpenUserGuide = { showUserGuideDialog = true },
        onOpenAboutApp = { showAboutAppDialog = true },
    )

    // Dialogs
    if (showUserGuideDialog) {
        UserGuideDialog(
            onDismiss = { showUserGuideDialog = false }
        )
    }

    if (showAboutAppDialog) {
        AboutAppDialog(
            onDismiss = { showAboutAppDialog = false }
        )
    }
}
