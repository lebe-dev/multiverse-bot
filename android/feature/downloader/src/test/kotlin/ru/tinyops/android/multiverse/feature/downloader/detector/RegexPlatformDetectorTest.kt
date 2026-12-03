package ru.tinyops.android.multiverse.feature.downloader.detector

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.Platform

class RegexPlatformDetectorTest {
    private val detector = RegexPlatformDetector()

    @Test
    fun `detects the platform of supported urls`() {
        val cases =
            listOf(
                Case("youtube long", "https://www.youtube.com/watch?v=dQw4w9WgXcQ", Platform.YOUTUBE),
                Case("youtube short", "https://youtu.be/dQw4w9WgXcQ", Platform.YOUTUBE),
                Case("instagram reel", "https://www.instagram.com/reel/ABC123/", Platform.INSTAGRAM),
                Case("instagram post", "https://www.instagram.com/p/ABC123/", Platform.INSTAGRAM),
                Case("instagram reels", "https://www.instagram.com/reels/ABC123/", Platform.INSTAGRAM),
                Case("twitter", "https://twitter.com/user/status/123456", Platform.TWITTER),
                Case("x com", "https://x.com/user/status/123456", Platform.TWITTER),
                Case("threads net", "https://www.threads.net/@user/post/ABC123", Platform.THREADS),
                Case("threads com", "https://www.threads.com/@vuthiduyen48/post/DVTksS6iWNk", Platform.THREADS),
                Case(
                    "giphy gif",
                    "https://giphy.com/gifs/RespectiveCollective-dance-ai-kitty-GK7dGndK4kyOozR9Xk",
                    Platform.GIPHY,
                ),
                Case("giphy sticker", "https://giphy.com/stickers/cat-GK7dGndK4kyOozR9Xk", Platform.GIPHY),
                Case("giphy media", "https://media2.giphy.com/media/GK7dGndK4kyOozR9Xk/giphy.gif", Platform.GIPHY),
                Case("giphy i", "https://i.giphy.com/GK7dGndK4kyOozR9Xk.webp", Platform.GIPHY),
                Case("giphy short", "https://gph.is/g/ZWdKzkD", Platform.GIPHY),
                Case("giphy home", "https://giphy.com/", Platform.UNKNOWN),
                Case("reddit post", "https://www.reddit.com/r/golang/comments/1abc2de/my_post/", Platform.REDDIT),
                Case("reddit old", "https://old.reddit.com/r/golang/comments/1abc2de", Platform.REDDIT),
                Case("reddit mobile", "https://m.reddit.com/r/golang/comments/1abc2de/", Platform.REDDIT),
                Case("reddit share", "https://www.reddit.com/r/golang/s/AbCdEf1234", Platform.REDDIT),
                Case("reddit user post", "https://www.reddit.com/user/alice/comments/1abc2de/post/", Platform.REDDIT),
                Case("reddit u post", "https://www.reddit.com/u/alice/comments/1abc2de/", Platform.REDDIT),
                Case("reddit bare comments", "https://www.reddit.com/comments/1abc2de/", Platform.REDDIT),
                Case("reddit gallery", "https://www.reddit.com/gallery/1abc2de", Platform.REDDIT),
                Case("reddit video", "https://www.reddit.com/video/abcdef123456", Platform.REDDIT),
                Case("reddit short", "https://redd.it/1abc2de", Platform.REDDIT),
                Case("reddit v host", "https://v.redd.it/abcdef123456", Platform.REDDIT),
                Case("reddit i host", "https://i.redd.it/abcdef123456.gif", Platform.REDDIT),
                Case(
                    "reddit preview host",
                    "https://preview.redd.it/abcdef123456.gif?format=mp4&s=abc",
                    Platform.REDDIT,
                ),
                Case(
                    "reddit over18",
                    "https://www.reddit.com/over18?dest=https%3A%2F%2Fwww.reddit.com" +
                        "%2Fr%2Fnsfw%2Fcomments%2F1abc2de%2F",
                    Platform.REDDIT,
                ),
                Case("reddit subreddit home", "https://www.reddit.com/r/golang/", Platform.UNKNOWN),
                Case("reddit home", "https://www.reddit.com/", Platform.UNKNOWN),
                Case("reddit lookalike", "https://notreddit.com/r/golang/comments/1abc2de/", Platform.UNKNOWN),
                Case("unknown", "https://example.com/video", Platform.UNKNOWN),
                Case("empty", "", Platform.UNKNOWN),
            )

        for (case in cases) {
            assertEquals(case.name, case.expected, detector.detect(case.url))
        }
    }

    @Test
    fun `ignores a platform while it is disabled and picks it up again when enabled`() {
        var instagramEnabled = false
        val gated =
            RegexPlatformDetector { platform ->
                platform != Platform.INSTAGRAM || instagramEnabled
            }
        val url = "https://www.instagram.com/reel/ABC123/"

        assertEquals(Platform.UNKNOWN, gated.detect(url))

        instagramEnabled = true
        assertEquals(Platform.INSTAGRAM, gated.detect(url))

        instagramEnabled = false
        assertEquals(Platform.UNKNOWN, gated.detect(url))
    }

    @Test
    fun `other platforms are unaffected by instagram gating`() {
        val gated = RegexPlatformDetector { it != Platform.INSTAGRAM }

        assertEquals(Platform.YOUTUBE, gated.detect("https://youtu.be/abc"))
        assertEquals(Platform.GIPHY, gated.detect("https://giphy.com/gifs/cat-abc"))
    }

    private data class Case(
        val name: String,
        val url: String,
        val expected: Platform,
    )
}
