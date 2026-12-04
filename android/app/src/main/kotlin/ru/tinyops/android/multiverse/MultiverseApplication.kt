package ru.tinyops.android.multiverse

import android.app.Application
import android.app.UiModeManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import ru.tinyops.android.multiverse.feature.library.retention.RetentionMaintenance
import ru.tinyops.android.multiverse.feature.updater.cache.UpdateCacheCleaner
import ru.tinyops.android.multiverse.feature.updater.work.UpdateScheduler
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduler
import ru.tinyops.android.multiverse.observability.SentryBootstrap
import ru.tinyops.android.multiverse.share.ShareTargets
import javax.inject.Inject

@HiltAndroidApp
class MultiverseApplication :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var retentionMaintenance: RetentionMaintenance

    @Inject
    lateinit var watcherScheduler: WatcherScheduler

    @Inject
    lateinit var updateScheduler: UpdateScheduler

    @Inject
    lateinit var updateCacheCleaner: UpdateCacheCleaner

    @Inject
    lateinit var errorReporter: ErrorReporter

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() =
            Configuration.Builder()
                .setWorkerFactory(workerFactory)
                .build()

    override fun onCreate() {
        super.onCreate()
        SentryBootstrap.initialize(
            context = this,
            dsn = BuildConfig.SENTRY_DSN,
            environment = if (BuildConfig.DEBUG) "debug" else "release",
            release = "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.GIT_HASH}",
        )
        launchStartupTask("theme-settings-observer") { observeTheme() }
        launchStartupTask("update-cache-cleanup") { updateCacheCleaner.onStartup() }
        launchStartupTask("share-target") { ShareTargets.publish(this@MultiverseApplication) }
        launchStartupTask("retention-maintenance") { retentionMaintenance.onAppStart() }
        launchStartupTask("watcher-scheduler-sync") { watcherScheduler.syncCurrent() }
        launchStartupTask("update-scheduler") {
            updateScheduler.syncCurrent(settings)
            updateScheduler.observe(settings)
        }
        launchStartupTask("sentry-settings-observer") {
            settings.settings.collect { current -> SentryBootstrap.setEnabled(current.sentryEnabled) }
        }
    }

    private suspend fun observeTheme() {
        val uiModeManager = getSystemService(UiModeManager::class.java) ?: return
        settings.settings.map { it.themeMode }.distinctUntilChanged().collect { mode ->
            val nightMode =
                when (mode) {
                    ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                }
            uiModeManager.setApplicationNightMode(nightMode)
        }
    }

    private fun launchStartupTask(
        name: String,
        block: suspend () -> Unit,
    ) {
        startupScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                errorReporter.reportError(TAG, "startup task '$name' failed", error)
            }
        }
    }

    private companion object {
        const val TAG = "MultiverseApp"
    }
}
