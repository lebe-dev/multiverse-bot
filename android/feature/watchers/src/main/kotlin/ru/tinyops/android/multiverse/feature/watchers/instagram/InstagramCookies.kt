package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File

internal suspend fun materializeInstagramCookies(
    cookies: CookieMaterializer,
    errorReporter: ErrorReporter,
    tag: String,
): File? =
    try {
        cookies.materialize(Platform.INSTAGRAM)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        errorReporter.reportWarning(tag, "failed to materialize instagram cookies", error)
        null
    }
