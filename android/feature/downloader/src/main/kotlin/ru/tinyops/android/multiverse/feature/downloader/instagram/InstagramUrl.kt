package ru.tinyops.android.multiverse.feature.downloader.instagram

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Pure helpers for Instagram post links. */
internal object InstagramUrl {
    private val SHORTCODE = Regex("[A-Za-z0-9_-]+")
    private val POST_SEGMENTS = setOf("p", "reel", "reels", "tv")

    /** Returns the post shortcode of an Instagram post, reel, or TV URL. */
    fun shortcode(rawUrl: String): String? {
        val url = rawUrl.toHttpUrlOrNull() ?: return null
        val host = url.host.lowercase()
        if (host != "instagram.com" && !host.endsWith(".instagram.com")) return null
        val segments = url.pathSegments
        val index = segments.indexOfFirst { it in POST_SEGMENTS }
        if (index < 0) return null
        return segments.getOrNull(index + 1)?.takeIf(SHORTCODE::matches)
    }

    /** Canonical post URL used for scraping; reels also resolve through the /p/ path. */
    fun postUrl(
        shortcode: String,
        baseUrl: String = DEFAULT_BASE_URL,
    ): String = "${baseUrl.trimEnd('/')}/p/$shortcode/"

    const val DEFAULT_BASE_URL: String = "https://www.instagram.com"
}
