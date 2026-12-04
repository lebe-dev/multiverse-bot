package ru.tinyops.android.multiverse.feature.downloader.pipeline

import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.usecase.download.DownloadErrorReporter
import javax.inject.Inject

/** Sends unexpected download failures to the app-wide [ErrorReporter]. */
class SentryDownloadErrorReporter
    @Inject
    constructor(
        private val errorReporter: ErrorReporter,
    ) : DownloadErrorReporter {
        override fun capture(error: Throwable) {
            errorReporter.reportError("DownloadService", error.message ?: error.javaClass.simpleName, error)
        }
    }
