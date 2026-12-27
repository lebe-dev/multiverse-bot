package ru.tinyops.android.multiverse.feature.downloader.threads

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType

/** One downloadable media file of a Threads post. */
internal data class ThreadsMediaSource(
    val url: String,
    val type: MediaType,
    val width: Int = 0,
    val height: Int = 0,
)

/** Media of a Threads post with its caption and author. */
internal data class ThreadsPostMedia(
    val sources: List<ThreadsMediaSource>,
    val caption: String = "",
    val author: String = "",
)

/**
 * Parses the SSR data embedded in a Threads post page.
 *
 * The permalink post sits in the prefetched BarcelonaPostPage payload as a media object with
 * its caption; pages that do not carry it fall back to the first post of the thread edges.
 * Videos and photos are read from the post itself, its carousel items, or the media it
 * attaches as a text post (linked inline media and quoted or reposted posts).
 */
internal object ThreadsSsrParser {
    private const val MARKER = "BarcelonaPostPage"
    private const val EDGES_MARKER = "\"edges\":["
    private const val MEDIA_MARKER = "\"media\":{"
    private const val MEDIA_TYPE_PHOTO = 1
    private const val MEDIA_TYPE_VIDEO = 2
    private const val MEDIA_TYPE_CAROUSEL = 8
    private const val HD_VIDEO_TYPE = 101
    private val attachmentKeys = listOf("quoted_attachment_post", "reposted_post", "quoted_post")

    private val embedSource = Regex("<source\\s+src=\"([^\"]+)\"")
    private val embedLinkAttachment =
        Regex(
            """class="[^"]*\bLinkAttachmentOuterContainer\b[^"]*"[^>]*>.*?<a\s[^>]*href="([^"]+)"""",
            setOf(RegexOption.DOT_MATCHES_ALL),
        )
    private val metaRedirectHosts =
        setOf("l.facebook.com", "lm.facebook.com", "l.instagram.com", "l.threads.com", "l.threads.net")

    fun parsePost(
        html: String,
        code: String? = null,
    ): ThreadsPostMedia {
        prefetchedMedia(html, code)?.let { return it }
        return parseThreadItems(html)
    }

    /** Reads the permalink post from the prefetched media payloads of the page. */
    private fun prefetchedMedia(
        html: String,
        code: String?,
    ): ThreadsPostMedia? {
        if (html.indexOf(MARKER) < 0) {
            fail("BarcelonaPostPage marker not found in HTML")
        }
        var fallback: PrefetchedPost? = null
        var markerIndex = html.indexOf(MEDIA_MARKER)
        while (markerIndex >= 0) {
            val prefetched = prefetchedPost(html, markerIndex)
            if (prefetched != null) {
                if (code == null || prefetched.code == code) {
                    return prefetched.post
                }
                fallback = fallback ?: prefetched
            }
            markerIndex = html.indexOf(MEDIA_MARKER, markerIndex + MEDIA_MARKER.length)
        }
        return fallback?.post
    }

    private fun prefetchedPost(
        html: String,
        markerIndex: Int,
    ): PrefetchedPost? {
        val objectStart = markerIndex + MEDIA_MARKER.length - 1
        val objectEnd = findMatchingBracket(html, objectStart) ?: return null
        val json = html.substring(objectStart, objectEnd + 1)
        val post = runCatching { parseObject(json) }.getOrNull() ?: return null
        if (post["media_type"]?.int() == null) {
            return null
        }
        val media = runCatching { mediaFromPost(post) }.getOrNull() ?: return null
        return PrefetchedPost(code = post.string("code"), post = media)
    }

    private data class PrefetchedPost(
        val code: String,
        val post: ThreadsPostMedia,
    )

    private fun parseThreadItems(html: String): ThreadsPostMedia {
        val markerIndex = html.indexOf(MARKER)
        if (markerIndex < 0) {
            fail("BarcelonaPostPage marker not found in HTML")
        }
        val edgesIndex = html.indexOf(EDGES_MARKER, markerIndex)
        if (edgesIndex < 0) {
            fail("edges array not found")
        }
        val arrayStart = edgesIndex + EDGES_MARKER.length - 1
        val arrayEnd = findMatchingBracket(html, arrayStart) ?: fail("edges array end not found")

        val root = parseObject("{\"edges\":${html.substring(arrayStart, arrayEnd + 1)}}")
        val edges = root["edges"] as? JsonArray ?: fail("empty edges array")
        if (edges.isEmpty()) {
            fail("empty edges array")
        }
        val node = (edges.first() as? JsonObject)?.get("node") as? JsonObject ?: fail("edge node not found")
        val threadItems = node["thread_items"] as? JsonArray
        if (threadItems.isNullOrEmpty()) {
            fail("empty thread_items")
        }
        val post =
            (threadItems.first() as? JsonObject)?.get("post") as? JsonObject
                ?: fail("post not found in the first thread item")
        return mediaFromPost(post)
    }

    /** Extracts the video from a Threads embed page with a plain source tag. */
    fun parseEmbed(html: String): List<ThreadsMediaSource> {
        val match = embedSource.find(html) ?: fail("no source tag found in embed page")
        val url = match.groupValues[1].replace("&amp;", "&")
        return listOf(ThreadsMediaSource(url, MediaType.VIDEO))
    }

    /** Extracts the destination URL of a link attachment card from a Threads embed page. */
    fun parseEmbedLinkedUrl(html: String): String? {
        val match = embedLinkAttachment.find(html) ?: return null
        val rawUrl = match.groupValues[1].replace("&amp;", "&")
        val parsed = rawUrl.toHttpUrlOrNull() ?: return null
        if (parsed.host.lowercase() in metaRedirectHosts) {
            val target = parsed.queryParameter("u")?.takeIf { it.isNotEmpty() }
            if (target != null) {
                return target.takeIf { it.toHttpUrlOrNull() != null }
            }
        }
        return rawUrl
    }

    fun mediaFromPost(post: JsonObject): ThreadsPostMedia {
        val caption = (post["caption"] as? JsonObject)?.string("text").orEmpty()
        val author = (post["user"] as? JsonObject)?.string("username").orEmpty()
        val sources = sourcesOf(post).ifEmpty { attachedSources(post) }
        if (sources.isEmpty()) {
            val mediaType = post["media_type"]?.int() ?: 0
            throw DownloadError.NoMedia("threads: post media_type $mediaType has no downloadable media")
        }
        return ThreadsPostMedia(sources, caption, author)
    }

    private fun sourcesOf(node: JsonObject): List<ThreadsMediaSource> =
        when (node["media_type"]?.int()) {
            MEDIA_TYPE_VIDEO -> listOfNotNull(videoSource(node))
            MEDIA_TYPE_CAROUSEL -> carouselSources(node)
            MEDIA_TYPE_PHOTO -> listOfNotNull(photoSource(node))
            else -> listOfNotNull(videoSource(node))
        }

    /** Media a text post shows in place of its own, most direct first. */
    private fun attachedSources(post: JsonObject): List<ThreadsMediaSource> {
        val info = post["text_post_app_info"] as? JsonObject ?: return emptyList()
        val share = info["share_info"] as? JsonObject
        val nodes =
            buildList {
                (info["linked_inline_media"] as? JsonObject)?.let(::add)
                if (share != null) {
                    attachmentKeys.mapNotNullTo(this) { share[it] as? JsonObject }
                }
            }
        return nodes.firstNotNullOfOrNull { node -> sourcesOf(node).takeIf { it.isNotEmpty() } }.orEmpty()
    }

    private fun carouselSources(post: JsonObject): List<ThreadsMediaSource> {
        val items = post["carousel_media"] as? JsonArray ?: return emptyList()
        return items.mapNotNull { item ->
            val objectItem = item as? JsonObject ?: return@mapNotNull null
            when (objectItem["media_type"]?.int()) {
                MEDIA_TYPE_VIDEO -> videoSource(objectItem)
                MEDIA_TYPE_PHOTO -> photoSource(objectItem)
                else -> null
            }
        }
    }

    private fun videoSource(node: JsonObject): ThreadsMediaSource? {
        val versions = (node["video_versions"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val candidates = versions.filter { it.string("url").isNotEmpty() }
        val best = candidates.firstOrNull { it["type"]?.int() == HD_VIDEO_TYPE } ?: candidates.firstOrNull()
        return best?.let {
            ThreadsMediaSource(
                url = it.string("url"),
                type = MediaType.VIDEO,
                width = it["width"]?.int() ?: 0,
                height = it["height"]?.int() ?: 0,
            )
        }
    }

    private fun photoSource(node: JsonObject): ThreadsMediaSource? {
        val candidates =
            ((node["image_versions2"] as? JsonObject)?.get("candidates") as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                .orEmpty()
                .filter { it.string("url").isNotEmpty() }
        val best =
            candidates.maxByOrNull {
                (it["width"]?.int() ?: 0) * (it["height"]?.int() ?: 0)
            } ?: return null
        return ThreadsMediaSource(
            url = best.string("url"),
            type = MediaType.PHOTO,
            width = best["width"]?.int() ?: 0,
            height = best["height"]?.int() ?: 0,
        )
    }

    /** Returns the index of the bracket matching the one at [start], or null. */
    fun findMatchingBracket(
        text: String,
        start: Int,
    ): Int? {
        if (start >= text.length) {
            return null
        }
        val open = text[start]
        val close =
            when (open) {
                '[' -> ']'
                '{' -> '}'
                else -> return null
            }

        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until text.length) {
            val char = text[index]
            when {
                escaped -> escaped = false
                inString && char == '\\' -> escaped = true
                char == '"' -> inString = !inString
                !inString && char == open -> depth++
                !inString && char == close -> {
                    depth--
                    if (depth == 0) {
                        return index
                    }
                }
            }
        }
        return null
    }

    private fun fail(message: String): Nothing = throw DownloadError.DownloadFailed("threads: $message")

    private fun parseObject(json: String): JsonObject =
        try {
            Json.parseToJsonElement(json) as JsonObject
        } catch (error: Exception) {
            throw DownloadError.DownloadFailed("threads: parse edges JSON: ${error.message}", error)
        }
}

internal fun JsonObject.string(name: String): String = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull
