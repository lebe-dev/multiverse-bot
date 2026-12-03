package ru.tinyops.android.multiverse.feature.watchers.youtube

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.usecase.watch.WatchError
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpResult
import ru.tinyops.android.multiverse.feature.watchers.FakeCookieMaterializer
import ru.tinyops.android.multiverse.feature.watchers.FakeYtDlpRunner
import java.time.Instant

class YoutubeChannelResolverTest {
    @Test
    fun `recognizes channel ids and page urls`() {
        assertEquals(
            YoutubeChannelInput.Parsed.ChannelId("UCabcdefghijklmnopqrstuv"),
            YoutubeChannelInput.parse("UCabcdefghijklmnopqrstuv"),
        )
        assertEquals(
            YoutubeChannelInput.Parsed.ChannelId("UCabcdefghijklmnopqrstuv"),
            YoutubeChannelInput.parse("https://www.youtube.com/channel/UCabcdefghijklmnopqrstuv/videos"),
        )
        assertEquals(
            YoutubeChannelInput.Parsed.Page("https://www.youtube.com/@MrBeast"),
            YoutubeChannelInput.parse("https://www.youtube.com/@MrBeast"),
        )
        assertEquals(
            YoutubeChannelInput.Parsed.Page("https://www.youtube.com/@MrBeast"),
            YoutubeChannelInput.parse("@MrBeast"),
        )
        assertEquals(
            YoutubeChannelInput.Parsed.Page("https://www.youtube.com/c/SomeChannel"),
            YoutubeChannelInput.parse("https://youtube.com/c/SomeChannel"),
        )
        assertEquals(
            YoutubeChannelInput.Parsed.Unknown,
            YoutubeChannelInput.parse("https://youtube.com/watch?v=abc"),
        )
    }

    @Test
    fun `a direct channel id is validated against the feed`() =
        runTest {
            val resolver =
                resolver(
                    feed = listOf(video("UCabcdefghijklmnopqrstuv", "Resolved Name")),
                )

            val channel = resolver.resolve("UCabcdefghijklmnopqrstuv")

            assertEquals("UCabcdefghijklmnopqrstuv", channel.channelId)
            assertEquals("Resolved Name", channel.channelName)
        }

    @Test
    fun `a failing feed rejects the channel`() =
        runTest {
            val resolver =
                resolver(feedError = IllegalStateException("not found"))

            assertThrows(WatchError.ChannelNotFound::class.java) {
                kotlinx.coroutines.runBlocking { resolver.resolve("UCabcdefghijklmnopqrstuv") }
            }
        }

    @Test
    fun `a handle is resolved through yt-dlp`() =
        runTest {
            val runner = FakeYtDlpRunner(YtDlpResult("UCabcdefghijklmnopqrstuv\nMrBeast\n", "", 0))
            val resolver = resolver(runner = runner)

            val channel = resolver.resolve("@MrBeast")

            assertEquals("UCabcdefghijklmnopqrstuv", channel.channelId)
            assertEquals("MrBeast", channel.channelName)
            assertEquals("https://www.youtube.com/@MrBeast", runner.requests.single().url)
        }

    @Test
    fun `a failed yt-dlp run rejects the channel`() =
        runTest {
            val runner = FakeYtDlpRunner(YtDlpResult("", "ERROR", 1))
            val resolver = resolver(runner = runner)

            assertThrows(WatchError.ChannelNotFound::class.java) {
                kotlinx.coroutines.runBlocking { resolver.resolve("@MrBeast") }
            }
        }

    @Test
    fun `garbage yt-dlp output rejects the channel`() =
        runTest {
            val runner = FakeYtDlpRunner(YtDlpResult("not-a-channel\nName\n", "", 0))
            val resolver = resolver(runner = runner)

            assertThrows(WatchError.ChannelNotFound::class.java) {
                kotlinx.coroutines.runBlocking { resolver.resolve("@MrBeast") }
            }
        }

    private fun resolver(
        feed: List<FeedVideo> = emptyList(),
        feedError: Throwable? = null,
        runner: FakeYtDlpRunner = FakeYtDlpRunner(YtDlpResult("", "", 0)),
    ): YoutubeChannelResolver {
        val fetcher =
            YoutubeFeedFetcher {
                feedError?.let { throw it }
                feed
            }
        return YoutubeChannelResolver(fetcher, runner, FakeCookieMaterializer())
    }

    private fun video(
        channelId: String,
        channelName: String,
    ): FeedVideo =
        FeedVideo(
            videoId = "v1",
            channelId = channelId,
            channelName = channelName,
            title = "Video",
            url = "https://www.youtube.com/watch?v=v1",
            publishedAt = Instant.parse("2026-03-01T00:00:00Z"),
        )
}
