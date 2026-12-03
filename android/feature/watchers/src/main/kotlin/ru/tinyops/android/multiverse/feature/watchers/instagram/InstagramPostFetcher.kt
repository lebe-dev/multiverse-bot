@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.Platform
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
        val cookieFile =
            try {
                cookies.materialize(Platform.INSTAGRAM)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                null
            }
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
