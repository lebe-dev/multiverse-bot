package ru.tinyops.android.multiverse.observability

import android.content.Context
import io.sentry.SentryEvent
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Initializes Sentry only when a DSN is configured. Tracing, profiling, screenshots, and
 * view hierarchies stay off, and credential headers are stripped before sending.
 */
object SentryBootstrap {
    private const val FILTERED = "[Filtered]"

    private val enabled = AtomicBoolean(true)

    /** Drops or resumes reporting without re-initializing the SDK. */
    fun setEnabled(value: Boolean) {
        enabled.set(value)
    }

    private val sensitiveHeaders =
        setOf(
            "authorization",
            "cookie",
            "set-cookie",
            "x-csrf-token",
            "x-instagram-ajax",
        )

    fun initialize(
        context: Context,
        dsn: String?,
        environment: String,
        release: String,
    ) {
        if (dsn.isNullOrBlank()) {
            return
        }

        SentryAndroid.init(context) { options ->
            options.dsn = dsn
            options.environment = environment
            options.release = release
            options.isSendDefaultPii = false
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            options.isEnableNdk = false
            options.tracesSampleRate = 0.0
            options.profilesSampleRate = 0.0
            options.beforeSend =
                SentryOptions.BeforeSendCallback { event, _ -> filterEvent(event) }
        }
    }

    internal fun filterEvent(event: SentryEvent): SentryEvent? = if (enabled.get()) scrub(event) else null

    private fun scrub(event: SentryEvent): SentryEvent {
        event.request?.headers?.let { scrubMap(it) }
        event.breadcrumbs?.forEach { breadcrumb ->
            breadcrumb.data?.let { scrubMap(it) }
        }
        event.extras?.let { scrubMap(it) }
        return event
    }

    private fun <V> scrubMap(map: MutableMap<String, V>) {
        @Suppress("UNCHECKED_CAST")
        map.keys
            .filter { it.lowercase() in sensitiveHeaders }
            .forEach { key -> map[key] = FILTERED as V }
    }
}
