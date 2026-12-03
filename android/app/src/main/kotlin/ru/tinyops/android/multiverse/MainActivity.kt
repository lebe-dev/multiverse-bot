package ru.tinyops.android.multiverse

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.feature.downloader.ui.HomeRoute
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadNotifications
import ru.tinyops.android.multiverse.feature.library.LibraryRoute
import ru.tinyops.android.multiverse.feature.settings.SettingsRoute
import ru.tinyops.android.multiverse.feature.updater.notify.AndroidUpdateNotifier
import ru.tinyops.android.multiverse.feature.watchers.notify.WatcherNotifications
import ru.tinyops.android.multiverse.feature.watchers.ui.WatchersRoute
import ru.tinyops.android.multiverse.ui.navigation.AppDestination
import ru.tinyops.android.multiverse.ui.navigation.LaunchRequest
import ru.tinyops.android.multiverse.ui.navigation.LaunchRequests
import ru.tinyops.android.multiverse.ui.navigation.MultiverseNavHost
import ru.tinyops.android.multiverse.ui.theme.MultiverseTheme
import javax.inject.Inject

/** Hosts the app shell with the four top-level destinations. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository

    private val launchRequest = MutableStateFlow<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        launchRequest.value = readLaunchRequest(intent)
        setContent {
            val appSettings by settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            MultiverseTheme(
                themeMode = appSettings.themeMode,
                dynamicColor = appSettings.dynamicColor,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    MultiverseApp(
                        appVersion = BuildConfig.VERSION_NAME,
                        gitHash = BuildConfig.GIT_HASH,
                        launchRequest = launchRequest,
                        onLaunchHandled = { launchRequest.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchRequest.value = readLaunchRequest(intent)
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
    launchRequest: StateFlow<LaunchRequest?>,
    onLaunchHandled: () -> Unit,
) {
    val navController = rememberNavController()
    var openUpdater by rememberSaveable { mutableStateOf(false) }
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

    MultiverseNavHost(navController = navController) { destination, modifier ->
        when (destination) {
            AppDestination.DOWNLOAD -> HomeRoute(modifier)
            AppDestination.LIBRARY -> LibraryRoute(modifier)
            AppDestination.WATCHERS -> WatchersRoute(modifier)
            AppDestination.SETTINGS ->
                SettingsRoute(
                    appVersion = appVersion,
                    gitHash = gitHash,
                    modifier = modifier,
                    openUpdater = openUpdater,
                    onUpdaterOpened = { openUpdater = false },
                )
        }
    }
}
