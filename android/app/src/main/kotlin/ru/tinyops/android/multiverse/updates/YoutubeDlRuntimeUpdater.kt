package ru.tinyops.android.multiverse.updates

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.YtDlpChannel
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YoutubeDlInitializer
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpUpdateChannel
import ru.tinyops.android.multiverse.feature.updater.ytdlp.YtDlpRuntimeUpdater
import javax.inject.Inject
import javax.inject.Singleton

/** [YtDlpRuntimeUpdater] over the bundled youtubedl-android stack. */
@Singleton
class YoutubeDlRuntimeUpdater
    @Inject
    constructor(
        private val initializer: YoutubeDlInitializer,
    ) : YtDlpRuntimeUpdater {
        override suspend fun installedVersion(): String? =
            runCatching { initializer.getVersion() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() && it != UNKNOWN_VERSION }

        override suspend fun update(channel: YtDlpChannel): String? =
            try {
                initializer.updateYoutubeDl(channel.toUpdateChannel())
                installedVersion()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                null
            }

        private fun YtDlpChannel.toUpdateChannel(): YtDlpUpdateChannel =
            when (this) {
                YtDlpChannel.STABLE -> YtDlpUpdateChannel.STABLE
                YtDlpChannel.NIGHTLY -> YtDlpUpdateChannel.NIGHTLY
            }

        private companion object {
            const val UNKNOWN_VERSION = "unknown"
        }
    }
