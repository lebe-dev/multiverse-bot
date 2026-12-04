@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.watchers.youtube

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.usecase.watch.ResolvedChannel
import ru.tinyops.android.multiverse.core.usecase.watch.WatchError
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProcessRunner
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpRequest
import java.io.File
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeChannelResolver as YoutubeChannelPort
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher as YoutubeFeedPort

/** Extracts a channel id or a channel page URL from user input. */
internal object YoutubeChannelInput {
    private val channelId = Regex("^UC[a-zA-Z0-9_-]{22}$")
    private val channelUrl = Regex("""youtube\.com/channel/(UC[a-zA-Z0-9_-]{22})""")
    private val handleUrl = Regex("""youtube\.com/@([a-zA-Z0-9_.\-]+)""")
    private val customUrl = Regex("""youtube\.com/c/([a-zA-Z0-9_.\-]+)""")

    sealed interface Parsed {
        data class ChannelId(val value: String) : Parsed

        data class Page(val url: String) : Parsed

        data object Unknown : Parsed
    }

    fun parse(input: String): Parsed {
        val value = input.trim()
        if (channelId.matches(value)) return Parsed.ChannelId(value)
        channelUrl.find(value)?.groupValues?.get(1)?.let { return Parsed.ChannelId(it) }
        handleUrl.find(value)?.groupValues?.get(1)?.let { return Parsed.Page("https://www.youtube.com/@$it") }
        if (value.startsWith('@')) {
            val handle = value.removePrefix("@")
            if (handle.isNotBlank()) return Parsed.Page("https://www.youtube.com/@$handle")
        }
        customUrl.find(value)?.groupValues?.get(1)?.let { return Parsed.Page("https://www.youtube.com/c/$it") }
        return Parsed.Unknown
    }
}

/** Resolves channel ids, channel URLs, handles, and custom URLs to a channel id and name. */
class YoutubeChannelResolver(
    private val fetcher: YoutubeFeedPort,
    private val runner: YtDlpProcessRunner,
    private val cookies: CookieMaterializer,
) : YoutubeChannelPort {
    override suspend fun resolve(input: String): ResolvedChannel =
        when (val parsed = YoutubeChannelInput.parse(input)) {
            is YoutubeChannelInput.Parsed.ChannelId -> validateAndName(parsed.value)
            is YoutubeChannelInput.Parsed.Page -> resolveViaYtDlp(parsed.url)
            YoutubeChannelInput.Parsed.Unknown -> throw WatchError.ChannelNotFound()
        }

    @Suppress("ThrowsCount")
    private suspend fun validateAndName(channelId: String): ResolvedChannel {
        val videos =
            try {
                fetcher.fetchFeed(channelId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: WatchError.ChannelNotFound) {
                throw error
            } catch (error: Exception) {
                throw WatchError.ChannelNotFound(error)
            }
        val name = videos.firstOrNull()?.channelName?.takeIf { it.isNotBlank() } ?: channelId
        return ResolvedChannel(channelId, name)
    }

    private suspend fun resolveViaYtDlp(url: String): ResolvedChannel {
        val arguments =
            mutableListOf(
                "--print",
                "playlist_channel_id",
                "--print",
                "playlist_channel",
                "--playlist-items",
                "1",
                "--no-warnings",
                "--flat-playlist",
            )
        cookieFile()?.let { file ->
            arguments += "--cookies"
            arguments += file.absolutePath
        }
        val result = runner.execute(YtDlpRequest(url = url, rawArguments = arguments))
        if (!result.isSuccess) throw WatchError.ChannelNotFound()

        val lines = result.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val id = lines.firstOrNull()
        if (id == null || !id.startsWith("UC")) throw WatchError.ChannelNotFound()
        val name = lines.getOrNull(1)?.takeIf { it.isNotBlank() } ?: id
        return ResolvedChannel(id, name)
    }

    private suspend fun cookieFile(): File? =
        try {
            cookies.materialize(Platform.YOUTUBE)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            null
        }
}
