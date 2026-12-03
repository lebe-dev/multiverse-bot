package ru.tinyops.android.multiverse.feature.downloader.threadsandroid

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrl

/** A video of a Threads post with the caption and author of the outer post. */
internal data class ThreadsAndroidVideo(
    val url: String,
    val caption: String,
    val author: String,
)

/**
 * Reads videos from the media dicts of the Threads Android API.
 *
 * A text post has media_type 19 and carries the video it shows inline or as its
 * quoted, reposted, or attached post.
 */
internal object ThreadsAndroidMedia {
    private const val MEDIA_TYPE_VIDEO = 2
    private const val MEDIA_TYPE_CAROUSEL = 8
    private const val TEXT_POST_APP_INFO = "text_post_app_info"
    private const val LINKED_INLINE_MEDIA = "linked_inline_media"
    private const val SHARE_INFO = "share_info"
    private val SHARE_MEDIA_KEYS = listOf("quoted_attachment_post", "reposted_post", "quoted_post")

    fun videosFromPost(post: JsonObject): List<ThreadsAndroidVideo> {
        val caption = (post["caption"] as? JsonObject)?.string("text").orEmpty()
        val author = (post["user"] as? JsonObject)?.string("username").orEmpty()

        var urls = videoUrls(post)
        for (attached in attachments(post)) {
            if (urls.isNotEmpty()) {
                break
            }
            urls = videoUrls(attached)
        }
        if (urls.isEmpty()) {
            val mediaType = post["media_type"]?.int() ?: 0
            throw DownloadError.NoMedia("threads post media_type $mediaType has no video")
        }
        return urls.map { ThreadsAndroidVideo(it, caption, author) }
    }

    /** Media the node shows in place of its own, most direct first. */
    fun attachments(node: JsonObject): List<JsonObject> {
        val info = node[TEXT_POST_APP_INFO] as? JsonObject ?: return emptyList()
        val nodes = mutableListOf<JsonObject>()
        (info[LINKED_INLINE_MEDIA] as? JsonObject)?.let { nodes += it }
        val share = info[SHARE_INFO] as? JsonObject
        if (share != null) {
            for (key in SHARE_MEDIA_KEYS) {
                (share[key] as? JsonObject)?.let { nodes += it }
            }
        }
        return nodes
    }

    /** Best rendition of every video of the node itself. */
    private fun videoUrls(node: JsonObject): List<String> {
        if (node["media_type"]?.int() != MEDIA_TYPE_CAROUSEL) {
            return listOfNotNull(bestVideoUrl(node))
        }
        val items = node["carousel_media"] as? JsonArray ?: return emptyList()
        return items.mapNotNull { item ->
            val objectItem = item as? JsonObject ?: return@mapNotNull null
            if (objectItem["media_type"]?.int() != MEDIA_TYPE_VIDEO) {
                return@mapNotNull null
            }
            bestVideoUrl(objectItem)
        }
    }

    /** Picks the rendition with the most pixels; the first one wins a tie or missing sizes. */
    private fun bestVideoUrl(node: JsonObject): String? {
        val versions = (node["video_versions"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        var best: String? = null
        var bestPixels = -1
        for (version in versions) {
            val url = version.string("url")
            if (url.isEmpty()) {
                continue
            }
            val pixels = (version["width"]?.int() ?: 0) * (version["height"]?.int() ?: 0)
            if (pixels > bestPixels) {
                best = url
                bestPixels = pixels
            }
        }
        return best
    }

    /**
     * Finds the post in a ResolveShareUrlQuery response: any post URL carrying a
     * shortcode (original_content_url) or a media id field.
     */
    fun findMediaId(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() ?: return null
        var found: String? = null
        walk(root) { obj ->
            for (key in MEDIA_ID_KEYS) {
                val id = obj.string(key).substringBefore('_')
                if (id.isNotEmpty() && ThreadsUrl.isMediaId(id)) {
                    found = id
                    return@walk true
                }
            }
            for (element in obj.values) {
                val text = (element as? JsonPrimitive)?.contentOrNull
                if (!text.isNullOrEmpty()) {
                    val decoded = ThreadsUrl.shortcode(text)?.let { ThreadsUrl.mediaIdFromShortcode(it) }
                    if (decoded != null) {
                        found = decoded
                        return@walk true
                    }
                }
            }
            false
        }
        return found
    }

    private fun walk(
        element: JsonElement,
        visit: (JsonObject) -> Boolean,
    ): Boolean =
        when (element) {
            is JsonObject -> visit(element) || element.values.any { walk(it, visit) }
            is JsonArray -> element.any { walk(it, visit) }
            else -> false
        }

    private val MEDIA_ID_KEYS = listOf("media_id", "pk", "post_id")
}

internal fun JsonObject.string(name: String): String = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull
