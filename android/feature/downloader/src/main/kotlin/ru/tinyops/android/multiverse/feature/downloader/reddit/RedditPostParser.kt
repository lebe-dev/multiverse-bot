package ru.tinyops.android.multiverse.feature.downloader.reddit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType
import java.net.URI

internal sealed interface ExtractedMedia {
    data class Video(
        val title: String,
        val video: ExtractedVideo,
        val description: String = "",
    ) : ExtractedMedia

    data class Items(
        val title: String,
        val items: List<ExtractedItem>,
        val description: String = "",
    ) : ExtractedMedia
}

internal data class ExtractedVideo(
    val dashUrl: String = "",
    val hlsUrl: String = "",
    val fallbackUrl: String = "",
    val isGif: Boolean = false,
)

internal data class ExtractedItem(
    val url: String,
    val type: MediaType,
    val ext: String,
)

/** Decodes the Reddit comments JSON listing into downloadable media. */
internal object RedditPostParser {
    private const val MAX_GALLERY_ITEMS = 10

    private val externalMediaHosts =
        listOf(
            "youtube.com",
            "youtu.be",
            "streamable.com",
            "redgifs.com",
            "imgur.com",
            "gfycat.com",
            "vimeo.com",
            "twitch.tv",
            "tiktok.com",
            "twitter.com",
            "x.com",
            "giphy.com",
            "tenor.com",
            "rumble.com",
            "odysee.com",
        )

    @Suppress("ThrowsCount")
    fun parse(body: String): ExtractedMedia {
        val root =
            try {
                Json.parseToJsonElement(body)
            } catch (error: Exception) {
                throw DownloadError.DownloadFailed("reddit: decode post json", error)
            }
        val listings = root as? JsonArray
        if (listings.isNullOrEmpty()) {
            throw DownloadError.ContentUnavailable("reddit returned empty post listing")
        }
        val listing = listings.first() as? JsonObject
        val post = (listing?.get("data") as? JsonObject)?.get("children")?.arrayElements()?.firstOrNull()?.child("data")
        if (post == null) {
            throw DownloadError.ContentUnavailable("reddit returned empty post listing")
        }

        val title = RedditHtml.unescape(post.string("title").trim())
        val description = RedditHtml.unescape(post.string("selftext").trim())
        mediaFromPost(post, title, description)?.let { return it }

        val parents = post["crosspost_parent_list"]?.arrayElements().orEmpty()
        for (parent in parents) {
            val parentTitle = title.ifEmpty { RedditHtml.unescape(parent.string("title").trim()) }
            val parentDescription = description.ifEmpty { RedditHtml.unescape(parent.string("selftext").trim()) }
            mediaFromPost(parent, parentTitle, parentDescription)?.let { return it }
        }

        val removed = post.string("removed_by_category")
        if (removed.isNotEmpty()) {
            throw DownloadError.ContentUnavailable("reddit post removed ($removed)")
        }
        if (isExternalMediaPost(post)) {
            throw DownloadError.DownloadFailed("reddit: external media host ${post.string("domain")}")
        }
        throw DownloadError.NoMedia("reddit post has no downloadable media")
    }

    private fun mediaFromPost(
        post: JsonObject,
        title: String,
        description: String,
    ): ExtractedMedia? {
        findVideo(post)?.let { return ExtractedMedia.Video(title, it, description) }
        if (post.boolean("is_gallery")) {
            val items = galleryItems(post)
            if (items.isNotEmpty()) {
                return ExtractedMedia.Items(title, items, description)
            }
        }
        singleImageOrGif(post)?.let { return ExtractedMedia.Items(title, listOf(it), description) }
        return null
    }

    private fun findVideo(post: JsonObject): ExtractedVideo? {
        val candidates =
            listOfNotNull(
                post.child("secure_media")?.child("reddit_video"),
                post.child("media")?.child("reddit_video"),
                post.child("preview")?.child("reddit_video_preview"),
            )
        for (candidate in candidates) {
            val video =
                ExtractedVideo(
                    dashUrl = RedditHtml.unescape(candidate.string("dash_url")),
                    hlsUrl = RedditHtml.unescape(candidate.string("hls_url")),
                    fallbackUrl = RedditHtml.unescape(candidate.string("fallback_url")),
                    isGif = candidate.boolean("is_gif"),
                )
            if (video.dashUrl.isNotEmpty() || video.hlsUrl.isNotEmpty() || video.fallbackUrl.isNotEmpty()) {
                return video
            }
        }
        return null
    }

    @Suppress("LoopWithTooManyJumpStatements")
    private fun galleryItems(post: JsonObject): List<ExtractedItem> {
        val gallery = post.child("gallery_data") ?: return emptyList()
        val metadata = post.child("media_metadata") ?: return emptyList()
        val entries = gallery["items"]?.arrayElements().orEmpty()
        val result = mutableListOf<ExtractedItem>()
        for (entry in entries) {
            if (result.size >= MAX_GALLERY_ITEMS) {
                break
            }
            val mediaId = entry.string("media_id")
            if (mediaId.isEmpty()) {
                continue
            }
            val meta = metadata.child(mediaId) ?: continue
            if (meta.string("status") != "valid") {
                continue
            }
            val source = meta.child("s") ?: continue
            when (meta.string("e")) {
                "AnimatedImage" -> {
                    val mp4 = RedditHtml.unescape(source.string("mp4"))
                    val gif = RedditHtml.unescape(source.string("gif"))
                    when {
                        mp4.isNotEmpty() -> result += ExtractedItem(mp4, MediaType.ANIMATION, ".mp4")
                        gif.isNotEmpty() -> result += ExtractedItem(gif, MediaType.ANIMATION, ".gif")
                    }
                }
                "Image" -> {
                    val url = RedditHtml.unescape(source.string("u"))
                    if (url.isNotEmpty()) {
                        val extension = RedditUrl.extensionFromMimeOrUrl(meta.string("m"), url, ".jpg")
                        result += ExtractedItem(url, MediaType.PHOTO, extension)
                    }
                }
            }
        }
        return result
    }

    private fun singleImageOrGif(post: JsonObject): ExtractedItem? {
        val raw = post.string("url_overridden_by_dest").ifEmpty { post.string("url") }
        val targetUrl = RedditHtml.unescape(raw.trim())
        if (targetUrl.isEmpty()) {
            return null
        }
        val uri = runCatching { URI(targetUrl) }.getOrNull() ?: return null
        val isDirectImage =
            uri.host.equals("i.redd.it", ignoreCase = true) ||
                post.string("post_hint").equals("image", ignoreCase = true) ||
                RedditUrl.hasImageExtension(uri.path)
        if (!isDirectImage) {
            return null
        }

        val extension = RedditUrl.extension(uri.path)
        if (extension == ".gif") {
            val preview = previewMp4(post)
            if (preview.isNotEmpty()) {
                return ExtractedItem(preview, MediaType.ANIMATION, ".mp4")
            }
            return ExtractedItem(targetUrl, MediaType.ANIMATION, ".gif")
        }
        return ExtractedItem(targetUrl, MediaType.PHOTO, extension.ifEmpty { ".jpg" })
    }

    private fun previewMp4(post: JsonObject): String {
        val image = post.child("preview")?.get("images")?.arrayElements()?.firstOrNull() ?: return ""
        val variants = image.child("variants") ?: return ""
        val source = variants.child("mp4")?.child("source") ?: return ""
        return RedditHtml.unescape(source.string("url").trim())
    }

    private fun isExternalMediaPost(post: JsonObject): Boolean {
        if (post.boolean("is_self")) {
            return false
        }
        val domain = post.string("domain").lowercase()
        if (domain.startsWith("self.")) {
            return false
        }
        val hint = post.string("post_hint")
        if (hint.equals("rich:video", ignoreCase = true) || hint.equals("hosted:video", ignoreCase = true)) {
            return true
        }
        if (domain.isEmpty() || RedditUrl.isRedditHost(domain) || domain in REDDIT_MEDIA_HOSTS) {
            return false
        }
        return externalMediaHosts.any { domain == it || domain.endsWith(".$it") }
    }

    private val REDDIT_MEDIA_HOSTS = setOf("redd.it", "v.redd.it", "i.redd.it")

    private fun JsonObject.string(name: String): String = this[name]?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun JsonObject.boolean(name: String): Boolean = this[name]?.jsonPrimitive?.booleanOrNull ?: false

    private fun JsonObject.child(name: String): JsonObject? = this[name] as? JsonObject

    private fun kotlinx.serialization.json.JsonElement.child(name: String): JsonObject? =
        (this as? JsonObject)?.get(
            name,
        ) as? JsonObject

    private fun kotlinx.serialization.json.JsonElement.arrayElements(): List<JsonObject> {
        val array = this as? JsonArray ?: return emptyList()
        return array.mapNotNull { it as? JsonObject }
    }
}
