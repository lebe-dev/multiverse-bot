package ru.tinyops.android.multiverse.feature.watchers.instagram

import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProcessRunner
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpRequest
import java.io.IOException

/** Lists the recent posts of an Instagram profile through the bundled yt-dlp. */
class InstagramPostFetcher(
    private val runner: YtDlpProcessRunner,
    private val cookies: CookieMaterializer,
    private val limit: Int = DEFAULT_LIMIT,
    private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
) : PostFetcher {
    override suspend fun fetchPosts(username: String): List<PostItem> {
        val arguments =
            mutableListOf(
                "--flat-playlist",
                "-J",
                "--no-warnings",
                "--playlist-end",
                limit.toString(),
            )
        val cookieFile = materializeInstagramCookies(cookies, errorReporter, "InstagramPostFetcher")
        if (cookieFile != null) {
            arguments += "--cookies"
            arguments += cookieFile.absolutePath
        }
        val url = "https://www.instagram.com/$username/"
        val result = runner.execute(YtDlpRequest(url = url, rawArguments = arguments))
        if (!result.isSuccess) throw IOException("yt-dlp fetch posts for @$username failed")
        return InstagramJson.parsePostPlaylist(result.stdout, username)
    }

    companion object {
        const val DEFAULT_LIMIT = 20
    }
}
