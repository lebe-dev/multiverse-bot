package ru.tinyops.android.multiverse.feature.downloader.pipeline

import io.sentry.Sentry
import ru.tinyops.android.multiverse.core.usecase.download.DownloadErrorReporter
import javax.inject.Inject

/** Sends unexpected download failures to the app-wide Sentry client. */
class SentryDownloadErrorReporter
    @Inject
    constructor() : DownloadErrorReporter {
        override fun capture(error: Throwable) {
            if (Sentry.isEnabled()) Sentry.captureException(error)
        }
    }
