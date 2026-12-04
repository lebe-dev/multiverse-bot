package ru.tinyops.android.multiverse.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import ru.tinyops.android.multiverse.R
import ru.tinyops.android.multiverse.ui.theme.SpaceNavPlanet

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
 * Compact floating bottom navigation shell.
 *
 * The destination content is a parameter so the shell stays independent of the feature
 * modules and can be rendered with lightweight content in tests. Content reports whether its
 * chrome is visible, so a screen can slide the navigation dock away while the user scrolls.
 */
@Composable
fun MultiverseNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    onReselect: (AppDestination) -> Unit = {},
    darkTheme: Boolean = true,
    content: @Composable (AppDestination, Modifier, (Boolean) -> Unit) -> Unit,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destinationContent by rememberUpdatedState(content)
    val currentRoute = backStackEntry?.destination?.route
    val selected = AppDestination.entries.firstOrNull { it.route == currentRoute } ?: AppDestination.DOWNLOAD
    var chromeVisible by remember { mutableStateOf(true) }

    LaunchedEffect(selected) { chromeVisible = true }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        bottomBar = {
            AnimatedVisibility(
                visible = chromeVisible,
                enter =
                    expandVertically(expandFrom = Alignment.Bottom) +
                        slideInVertically(initialOffsetY = { it }) +
                        fadeIn(),
                exit =
                    shrinkVertically(shrinkTowards = Alignment.Bottom) +
                        slideOutVertically(targetOffsetY = { it }) +
                        fadeOut(),
            ) {
                FloatingNavDock(
                    selected = selected,
                    onSelect = { select(navController, it, onReselect) },
                    darkTheme = darkTheme,
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.DOWNLOAD.route,
            modifier =
                Modifier
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .clipToBounds(),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { slideInHorizontally(initialOffsetX = { -it }) },
            popExitTransition = { slideOutHorizontally(targetOffsetX = { it }) },
        ) {
            AppDestination.entries.forEach { destination ->
                composable(destination.route) {
                    destinationContent(destination, Modifier.fillMaxSize()) { chromeVisible = it }
                }
            }
        }
    }
}

@Composable
private fun FloatingNavDock(
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    darkTheme: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val dockPadding = if (darkTheme) 14.dp else 0.dp
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(if (darkTheme) Color.Transparent else scheme.surface)
                .navigationBarsPadding()
                .padding(
                    start = dockPadding,
                    top = if (darkTheme) 4.dp else 0.dp,
                    end = dockPadding,
                    bottom = if (darkTheme) 8.dp else 0.dp,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = if (darkTheme) MaterialTheme.shapes.large else RectangleShape,
            color = if (darkTheme) scheme.surface.copy(alpha = 0.96f) else scheme.surface,
            contentColor = scheme.onSurface,
            border = if (darkTheme) BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.45f)) else null,
            tonalElevation = if (darkTheme) 2.dp else 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppDestination.entries.forEach { destination ->
                    FloatingNavItem(
                        destination = destination,
                        isSelected = destination == selected,
                        darkTheme = darkTheme,
                        onClick = { onSelect(destination) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    destination: AppDestination,
    isSelected: Boolean,
    darkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconTint =
        if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    val labelColor = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier =
            modifier
                .clip(CircleShape)
                .semantics { this.selected = isSelected }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Tab,
                    onClick = onClick,
                )
                .padding(vertical = 4.dp)
                .testTag("nav_${destination.route}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.width(58.dp).height(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                if (darkTheme) {
                    SpaceNavPlanet()
                } else {
                    Box(
                        Modifier
                            .size(width = 50.dp, height = 27.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    )
                }
            }
            Icon(
                imageVector = destination.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = stringResource(destination.labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun select(
    navController: NavHostController,
    destination: AppDestination,
    onReselect: (AppDestination) -> Unit,
) {
    if (navController.currentDestination?.route == destination.route) {
        onReselect(destination)
        return
    }
    navController.navigate(destination.route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
