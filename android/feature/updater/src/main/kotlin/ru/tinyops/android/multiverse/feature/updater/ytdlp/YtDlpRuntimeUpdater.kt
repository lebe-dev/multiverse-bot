package ru.tinyops.android.multiverse.feature.updater.ytdlp

import ru.tinyops.android.multiverse.core.domain.YtDlpChannel

/**
 * Runtime update hooks of the bundled yt-dlp package.
 *
 * The implementation lives next to the extractor stack; the Settings screen talks to this
 * interface so the updater module stays free of the native toolchain.
 */
interface YtDlpRuntimeUpdater {
    /** Currently bundled yt-dlp version, or null when it cannot be read. */
    suspend fun installedVersion(): String?

    /** Updates the package on [channel] and returns the new version, or null on failure. */
    suspend fun update(channel: YtDlpChannel): String?
}
