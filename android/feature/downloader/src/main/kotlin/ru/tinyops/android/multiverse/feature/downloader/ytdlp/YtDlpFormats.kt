package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import ru.tinyops.android.multiverse.core.domain.Quality

/** Highest available MP4 quality with an M4A audio track. */
internal const val FORMAT_BEST = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best"

/** Best audio-only stream, preferring M4A. */
internal const val FORMAT_AUDIO = "bestaudio[ext=m4a]/bestaudio"

/** Returns the yt-dlp format selector for the requested output. */
internal fun selectorFor(format: YtDlpFormat): String =
    when (format) {
        is YtDlpFormat.Video -> qualityFormat(format.quality)
        YtDlpFormat.Best -> FORMAT_BEST
        YtDlpFormat.Audio -> FORMAT_AUDIO
    }

/** Returns the selector capped at the requested quality, best for [Quality.BEST]. */
internal fun qualityFormat(quality: Quality): String =
    when (quality) {
        Quality.P360 -> formatUpTo(360)
        Quality.P480 -> formatUpTo(480)
        Quality.P1080 -> formatUpTo(1080)
        Quality.BEST -> FORMAT_BEST
        Quality.P720 -> formatUpTo(720)
    }

/**
 * Builds a selector capped at the given size.
 *
 * The cap is checked against width as well as height: vertical media is 720x1280, so a
 * height-only cap rejects every format. Platforms that serve progressive MP4s with unknown
 * resolution need the unfiltered fallbacks at the end. H.264 is preferred because it plays
 * everywhere; other codecs are accepted only as a last resort.
 */
internal fun formatUpTo(maxSize: Int): String =
    listOf(
        "bestvideo[height<=$maxSize][ext=mp4][vcodec^=avc1]+bestaudio[ext=m4a]",
        "bestvideo[width<=$maxSize][ext=mp4][vcodec^=avc1]+bestaudio[ext=m4a]",
        "best[height<=$maxSize][ext=mp4]",
        "best[width<=$maxSize][ext=mp4]",
        "best[ext=mp4]",
        "bestvideo[height<=$maxSize]+bestaudio",
        "bestvideo[width<=$maxSize]+bestaudio",
        "best",
    ).joinToString("/")

/** Rewrites threads.com links to threads.net, which extractors expect. */
internal fun normalizeUrl(url: String): String = url.replace("threads.com/", "threads.net/")
