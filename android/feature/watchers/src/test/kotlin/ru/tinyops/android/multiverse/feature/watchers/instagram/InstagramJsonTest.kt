package ru.tinyops.android.multiverse.feature.watchers.instagram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class InstagramJsonTest {
    @Test
    fun `story playlists keep entries with ids`() {
        val multiple =
            InstagramJson.parseStoryPlaylist(
                """{"entries":[{"id":"123","timestamp":1711234567},{"id":"456","timestamp":1711234890}]}""",
                "natgeo",
            )
        assertEquals(2, multiple.size)
        assertEquals(Instant.ofEpochSecond(1711234567), multiple[0].timestamp)
        assertEquals("natgeo", multiple[0].username)

        assertTrue(InstagramJson.parseStoryPlaylist("""{"entries":[]}""", "natgeo").isEmpty())
        assertTrue(InstagramJson.parseStoryPlaylist("""{"entries":null}""", "natgeo").isEmpty())
        assertEquals(
            1,
            InstagramJson
                .parseStoryPlaylist("""{"entries":[{"id":""},{"id":"789"}]}""", "natgeo")
                .size,
        )
        assertThrows(IllegalArgumentException::class.java) {
            InstagramJson.parseStoryPlaylist("{invalid}", "natgeo")
        }
    }

    @Test
    fun `post playlists carry title, url, and timestamp`() {
        val json =
            """{"entries":[{"id":"abc123","url":"https://www.instagram.com/p/abc123/",""" +
                """"title":"Hello world","timestamp":1700000000}]}"""

        val post = InstagramJson.parsePostPlaylist(json, "testuser").single()

        assertEquals("abc123", post.postId)
        assertEquals("testuser", post.username)
        assertEquals("Hello world", post.title)
        assertEquals("https://www.instagram.com/p/abc123/", post.url)
        assertEquals(Instant.ofEpochSecond(1700000000), post.timestamp)
    }

    @Test
    fun `post playlists fall back to the short url`() {
        val post = InstagramJson.parsePostPlaylist("""{"entries":[{"id":"abc123","url":""}]}""", "testuser").single()

        assertEquals("https://www.instagram.com/p/abc123/", post.url)
    }

    @Test
    fun `story entries without a timestamp use the epoch`() {
        val story = InstagramJson.parseStoryPlaylist("""{"entries":[{"id":"123"}]}""", "natgeo").single()

        assertEquals(Instant.EPOCH, story.timestamp)
    }

    @Test
    fun `user profile ids are parsed`() {
        assertEquals("67890", InstagramJson.parseUserId("""{"data":{"user":{"id":"67890"}}}"""))
        assertThrows(IllegalArgumentException::class.java) {
            InstagramJson.parseUserId("""{"data":{"user":{"id":""}}}""")
        }
    }

    @Test
    fun `reels media exposes reshare metadata`() {
        val items =
            InstagramJson.parseReelsMedia(
                """{"reels_media":[{"items":[{"id":"3456789_12345","pk":"3456789",
                "story_reshares":{"reshared_story":{"user":{"username":"original_author","pk":99999},
                "id":"111222_99999"}}}]}]}""",
            )

        assertEquals(1, items.size)
        assertEquals("original_author", items[0].reshareUsername)
        assertEquals("111222_99999", items[0].reshareStoryId)
    }

    @Test
    fun `reels media without reshare and empty reels`() {
        val plain = InstagramJson.parseReelsMedia("""{"reels_media":[{"items":[{"id":"1","pk":"2"}]}]}""")
        assertEquals(1, plain.size)
        assertTrue(plain[0].reshareUsername == null)

        assertTrue(InstagramJson.parseReelsMedia("""{"reels_media":[]}""").isEmpty())
    }

    @Test
    fun `reels media handles explicit json null fields without crashing`() {
        val items =
            InstagramJson.parseReelsMedia(
                """{"reels_media":[{"items":[{"id":"1","pk":null,"story_reshares":null}]}]}""",
            )

        assertEquals(1, items.size)
        assertEquals("", items[0].pk)
        assertTrue(items[0].reshareUsername == null)
        assertTrue(items[0].reshareStoryId == null)

        val post =
            InstagramJson.parsePostPlaylist(
                """{"entries":[{"id":"p1","title":null,"url":null,"timestamp":null}]}""",
                "user",
            ).single()
        assertEquals("", post.title)
        assertEquals("https://www.instagram.com/p/p1/", post.url)
        assertEquals(Instant.EPOCH, post.timestamp)
    }

    @Test
    fun `story ids match by id, pk, or prefix`() {
        val item = ReelsItem("123_456", "123", null, null)

        assertTrue(InstagramJson.matchStoryId(item, "123_456"))
        assertTrue(InstagramJson.matchStoryId(item, "123"))
        assertTrue(InstagramJson.matchStoryId(item, "123_789"))
        assertTrue(InstagramJson.matchStoryId(ReelsItem("123", "999", null, null), "123_456"))
        assertFalse(InstagramJson.matchStoryId(ReelsItem("111", "222", null, null), "333"))
    }
}
