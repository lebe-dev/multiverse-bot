package ru.tinyops.android.multiverse.feature.watchers.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class YoutubeFeedParserTest {
    @Test
    fun `parses entries with links and timestamps`() {
        val videos = YoutubeFeedParser.parse(SAMPLE_FEED)

        assertEquals(2, videos.size)
        val video = videos[0]
        assertEquals("abc12345678", video.videoId)
        assertEquals("UCxxxxxx", video.channelId)
        assertEquals("Test Channel", video.channelName)
        assertEquals("Test Video 1", video.title)
        assertEquals("https://www.youtube.com/watch?v=abc12345678", video.url)
        assertEquals(Instant.parse("2024-01-15T10:00:00Z"), video.publishedAt)
    }

    @Test
    fun `falls back to the watch url without an alternate link`() {
        val videos = YoutubeFeedParser.parse(FALLBACK_FEED)

        assertEquals(1, videos.size)
        assertEquals("https://www.youtube.com/watch?v=xyz11111111", videos[0].url)
    }

    @Test
    fun `returns no videos for an empty feed`() {
        val videos = YoutubeFeedParser.parse(EMPTY_FEED)

        assertTrue(videos.isEmpty())
    }

    @Test
    fun `missing published date becomes the epoch`() {
        val videos =
            YoutubeFeedParser.parse(
                FALLBACK_FEED.replace("<published>2024-01-01T00:00:00+00:00</published>", ""),
            )

        assertEquals(Instant.EPOCH, videos[0].publishedAt)
    }

    private companion object {
        const val SAMPLE_FEED = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015"
      xmlns:media="http://search.yahoo.com/mrss/"
      xmlns="http://www.w3.org/2005/Atom">
  <link rel="self" href="https://www.youtube.com/feeds/videos.xml?channel_id=UCxxxxxx"/>
  <id>yt:channel:UCxxxxxx</id>
  <yt:channelId>UCxxxxxx</yt:channelId>
  <title>Test Channel</title>
  <entry>
    <id>yt:video:abc12345678</id>
    <yt:videoId>abc12345678</yt:videoId>
    <yt:channelId>UCxxxxxx</yt:channelId>
    <title>Test Video 1</title>
    <link rel="alternate" href="https://www.youtube.com/watch?v=abc12345678"/>
    <author>
      <name>Test Channel</name>
    </author>
    <published>2024-01-15T10:00:00+00:00</published>
  </entry>
  <entry>
    <id>yt:video:def98765432</id>
    <yt:videoId>def98765432</yt:videoId>
    <yt:channelId>UCxxxxxx</yt:channelId>
    <title>Test Video 2</title>
    <link rel="alternate" href="https://www.youtube.com/watch?v=def98765432"/>
    <author>
      <name>Test Channel</name>
    </author>
    <published>2024-01-14T10:00:00+00:00</published>
  </entry>
</feed>"""

        const val FALLBACK_FEED = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns="http://www.w3.org/2005/Atom">
  <entry>
    <yt:videoId>xyz11111111</yt:videoId>
    <yt:channelId>UCtest</yt:channelId>
    <title>No Link Entry</title>
    <author><name>Channel</name></author>
    <published>2024-01-01T00:00:00+00:00</published>
  </entry>
</feed>"""

        const val EMPTY_FEED = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <title>Empty Channel</title>
</feed>"""
    }
}
