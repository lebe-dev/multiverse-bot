package ru.tinyops.android.multiverse.core.usecase.transfer

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.ExportCodec
import ru.tinyops.android.multiverse.core.domain.ExportData
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.ImportResult
import ru.tinyops.android.multiverse.core.domain.InstagramSubExport
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsExport
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.UnsupportedExportVersionException
import ru.tinyops.android.multiverse.core.domain.YoutubeSubExport
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertFailsWith

class TransferServiceTest {
    private val youtube = FakeTransferYoutubeStore()
    private val stories = FakeTransferStoryStore()
    private val posts = FakeTransferPostStore()
    private val settings = FakeSettingsRepository()
    private val feed = FakeYoutubeFeed()
    private val storySource = FakeStorySource()
    private val postSource = FakePostSource()
    private val clock: Clock = Clock.fixed(Instant.parse("2026-03-01T12:00:00Z"), ZoneOffset.UTC)

    private fun service(): TransferService =
        TransferService(youtube, stories, posts, settings, feed, storySource, postSource, clock)

    @Test
    fun `export collects subscriptions and settings`() =
        runTest {
            youtube.addSubscription("UC123", "Channel A")
            youtube.addSubscription("UC456", "Channel B")
            stories.addSubscription("natgeo")
            posts.addSubscription("nasa")
            settings.update(AppSettings(defaultQuality = Quality.P1080, includeCaptionOnShare = true))

            val data = service().exportData()

            assertEquals(1, data.version)
            assertEquals(listOf("UC123", "UC456"), data.youtubeSubscriptions.map { it.channelId })
            assertEquals(listOf("Channel A", "Channel B"), data.youtubeSubscriptions.map { it.channelName })
            assertEquals(listOf("natgeo"), data.instagramStorySubscriptions.map { it.username })
            assertEquals(listOf("nasa"), data.instagramPostSubscriptions.map { it.username })
            assertEquals(SettingsExport(quality = "1080p", caption = true), data.settings)
        }

    @Test
    fun `export of an empty account has empty lists and settings`() =
        runTest {
            val data = service().exportData()

            assertTrue(data.youtubeSubscriptions.isEmpty())
            assertTrue(data.instagramStorySubscriptions.isEmpty())
            assertTrue(data.instagramPostSubscriptions.isEmpty())
            assertEquals(SettingsExport(quality = "720p", caption = true), data.settings)
        }

    @Test
    fun `exported_at is an rfc3339 utc timestamp`() =
        runTest {
            val data = service().exportData()

            assertEquals("2026-03-01T12:00:00Z", data.exportedAt)
            assertEquals(Instant.parse(data.exportedAt), clock.instant())
        }

    @Test
    fun `export json uses the v1 wire schema`() =
        runTest {
            youtube.addSubscription("UC123", "Channel A")
            stories.addSubscription("natgeo")

            val payload = ExportCodec.json.parseToJsonElement(service().exportJson()).jsonObject

            assertEquals(
                setOf(
                    "version",
                    "exported_at",
                    "youtube_subscriptions",
                    "instagram_story_subscriptions",
                    "instagram_post_subscriptions",
                    "settings",
                ),
                payload.keys,
            )
            assertEquals(1, payload.getValue("version").jsonPrimitive.int)
            assertEquals(
                setOf("channel_id", "channel_name"),
                payload.getValue("youtube_subscriptions").jsonArray[0].jsonObject.keys,
            )
            assertEquals(
                setOf("username"),
                payload.getValue("instagram_story_subscriptions").jsonArray[0].jsonObject.keys,
            )
            assertEquals(setOf("quality", "caption"), payload.getValue("settings").jsonObject.keys)
        }

    @Test
    fun `import adds subscriptions and seeds seen items`() =
        runTest {
            feed.items = listOf(FeedVideo("v1", "UC123", "Test", "Video", "", Instant.EPOCH))
            storySource.items = listOf(StoryItem("s1", "natgeo", Instant.EPOCH))
            postSource.items = listOf(PostItem("p1", "nasa", "Post", "", Instant.EPOCH))
            settings.update(AppSettings(instagramWatchersEnabled = true))

            val data = importOf(youtube = listOf("UC123"), story = "natgeo", post = "nasa")

            val result = service().importData(data)

            assertEquals(ImportResult(youtubeAdded = 1, storiesAdded = 1, postsAdded = 1), result)
            assertTrue(youtube.hasSeenVideo("UC123", "v1"))
            assertTrue(stories.hasSeenStory("natgeo", "s1"))
            assertTrue(posts.hasSeenPost("nasa", "p1"))
        }

    @Test
    fun `import skips duplicates`() =
        runTest {
            youtube.addSubscription("UC123", "Test")
            stories.addSubscription("natgeo")
            posts.addSubscription("nasa")

            val result =
                service().importData(importOf(youtube = listOf("UC123"), story = "natgeo", post = "nasa"))

            assertEquals(ImportResult(youtubeSkipped = 1, storiesSkipped = 1, postsSkipped = 1), result)
            assertTrue(feed.fetchedChannels.isEmpty())
            assertTrue(storySource.fetchedUsernames.isEmpty())
            assertTrue(postSource.fetchedUsernames.isEmpty())
        }

    @Test
    fun `import counts mixed results`() =
        runTest {
            youtube.addSubscription("UC123", "Old")
            youtube.fail("UC999")

            val result =
                service().importData(
                    importOf(youtube = listOf("UC123", "UC456", "UC999")),
                )

            assertEquals(1, result.youtubeAdded)
            assertEquals(1, result.youtubeSkipped)
            assertEquals(1, result.youtubeFailed)
            assertEquals(listOf("UC456"), feed.fetchedChannels)
        }

    @Test
    fun `import rejects an unsupported version`() =
        runTest {
            val data = ExportData(version = 99, exportedAt = "2026-03-01T12:00:00Z")

            val error = assertFailsWith<UnsupportedExportVersionException> { service().importData(data) }

            assertEquals("unsupported export version: 99", error.message)
            assertTrue(youtube.subscriptions().isEmpty())
        }

    @Test
    fun `import json rejects a missing version`() =
        runTest {
            val payload = """{"exported_at":"2026-03-01T12:00:00Z"}"""

            val error = assertFailsWith<UnsupportedExportVersionException> { service().importJson(payload) }

            assertEquals("unsupported export version: 0", error.message)
        }

    @Test
    fun `import json rejects malformed json`() =
        runTest {
            assertFailsWith<InvalidBackupException> { service().importJson("not json") }
        }

    @Test
    fun `import json rejects a non object document`() =
        runTest {
            assertFailsWith<InvalidBackupException> { service().importJson("[]") }
        }

    @Test
    fun `import applies settings when present`() =
        runTest {
            settings.update(AppSettings(defaultQuality = Quality.P360, includeCaptionOnShare = false))

            val data = ExportData(exportedAt = "2026-03-01T12:00:00Z", settings = SettingsExport("1080p", true))
            val result = service().importData(data)

            assertTrue(result.settingsApplied)
            assertEquals(Quality.P1080, settings.current().defaultQuality)
            assertTrue(settings.current().includeCaptionOnShare)
        }

    @Test
    fun `import keeps settings when the document has none`() =
        runTest {
            settings.update(AppSettings(defaultQuality = Quality.P360, includeCaptionOnShare = false))

            val result = service().importData(ExportData(exportedAt = "2026-03-01T12:00:00Z"))

            assertFalse(result.settingsApplied)
            assertEquals(Quality.P360, settings.current().defaultQuality)
            assertFalse(settings.current().includeCaptionOnShare)
        }

    @Test
    fun `import maps an unknown quality to the default`() =
        runTest {
            val data = ExportData(exportedAt = "2026-03-01T12:00:00Z", settings = SettingsExport("240p", false))

            assertTrue(service().importData(data).settingsApplied)
            assertEquals(Quality.P720, settings.current().defaultQuality)
        }

    @Test
    fun `import skips instagram seeding when disabled`() =
        runTest {
            val result = service().importData(importOf(story = "natgeo", post = "nasa"))

            assertEquals(1, result.storiesAdded)
            assertEquals(1, result.postsAdded)
            assertTrue(storySource.fetchedUsernames.isEmpty())
            assertTrue(postSource.fetchedUsernames.isEmpty())
        }

    @Test
    fun `import seeds instagram when enabled`() =
        runTest {
            settings.update(AppSettings(instagramWatchersEnabled = true))

            service().importData(importOf(story = "natgeo", post = "nasa"))

            assertEquals(listOf("natgeo"), storySource.fetchedUsernames)
            assertEquals(listOf("nasa"), postSource.fetchedUsernames)
        }

    @Test
    fun `import tolerates failing seeds`() =
        runTest {
            settings.update(AppSettings(instagramWatchersEnabled = true))
            val failingFeed = FakeYoutubeFeed(error = IllegalStateException("network"))
            val failingStories = FakeStorySource(error = IllegalStateException("network"))
            val failingPosts = FakePostSource(error = IllegalStateException("network"))
            val transfer =
                TransferService(
                    youtube,
                    stories,
                    posts,
                    settings,
                    failingFeed,
                    failingStories,
                    failingPosts,
                    clock,
                )

            val data = importOf(youtube = listOf("UC123"), story = "natgeo", post = "nasa")
            val result = transfer.importData(data)

            assertEquals(ImportResult(youtubeAdded = 1, storiesAdded = 1, postsAdded = 1), result)
            assertTrue(youtube.seenVideos().isEmpty())
            assertTrue(stories.seenStories().isEmpty())
            assertTrue(posts.seenPosts().isEmpty())
        }

    @Test
    fun `import restores a go formatted document`() =
        runTest {
            settings.update(AppSettings(instagramWatchersEnabled = true))

            val result = service().importJson(GOLDEN_PAYLOAD)

            assertEquals(2, result.youtubeAdded)
            assertEquals(1, result.storiesAdded)
            assertEquals(1, result.postsAdded)
            assertTrue(result.settingsApplied)
            assertEquals(listOf("UC123", "UC456"), youtube.subscriptions().map { it.channelId })
        }

    @Test
    fun `golden go payload re-encodes to the identical schema`() {
        val decoded = ExportCodec.decode(GOLDEN_PAYLOAD)
        val reencoded = ExportCodec.encode(decoded)

        assertEquals(
            ExportCodec.json.parseToJsonElement(GOLDEN_PAYLOAD),
            ExportCodec.json.parseToJsonElement(reencoded),
        )
        assertEquals(decoded, ExportCodec.decode(reencoded))
    }

    @Test
    fun `golden payload without settings keeps the field absent`() {
        val decoded = ExportCodec.decode(GOLDEN_PAYLOAD_NO_SETTINGS)
        val payload = ExportCodec.json.parseToJsonElement(ExportCodec.encode(decoded)).jsonObject

        assertNull(decoded.settings)
        assertFalse("settings" in payload.keys)
        assertTrue(payload.getValue("youtube_subscriptions").jsonArray.isEmpty())
    }

    private fun importOf(
        youtube: List<String> = emptyList(),
        story: String? = null,
        post: String? = null,
    ): ExportData =
        ExportData(
            exportedAt = "2026-03-01T12:00:00Z",
            youtubeSubscriptions = youtube.map { YoutubeSubExport(it, "Channel") },
            instagramStorySubscriptions = story?.let { listOf(InstagramSubExport(it)) } ?: emptyList(),
            instagramPostSubscriptions = post?.let { listOf(InstagramSubExport(it)) } ?: emptyList(),
        )

    companion object {
        private val GOLDEN_PAYLOAD =
            """
            {
              "version": 1,
              "exported_at": "2026-03-01T12:34:56.123456789Z",
              "youtube_subscriptions": [
                {
                  "channel_id": "UC123",
                  "channel_name": "Channel A"
                },
                {
                  "channel_id": "UC456",
                  "channel_name": "Channel B"
                }
              ],
              "instagram_story_subscriptions": [
                {
                  "username": "natgeo"
                }
              ],
              "instagram_post_subscriptions": [
                {
                  "username": "nasa"
                }
              ],
              "settings": {
                "quality": "1080p",
                "caption": true
              }
            }
            """.trimIndent()

        private val GOLDEN_PAYLOAD_NO_SETTINGS =
            """
            {
              "version": 1,
              "exported_at": "2026-03-01T12:34:56Z",
              "youtube_subscriptions": [],
              "instagram_story_subscriptions": [],
              "instagram_post_subscriptions": []
            }
            """.trimIndent()
    }
}
