package ru.tinyops.android.multiverse.core.usecase.download

import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.ThreadsEngine
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine

/** A downloader backend in fan-out order. */
enum class DownloadBackendKind {
    LOVETHREADS,
    THREADS_ANDROID,
    THREADS_DIRECT,
    GIPHY,
    REDDIT,
    INSTAGRAM,
    SAVEVIDS,
    YTDLP,
}

/**
 * Backend registration order for the current settings.
 *
 * Mirrors the bot wiring: the Threads engine comes first, then GIPHY, Reddit, and the native
 * Instagram scraper, the optional savevids engine sits before yt-dlp.
 */
object DownloadBackendPlanner {
    fun plan(settings: AppSettings): List<DownloadBackendKind> =
        buildList {
            when (settings.threadsEngine) {
                ThreadsEngine.LOVETHREADS -> add(DownloadBackendKind.LOVETHREADS)
                ThreadsEngine.ANDROID -> {
                    add(DownloadBackendKind.THREADS_ANDROID)
                    add(DownloadBackendKind.THREADS_DIRECT)
                }
                ThreadsEngine.DEFAULT -> add(DownloadBackendKind.THREADS_DIRECT)
            }
            add(DownloadBackendKind.GIPHY)
            add(DownloadBackendKind.REDDIT)
            add(DownloadBackendKind.INSTAGRAM)
            if (settings.youtubeEngine == YouTubeEngine.SAVEVIDS) {
                add(DownloadBackendKind.SAVEVIDS)
            }
            add(DownloadBackendKind.YTDLP)
        }
}
