package ru.tinyops.android.multiverse.ui.navigation

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import ru.tinyops.android.multiverse.R

/** Top-level destinations of the app shell. */
enum class AppDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    DOWNLOAD("download", R.string.app_nav_download, Icons.Rounded.Download),
    LIBRARY("library", R.string.app_nav_library, Icons.Rounded.VideoLibrary),
    WATCHERS("watchers", R.string.app_nav_watchers, Icons.Rounded.NotificationsActive),
    SETTINGS("settings", R.string.app_nav_settings, Icons.Rounded.Settings),
}

/**
 * Bottom navigation shell.
 *
 * The destination content is a parameter so the shell stays independent of the feature
 * modules and can be rendered with lightweight content in tests.
 */
@Composable
fun MultiverseNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    content: @Composable (AppDestination, Modifier) -> Unit,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val selected = AppDestination.entries.firstOrNull { it.route == currentRoute } ?: AppDestination.DOWNLOAD

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                AppDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = destination == selected,
                        onClick = { select(navController, destination) },
                        icon = {
                            Icon(imageVector = destination.icon, contentDescription = null)
                        },
                        label = { Text(stringResource(destination.labelRes)) },
                        modifier = Modifier.testTag("nav_${destination.route}"),
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.DOWNLOAD.route,
            modifier =
                Modifier
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
        ) {
            AppDestination.entries.forEach { destination ->
                composable(destination.route) {
                    content(destination, Modifier.fillMaxSize())
                }
            }
        }
    }
}

private fun select(
    navController: NavHostController,
    destination: AppDestination,
) {
    if (navController.currentDestination?.route == destination.route) {
        return
    }
    navController.navigate(destination.route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
