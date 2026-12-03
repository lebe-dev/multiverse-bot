@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.StoryMedia
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProcessRunner
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpRequest
import java.io.File
import java.io.IOException
import java.util.UUID

/** Lists and downloads Instagram stories through the bundled yt-dlp. */
class InstagramStoryFetcher(
    private val runner: YtDlpProcessRunner,
    private val cookies: CookieMaterializer,
    private val workDirectory: File,
) : StoryFetcher {
    override suspend fun fetchStoryIds(username: String): List<StoryItem> {
        val arguments = mutableListOf("--flat-playlist", "-J", "--no-warnings")
        addCookieArgument(arguments)
        val result = runner.execute(YtDlpRequest(url = storiesUrl(username), rawArguments = arguments))
        if (!result.isSuccess) throw IOException("yt-dlp fetch stories for @$username failed")
        return InstagramJson.parseStoryPlaylist(result.stdout, username)
    }

    override suspend fun downloadStory(
        username: String,
        storyId: String,
    ): StoryMedia {
        val directory = File(workDirectory, "story-$storyId-${UUID.randomUUID()}")
        directory.mkdirs()
        val template = File(directory, "%(id)s.%(ext)s").absolutePath
        val arguments =
            mutableListOf(
                "--match-filter",
                "id=$storyId",
                "--no-warnings",
                "-o",
                template,
            )
        addCookieArgument(arguments)
        val result = runner.execute(YtDlpRequest(url = storiesUrl(username), rawArguments = arguments))
        if (!result.isSuccess) {
            directory.deleteRecursively()
            throw IOException("yt-dlp download story $storyId failed")
        }

        val files = directory.listFiles()?.sortedBy { it.name }.orEmpty()
        val file = InstagramMediaFiles.findFileById(files, storyId)
        if (file == null) {
            directory.deleteRecursively()
            throw IOException("no files downloaded for story $storyId")
        }
        return StoryMedia(
            storyId = storyId,
            username = username,
            filePath = file.absolutePath,
            type = InstagramMediaFiles.detectMediaType(file.name),
            size = file.length(),
        )
    }

    private suspend fun addCookieArgument(arguments: MutableList<String>) {
        val file =
            try {
                cookies.materialize(Platform.INSTAGRAM)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                null
            }
        if (file != null) {
            arguments += "--cookies"
            arguments += file.absolutePath
        }
    }

    private fun storiesUrl(username: String) = "https://www.instagram.com/stories/$username/"
}
