package ru.tinyops.android.multiverse.feature.downloader.reddit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType
import java.net.URI

/**
 * Extracts post media from the Reddit embed page.
 *
 * Reddit rejects the public comments JSON with a network-security wall on many
 * networks, while the embed page keeps serving the full post to iframe clients.
 * The page carries progressive MP4 renditions, so no DASH muxing is needed.
 */
internal object RedditEmbed {
    private const val MAX_GALLERY_ITEMS = 10

    private val playerTag = Regex("<shreddit-player\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val screenViewTag =
        Regex(
            "<shreddit-screenview-data\\b[^>]*\\bdata=\"([^\"]*)\"",
            RegexOption.IGNORE_CASE,
        )
    private val heading = Regex("<h1\\b[^>]*>(.*?)</h1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val galleryPage =
        Regex(
            "<li\\b[^>]*slot=\"page-\\d+\"[^>]*>(.*?)</li>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
    private val imageTag = Regex("<(?:faceplate-img|img)\\b[^>]*\\bsrc=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val previewSuffix = Regex("-v0-([A-Za-z0-9]+)(\\.(?:jpe?g|png|webp|gif))$", RegexOption.IGNORE_CASE)
    private val htmlTag = Regex("<[^>]+>")
    private val whitespace = Regex("\\s+")

    private val canonicalUrl =
        Regex(
            "<meta\\b[^>]*property=\"og:url\"[^>]*content=\"([^\"]+)\"",
            RegexOption.IGNORE_CASE,
        )
    private val canonicalUrlReversed =
        Regex(
            "<meta\\b[^>]*content=\"([^\"]+)\"[^>]*property=\"og:url\"",
            RegexOption.IGNORE_CASE,
        )

    /** Post identity and title from a link-crawler view of the post page. */
    fun canonicalRef(html: String): RedditPostRef? {
        val raw =
            canonicalUrl.find(html)?.groupValues?.get(1)
                ?: canonicalUrlReversed.find(html)?.groupValues?.get(1)
                ?: return null
        val uri = runCatching { URI(RedditHtml.unescape(raw)) }.getOrNull() ?: return null
        return RedditUrl.postRef(uri)?.takeIf { !it.subreddit.isNullOrEmpty() }
    }

    @Suppress("ThrowsCount")
    fun parse(
        html: String,
        maxRes: Int = DEFAULT_MAX_VIDEO_RES,
    ): ExtractedMedia {
        val title = heading.find(html)?.groupValues?.get(1)?.let(::plainText).orEmpty()
        val post = screenView(html)

        if (post?.type != "gallery") {
            playerTag.find(html)?.value?.let { tag ->
                videoFrom(tag, maxRes, title)?.let { return it }
            }
        }

        if (post == null) {
            throw DownloadError.DownloadFailed("reddit embed page did not render the post")
        }
        when (post.type) {
            "video" -> throw DownloadError.DownloadFailed("reddit embed page had no playable video stream")
            "image" -> {
                singleImage(post.url, title)?.let { return it }
                throw DownloadError.DownloadFailed("reddit embed page had no image url")
            }
            "gallery" -> {
                val items = galleryItems(html)
                if (items.isNotEmpty()) {
                    return ExtractedMedia.Items(title, items)
                }
                throw DownloadError.DownloadFailed("reddit embed page had no gallery items")
            }
            else -> throw DownloadError.NoMedia("reddit post has no downloadable media")
        }
    }

    private fun videoFrom(
        tag: String,
        maxRes: Int,
        title: String,
    ): ExtractedMedia.Video? {
        val packed = attribute(tag, "packaged-media-json")
        val progressive = packed?.let { pickProgressive(it, maxRes) }
        val hls = attribute(tag, "src").orEmpty()
        if (progressive == null && hls.isEmpty()) {
            return null
        }
        return ExtractedMedia.Video(
            title = title,
            video =
                ExtractedVideo(
                    hlsUrl = if (progressive == null) hls else "",
                    fallbackUrl = progressive.orEmpty(),
                ),
        )
    }

    private fun pickProgressive(
        packed: String,
        maxRes: Int,
    ): String? {
        val root =
            runCatching { Json.parseToJsonElement(packed) as? JsonObject }
                .getOrNull() ?: return null
        val playback = root["playbackMp4s"] as? JsonObject ?: return null
        val permutations = playback["permutations"] as? JsonArray ?: return null
        val candidates =
            permutations.mapNotNull { element ->
                val source = (element as? JsonObject)?.get("source") as? JsonObject ?: return@mapNotNull null
                val url = (source["url"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
                if (url.isEmpty()) {
                    return@mapNotNull null
                }
                val height =
                    ((source["dimensions"] as? JsonObject)?.get("height") as? JsonPrimitive)?.intOrNull ?: 0
                height to url
            }
        if (candidates.isEmpty()) {
            return null
        }
        val cap = if (maxRes <= 0) DEFAULT_MAX_VIDEO_RES else maxRes
        val withinCap = candidates.filter { it.first in 1..cap }
        if (withinCap.isNotEmpty()) {
            return withinCap.maxBy { it.first }.second
        }
        val aboveCap = candidates.filter { it.first > cap }
        if (aboveCap.isNotEmpty()) {
            return aboveCap.minBy { it.first }.second
        }
        return candidates.last().second
    }

    private fun singleImage(
        rawUrl: String,
        title: String,
    ): ExtractedMedia.Items? {
        val target = RedditHtml.unescape(rawUrl.trim())
        if (target.isEmpty()) {
            return null
        }
        val uri = runCatching { URI(target) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        val isRedditMedia =
            host == "i.redd.it" || host == "preview.redd.it" || host == "external-preview.redd.it"
        if (!isRedditMedia && !RedditUrl.hasImageExtension(uri.path)) {
            return null
        }
        return ExtractedMedia.Items(title, listOf(imageItem(originalImage(target))))
    }

    private fun galleryItems(html: String): List<ExtractedItem> =
        galleryPage.findAll(html)
            .mapNotNull { page ->
                val block = page.groupValues[1]
                playerTag.find(block)?.value?.let { player ->
                    attribute(player, "packaged-media-json")
                        ?.let { packed -> pickProgressive(packed, DEFAULT_MAX_VIDEO_RES) }
                        ?.let { url -> ExtractedItem(url, MediaType.ANIMATION, ".mp4") }
                } ?: imageTag.find(block)?.groupValues?.get(1)?.let { raw ->
                    imageItem(originalImage(RedditHtml.unescape(raw)))
                }
            }.distinctBy { it.url }
            .take(MAX_GALLERY_ITEMS)
            .toList()

    private fun imageItem(url: String): ExtractedItem {
        val path = runCatching { URI(url).path }.getOrNull()
        val extension = RedditUrl.extension(path).ifEmpty { ".jpg" }
        val type = if (extension == ".gif") MediaType.ANIMATION else MediaType.PHOTO
        return ExtractedItem(url, type, extension)
    }

    /** Rewrites a signed preview url to the full-size original on i.redd.it. */
    private fun originalImage(rawUrl: String): String {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return rawUrl
        if (!uri.host.equals("preview.redd.it", ignoreCase = true)) {
            return rawUrl
        }
        val match = previewSuffix.find(uri.path.orEmpty()) ?: return rawUrl
        return "https://i.redd.it/${match.groupValues[1]}${match.groupValues[2]}"
    }

    private fun screenView(html: String): EmbedPost? {
        val raw = screenViewTag.find(html)?.groupValues?.get(1) ?: return null
        val root =
            runCatching { Json.parseToJsonElement(RedditHtml.unescape(raw)) as? JsonObject }
                .getOrNull() ?: return null
        val post = root["post"] as? JsonObject ?: return null
        return EmbedPost(
            type = (post["type"] as? JsonPrimitive)?.contentOrNull.orEmpty().lowercase(),
            url = (post["url"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        )
    }

    private fun attribute(
        tag: String,
        name: String,
    ): String? =
        Regex("""\b""" + Regex.escape(name) + """="([^"]*)"""")
            .find(tag)
            ?.groupValues
            ?.get(1)
            ?.let(RedditHtml::unescape)

    private fun plainText(value: String): String =
        RedditHtml.unescape(value.replace(htmlTag, " ")).replace(whitespace, " ").trim()

    private data class EmbedPost(
        val type: String,
        val url: String,
    )
}
