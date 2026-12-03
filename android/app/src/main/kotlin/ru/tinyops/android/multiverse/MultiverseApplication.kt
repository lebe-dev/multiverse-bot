package ru.tinyops.android.multiverse

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import ru.tinyops.android.multiverse.observability.SentryBootstrap

@HiltAndroidApp
class MultiverseApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SentryBootstrap.initialize(
            context = this,
            dsn = BuildConfig.SENTRY_DSN,
            environment = if (BuildConfig.DEBUG) "debug" else "release",
            release = "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.GIT_HASH}",
        )
    }
}
