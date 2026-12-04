package ru.tinyops.android.multiverse.updates

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.YtDlpChannel
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YoutubeDlInitializer
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpUpdateChannel
import ru.tinyops.android.multiverse.feature.updater.ytdlp.YtDlpRuntimeUpdater
import javax.inject.Inject
import javax.inject.Singleton

/** [YtDlpRuntimeUpdater] over the bundled youtubedl-android stack. */
@Singleton
class YoutubeDlRuntimeUpdater internal constructor(
    private val readVersion: suspend () -> String,
    private val performUpdate: suspend (YtDlpUpdateChannel) -> Unit,
    private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
) : YtDlpRuntimeUpdater {
    @Inject
    constructor(
        initializer: YoutubeDlInitializer,
        errorReporter: ErrorReporter,
    ) : this(
        readVersion = initializer::getVersion,
        performUpdate = { channel -> initializer.updateYoutubeDl(channel) },
        errorReporter = errorReporter,
    )

    override suspend fun installedVersion(): String? =
        try {
            readVersion().takeIf { it.isNotBlank() && it != UNKNOWN_VERSION }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            errorReporter.reportWarning(TAG, "failed to read yt-dlp version", error)
            null
        }

    override suspend fun update(channel: YtDlpChannel): String? =
        try {
            performUpdate(channel.toUpdateChannel())
            installedVersion()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            errorReporter.reportError(TAG, "failed to update yt-dlp ($channel)", error)
            null
        }

    private fun YtDlpChannel.toUpdateChannel(): YtDlpUpdateChannel =
        when (this) {
            YtDlpChannel.STABLE -> YtDlpUpdateChannel.STABLE
            YtDlpChannel.NIGHTLY -> YtDlpUpdateChannel.NIGHTLY
        }

    private companion object {
        const val TAG = "YoutubeDlRuntime"
        const val UNKNOWN_VERSION = "unknown"
    }
}
