package ru.tinyops.android.multiverse.core.domain

/**
 * Reports non-fatal errors and warnings from use cases, workers, and UI state holders.
 *
 * Implementations log locally and forward unexpected failures to crash reporting when enabled.
 */
interface ErrorReporter {
    /** Records an unexpected failure that should be logged and reported to crash tracking. */
    fun reportError(
        tag: String,
        message: String,
        error: Throwable? = null,
    )

    /** Records a recoverable condition in local logs and breadcrumbs without creating an issue. */
    fun reportWarning(
        tag: String,
        message: String,
        error: Throwable? = null,
    )

    companion object {
        /** No-op reporter for tests and standalone callers. */
        val NOOP: ErrorReporter =
            object : ErrorReporter {
                override fun reportError(
                    tag: String,
                    message: String,
                    error: Throwable?,
                ) = Unit

                override fun reportWarning(
                    tag: String,
                    message: String,
                    error: Throwable?,
                ) = Unit
            }
    }
}
