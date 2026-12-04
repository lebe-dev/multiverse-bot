package ru.tinyops.android.multiverse.feature.watchers.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import java.time.Instant

class WatchersModelsTest {
    @Test
    fun `instagram tabs are hidden while the feature is off`() {
        assertEquals(listOf(WatcherKind.YOUTUBE), visibleWatcherKinds(instagramWatchersEnabled = false))
    }

    @Test
    fun `all tabs are visible when instagram is enabled`() {
        assertEquals(
            listOf(WatcherKind.YOUTUBE, WatcherKind.INSTAGRAM_STORIES, WatcherKind.INSTAGRAM_POSTS),
            visibleWatcherKinds(instagramWatchersEnabled = true),
        )
    }

    @Test
    fun `subscription rows follow the selected kind`() {
        val checked = Instant.parse("2026-03-01T12:00:00Z")
        val lastChecked = mapOf(WatcherKind.YOUTUBE to checked, WatcherKind.INSTAGRAM_STORIES to checked)

        val youtube =
            watcherSubscriptions(
                WatcherKind.YOUTUBE,
                youtube = listOf(YoutubeSubscription("UC123", "Channel", Instant.EPOCH)),
                stories = emptyList(),
                posts = emptyList(),
                lastChecked = lastChecked,
            )
        assertEquals("Channel", youtube.single().title)
        assertEquals(checked, youtube.single().lastChecked)

        val stories =
            watcherSubscriptions(
                WatcherKind.INSTAGRAM_STORIES,
                youtube = emptyList(),
                stories = listOf(StorySubscription("natgeo", Instant.EPOCH)),
                posts = emptyList(),
                lastChecked = lastChecked,
            )
        assertEquals("@natgeo", stories.single().title)

        val posts =
            watcherSubscriptions(
                WatcherKind.INSTAGRAM_POSTS,
                youtube = emptyList(),
                stories = emptyList(),
                posts = listOf(PostSubscription("nasa", Instant.EPOCH)),
                lastChecked = lastChecked,
            )
        assertEquals("@nasa", posts.single().title)
        assertTrue(posts.single().lastChecked == null)
    }

    @Test
    fun `add subscription is available in sources`() {
        assertTrue(showsAddSubscription(WatchersMode.SOURCES, listOf(row())))
    }

    @Test
    fun `add subscription stays available on an empty feed`() {
        assertTrue(showsAddSubscription(WatchersMode.FEED, emptyList()))
    }

    @Test
    fun `add subscription is hidden on a populated feed`() {
        assertFalse(showsAddSubscription(WatchersMode.FEED, listOf(row())))
    }

    @Test
    fun `events are filtered, newest first, and limited`() {
        val events =
            listOf(
                event("1", WatcherKind.YOUTUBE, 1),
                event("2", WatcherKind.YOUTUBE, 3),
                event("3", WatcherKind.INSTAGRAM_POSTS, 2),
                event("4", WatcherKind.YOUTUBE, 2),
            )

        val youtube = watcherEvents(WatcherKind.YOUTUBE, events, limit = 2)

        assertEquals(listOf("2", "4"), youtube.map { it.id })
    }

    private fun row(): WatcherSubscriptionRow =
        WatcherSubscriptionRow(
            kind = WatcherKind.YOUTUBE,
            id = "UC123",
            title = "Channel",
            subtitle = null,
            lastChecked = null,
        )

    private fun event(
        id: String,
        kind: WatcherKind,
        minute: Long,
    ): WatcherEvent =
        WatcherEvent(
            id = id,
            kind = kind,
            title = "Title $id",
            subtitle = "Subtitle",
            url = "https://example.test/$id",
            detectedAt = Instant.parse("2026-03-01T12:00:00Z").plusSeconds(minute * 60),
        )
}
