package ru.tinyops.android.multiverse.feature.downloader.instagram

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Pure helpers for Instagram post links. */
internal object InstagramUrl {
    private val SHORTCODE = Regex("[A-Za-z0-9_-]+")
    private val POST_SEGMENTS = setOf("p", "reel", "reels", "tv")

    /** Returns the post shortcode of an Instagram post, reel, or TV URL. */
    fun shortcode(rawUrl: String): String? {
        val url = parse(rawUrl) ?: return null
        val segments = url.pathSegments
        if (segments.first() == "share") return null
        val index = segments.indexOfFirst { it in POST_SEGMENTS }
        if (index < 0) return null
        return segments.getOrNull(index + 1)?.takeIf(SHORTCODE::matches)
    }

    fun shareLink(rawUrl: String): HttpUrl? =
        parse(rawUrl)?.takeIf { it.pathSegments.first() == "share" }

    fun parse(rawUrl: String): HttpUrl? =
        rawUrl.toHttpUrlOrNull()?.takeIf { it.host == "instagram.com" || it.host.endsWith(".instagram.com") }

    /** Canonical post URL used for scraping; reels also resolve through the /p/ path. */
    fun postUrl(
        shortcode: String,
        baseUrl: String = DEFAULT_BASE_URL,
    ): String = "${baseUrl.trimEnd('/')}/p/$shortcode/"

    const val DEFAULT_BASE_URL: String = "https://www.instagram.com"
}
