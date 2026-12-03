package ru.tinyops.android.multiverse

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.feature.library.retention.RetentionMaintenance
import ru.tinyops.android.multiverse.feature.updater.cache.UpdateCacheCleaner
import ru.tinyops.android.multiverse.feature.updater.work.UpdateScheduler
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduler
import ru.tinyops.android.multiverse.observability.SentryBootstrap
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
        startupScope.launch { runCatching { updateCacheCleaner.onStartup() } }
        startupScope.launch { runCatching { retentionMaintenance.onAppStart() } }
        startupScope.launch { runCatching { watcherScheduler.syncCurrent() } }
        startupScope.launch {
            runCatching {
                updateScheduler.syncCurrent(settings)
                updateScheduler.observe(settings)
            }
        }
        startupScope.launch {
            settings.settings.collect { current -> SentryBootstrap.setEnabled(current.sentryEnabled) }
        }
    }
}
