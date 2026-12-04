package ru.tinyops.android.multiverse.observability

import android.util.Log
import io.sentry.Breadcrumb
import io.sentry.Sentry
import io.sentry.SentryLevel
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import javax.inject.Inject
import javax.inject.Singleton

/** Logs non-fatal failures to Logcat and forwards unexpected errors to Sentry when enabled. */
@Singleton
class SentryErrorReporter
    @Inject
    constructor() : ErrorReporter {
        override fun reportError(
            tag: String,
            message: String,
            error: Throwable?,
        ) {
            Log.e(tag, message, error)
            if (!Sentry.isEnabled()) return
            if (error != null) {
                Sentry.captureException(error) { scope ->
                    scope.setTag("component", tag)
                    scope.setExtra("message", message)
                }
            } else {
                Sentry.captureMessage("$tag: $message", SentryLevel.ERROR)
            }
        }

        override fun reportWarning(
            tag: String,
            message: String,
            error: Throwable?,
        ) {
            Log.w(tag, message, error)
            if (!Sentry.isEnabled()) return
            val breadcrumb =
                Breadcrumb().apply {
                    level = SentryLevel.WARNING
                    category = tag
                    this.message = message
                    error?.message?.let { setData("error", it) }
                }
            Sentry.addBreadcrumb(breadcrumb)
        }
    }
