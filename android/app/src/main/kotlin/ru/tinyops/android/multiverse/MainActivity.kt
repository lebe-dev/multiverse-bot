package ru.tinyops.android.multiverse

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.tinyops.android.multiverse.feature.downloader.ui.HomeRoute
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadNotifications
import ru.tinyops.android.multiverse.feature.library.LibraryRoute
import ru.tinyops.android.multiverse.feature.settings.CookieHighlightRequest
import ru.tinyops.android.multiverse.feature.settings.SettingsRoute
import ru.tinyops.android.multiverse.feature.updater.notify.AndroidUpdateNotifier
import ru.tinyops.android.multiverse.feature.watchers.notify.WatcherNotifications
import ru.tinyops.android.multiverse.feature.watchers.ui.WatchersRoute
import ru.tinyops.android.multiverse.ui.navigation.AppDestination
import ru.tinyops.android.multiverse.ui.navigation.LaunchRequest
import ru.tinyops.android.multiverse.ui.navigation.LaunchRequests
import ru.tinyops.android.multiverse.ui.navigation.MultiverseNavHost
import ru.tinyops.android.multiverse.ui.theme.MultiverseTheme
import ru.tinyops.android.multiverse.ui.theme.ShipInterior
import ru.tinyops.android.multiverse.ui.theme.ShipScreenHeader
import ru.tinyops.android.multiverse.ui.theme.SpaceDownloadFlights
import ru.tinyops.android.multiverse.ui.theme.SpaceJobProgress
import ru.tinyops.android.multiverse.ui.theme.SpacePlanet
import ru.tinyops.android.multiverse.ui.theme.SpaceScreenHeader
import ru.tinyops.android.multiverse.ui.theme.SpaceStarfield
import ru.tinyops.android.multiverse.ui.theme.rememberSpaceFlightScene

/** Hosts the app shell with the four top-level destinations. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val launchRequest = MutableStateFlow<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent),
            navigationBarStyle = SystemBarStyle.auto(transparent, transparent),
        )
        super.onCreate(savedInstanceState)
        launchRequest.value = readLaunchRequest(intent)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            MultiverseTheme(darkTheme = darkTheme) {
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    if (darkTheme) SpaceStarfield()
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                    ) {
                        MultiverseApp(
                            appVersion = BuildConfig.VERSION_NAME,
                            gitHash = BuildConfig.GIT_HASH,
                            darkTheme = darkTheme,
                            launchRequest = launchRequest,
                            onLaunchHandled = ::clearLaunchRequest,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchRequest.value = readLaunchRequest(intent)
    }

    private fun clearLaunchRequest() {
        launchRequest.value = null
        intent?.removeExtra(AndroidUpdateNotifier.EXTRA_OPEN_UPDATER)
        intent?.removeExtra(WatcherNotifications.EXTRA_OPEN_WATCHERS)
        intent?.removeExtra(DownloadNotifications.EXTRA_OPEN_LIBRARY)
    }

    private fun readLaunchRequest(intent: Intent?): LaunchRequest? =
        LaunchRequests.from(
            openUpdater = intent?.getBooleanExtra(AndroidUpdateNotifier.EXTRA_OPEN_UPDATER, false) == true,
            openWatchers = intent?.getBooleanExtra(WatcherNotifications.EXTRA_OPEN_WATCHERS, false) == true,
            openLibrary = intent?.getBooleanExtra(DownloadNotifications.EXTRA_OPEN_LIBRARY, false) == true,
        )
}

@Composable
private fun MultiverseApp(
    appVersion: String,
    gitHash: String,
    darkTheme: Boolean,
    launchRequest: StateFlow<LaunchRequest?>,
    onLaunchHandled: () -> Unit,
) {
    val navController = rememberNavController()
    val flightScene = if (darkTheme) rememberSpaceFlightScene() else null
    var openUpdater by rememberSaveable { mutableStateOf(false) }
    var settingsHubResets by remember { mutableStateOf(0) }
    var highlightCookie by remember { mutableStateOf<CookieHighlightRequest?>(null) }
    var cookieHighlightNonce by remember { mutableStateOf(0) }
    val request by launchRequest.collectAsStateWithLifecycle()

    LaunchedEffect(request) {
        request?.let {
            if (it.openUpdater) {
                openUpdater = true
            }
            navController.navigate(it.destination.route) {
                launchSingleTop = true
            }
            onLaunchHandled()
        }
    }

    MultiverseNavHost(
        navController = navController,
        darkTheme = darkTheme,
        onReselect = { destination ->
            if (destination == AppDestination.SETTINGS) settingsHubResets++
        },
    ) { destination, modifier, onChromeVisible ->
        val header: @Composable () -> Unit = {
            val title = stringResource(destination.labelRes)
            if (darkTheme) {
                SpaceScreenHeader(title, destination.spacePlanet())
            } else {
                ShipScreenHeader(title, destination.shipInterior())
            }
        }
        when (destination) {
            AppDestination.DOWNLOAD ->
                HomeRoute(
                    modifier = modifier,
                    header = header,
                    jobProgress = { progress ->
                        if (darkTheme) {
                            SpaceJobProgress(progress)
                        } else {
                            CircularProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.size(36.dp),
                                strokeWidth = 2.5.dp,
                            )
                        }
                    },
                    background = { jobs ->
                        if (flightScene != null) SpaceDownloadFlights(jobs, flightScene)
                    },
                    onOpenCookieSettings = { platform ->
                        cookieHighlightNonce++
                        highlightCookie = CookieHighlightRequest(platform = platform, nonce = cookieHighlightNonce)
                        navController.navigate(AppDestination.SETTINGS.route) {
                            launchSingleTop = true
                        }
                    },
                )
            AppDestination.LIBRARY ->
                LibraryRoute(
                    modifier = modifier,
                    header = header,
                    onChromeVisibilityChanged = onChromeVisible,
                )
            AppDestination.WATCHERS -> WatchersRoute(modifier = modifier, header = header)
            AppDestination.SETTINGS ->
                SettingsRoute(
                    appVersion = appVersion,
                    gitHash = gitHash,
                    modifier = modifier,
                    openUpdater = openUpdater,
                    onUpdaterOpened = { openUpdater = false },
                    resetHubKey = settingsHubResets,
                    highlightCookie = highlightCookie,
                    onHighlightCookieShown = { highlightCookie = null },
                    header = header,
                )
        }
    }
}

private fun AppDestination.spacePlanet(): SpacePlanet =
    when (this) {
        AppDestination.DOWNLOAD -> SpacePlanet.DOWNLOAD
        AppDestination.LIBRARY -> SpacePlanet.LIBRARY
        AppDestination.WATCHERS -> SpacePlanet.WATCHERS
        AppDestination.SETTINGS -> SpacePlanet.SETTINGS
    }

private fun AppDestination.shipInterior(): ShipInterior =
    when (this) {
        AppDestination.DOWNLOAD -> ShipInterior.BRIDGE
        AppDestination.LIBRARY -> ShipInterior.LOUNGE
        AppDestination.WATCHERS -> ShipInterior.OBSERVATORY
        AppDestination.SETTINGS -> ShipInterior.WORKSHOP
    }
