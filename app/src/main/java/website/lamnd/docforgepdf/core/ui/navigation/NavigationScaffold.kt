package website.lamnd.docforgepdf.core.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import website.lamnd.docforgepdf.ui.editor.EditorScreen
import website.lamnd.docforgepdf.ui.organizer.OrganizerScreen
import website.lamnd.docforgepdf.ui.scanner.ScannerScreen
import website.lamnd.docforgepdf.ui.splitmerge.MergeScreen
import website.lamnd.docforgepdf.ui.splitmerge.SplitMergeScreen
import website.lamnd.docforgepdf.ui.splitmerge.SplitScreen

@Composable
fun NavigationScaffold(
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavRoute.bottomNavItems.forEach { item ->
                    val selected = currentRoute == item.route ||
                            (item.route == NavRoute.SplitMerge.route && (currentRoute == NavRoute.Merge.route || currentRoute == NavRoute.Split.route))
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (currentRoute != item.route) {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.title
                            )
                        },
                        label = {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = NavRoute.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(NavRoute.Home.route) {
                PlaceholderScreen(title = "Home", subtitle = "Recent Files & Quick Actions")
            }
            composable(NavRoute.Scanner.route) {
                ScannerScreen()
            }
            composable(NavRoute.Organizer.route) {
                OrganizerScreen()
            }
            composable(NavRoute.SplitMerge.route) {
                SplitMergeScreen(
                    onNavigateToMerge = { navController.navigate(NavRoute.Merge.route) },
                    onNavigateToSplit = { navController.navigate(NavRoute.Split.route) }
                )
            }
            composable(NavRoute.Merge.route) {
                MergeScreen(onBack = { navController.popBackStack() })
            }
            composable(NavRoute.Split.route) {
                SplitScreen(onBack = { navController.popBackStack() })
            }
            composable(NavRoute.Converter.route) {
                PlaceholderScreen(title = "Converter", subtitle = "Convert Images, Text & Office Docs to PDF")
            }
            composable(NavRoute.Editor.route) {
                EditorScreen()
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, subtitle: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
