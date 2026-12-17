package ru.tinyops.android.multiverse.feature.downloader.detector

import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector

/**
 * Matches a URL against the source patterns of every supported platform.
 *
 * Platform availability is checked on each call, so a platform can be gated by a
 * setting without rebuilding the detector.
 */
class RegexPlatformDetector(
    private val isPlatformEnabled: (Platform) -> Boolean = { true },
) : PlatformDetector {
    override fun detect(url: String): Platform =
        patterns.firstOrNull { (platform, pattern) ->
            isPlatformEnabled(platform) && pattern.containsMatchIn(url)
        }?.first ?: Platform.UNKNOWN

    private companion object {
        val patterns: List<Pair<Platform, Regex>> =
            listOf(
                Platform.YOUTUBE to regex("""(?:youtube\.com|youtu\.be)/"""),
                Platform.INSTAGRAM to regex("""instagram\.com/(?:p|reel|reels|tv|share)/"""),
                Platform.TWITTER to regex("""(?:twitter\.com|x\.com)/"""),
                Platform.THREADS to regex("""threads\.(?:net|com)/"""),
                Platform.GIPHY to
                    regex(
                        """(?:(?:^|[/.])giphy\.com/(?:gifs|stickers|embed|media)/|i\.giphy\.com/|gph\.is/)""",
                    ),
                Platform.REDDIT to
                    regex(
                        """(?:(?:^|[/.])reddit\.com/(?:r/[^/\s]+/(?:comments|s)/|u(?:ser)?/[^/\s]+/comments/""" +
                            """|comments/|gallery/|video/|over18\?)|(?:^|[/.])redd\.it/[a-z0-9]+)""",
                    ),
            )

        fun regex(pattern: String): Regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }
}
