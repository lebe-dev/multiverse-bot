package ru.tinyops.android.multiverse.feature.downloader.instagram

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType

/** One downloadable file of an Instagram post. */
internal data class InstagramMediaSource(
    val url: String,
    val type: MediaType,
    val width: Int = 0,
    val height: Int = 0,
)

/** Media of an Instagram post with its caption and author. */
internal data class InstagramPostMedia(
    val sources: List<InstagramMediaSource>,
    val caption: String = "",
    val author: String = "",
)

/**
 * Parses the media payload embedded in an Instagram post page.
 *
 * The normal page carries the post under `xig_polaris_media`, including every carousel item
 * and its image renditions. The captioned embed page uses the older `contextJSON` payload and
 * serves as the fallback when the main payload changes or is absent.
 */
internal object InstagramPageParser {
    private const val MEDIA_MARKER = "\"xig_polaris_media\":"
    private const val CONTEXT_MARKER = "\"contextJSON\":"
    private const val MEDIA_TYPE_PHOTO = 1
    private const val MEDIA_TYPE_VIDEO = 2

    fun parse(html: String): InstagramPostMedia {
        val root = parseEmbeddedObject(html, MEDIA_MARKER, "media payload")
        val media = (root["if_not_gated_logged_out"] as? JsonObject) ?: root.takeIf(::looksLikeMedia)
        if (media == null) {
            throw DownloadError.ContentUnavailable("instagram: post is restricted or requires login")
        }
        return postOf(media, ::sourceOf)
    }

    fun parseEmbed(html: String): InstagramPostMedia {
        val markerIndex = html.indexOf(CONTEXT_MARKER)
        if (markerIndex < 0) {
            fail("embed media payload not found")
        }
        val quoteStart = html.indexOf('"', markerIndex + CONTEXT_MARKER.length)
        if (quoteStart < 0) {
            fail("embed context is not a JSON string")
        }
        val quoteEnd = findStringEnd(html, quoteStart + 1) ?: fail("embed context string end not found")
        val encoded = html.substring(quoteStart, quoteEnd + 1)
        val decoded =
            runCatching { Json.parseToJsonElement(encoded).jsonPrimitive.content }
                .getOrElse { fail("invalid embed context string", it) }
        val context = parseObject(decoded)
        val media =
            (context["gql_data"] as? JsonObject)?.get("shortcode_media") as? JsonObject
                ?: fail("embed post not found")
        return postOf(media, ::embedSourceOf) { node ->
            ((node["edge_sidecar_to_children"] as? JsonObject)?.get("edges") as? JsonArray)
                ?.mapNotNull { edge -> (edge as? JsonObject)?.get("node") as? JsonObject }
        }
    }

    private fun postOf(
        media: JsonObject,
        sourceOf: (JsonObject) -> InstagramMediaSource?,
        childrenOf: (JsonObject) -> List<JsonObject>? = { node ->
            (node["carousel_media"] as? JsonArray)?.mapNotNull { it as? JsonObject }
        },
    ): InstagramPostMedia {
        val children = childrenOf(media)?.mapNotNull(sourceOf).orEmpty()
        val sources = children.ifEmpty { listOfNotNull(sourceOf(media)) }
        if (sources.isEmpty()) {
            throw DownloadError.NoMedia("instagram: post has no downloadable media")
        }
        return InstagramPostMedia(
            sources = sources,
            caption = captionOf(media),
            author = authorOf(media),
        )
    }

    private fun sourceOf(node: JsonObject): InstagramMediaSource? =
        when (node["media_type"]?.int()) {
            MEDIA_TYPE_VIDEO -> videoSource(node)
            MEDIA_TYPE_PHOTO -> photoSource(node)
            else -> videoSource(node) ?: photoSource(node)
        }

    private fun embedSourceOf(node: JsonObject): InstagramMediaSource? =
        if (node["is_video"]?.boolean() == true) embedVideoSource(node) else embedPhotoSource(node)

    private fun videoSource(node: JsonObject): InstagramMediaSource? {
        val versions =
            (node["video_versions"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                .orEmpty()
                .filter { it.string("url").isNotEmpty() }
        val best = versions.maxByOrNull(::areaOf) ?: return null
        return InstagramMediaSource(
            url = best.string("url"),
            type = MediaType.VIDEO,
            width = best["width"]?.int() ?: 0,
            height = best["height"]?.int() ?: 0,
        )
    }

    private fun photoSource(node: JsonObject): InstagramMediaSource? {
        val candidates =
            ((node["image_versions2"] as? JsonObject)?.get("candidates") as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                .orEmpty()
                .filter { it.string("url").isNotEmpty() }
        val best = candidates.maxByOrNull(::areaOf)
        val url = best?.string("url") ?: node.string("display_uri").takeIf { it.startsWith("http") }
        if (url.isNullOrEmpty()) return null
        return InstagramMediaSource(
            url = url,
            type = MediaType.PHOTO,
            width = best?.get("width")?.int() ?: 0,
            height = best?.get("height")?.int() ?: 0,
        )
    }

    private fun embedVideoSource(node: JsonObject): InstagramMediaSource? {
        val url =
            node.string("video_url").ifEmpty {
                (node["video_versions"] as? JsonArray)
                    ?.mapNotNull { it as? JsonObject }
                    ?.maxByOrNull(::areaOf)
                    ?.string("url")
                    .orEmpty()
            }
        if (url.isEmpty()) return null
        val dimensions = node["dimensions"] as? JsonObject
        return InstagramMediaSource(
            url = url,
            type = MediaType.VIDEO,
            width = dimensions?.get("width")?.int() ?: 0,
            height = dimensions?.get("height")?.int() ?: 0,
        )
    }

    private fun embedPhotoSource(node: JsonObject): InstagramMediaSource? {
        val resources =
            (node["display_resources"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                .orEmpty()
                .filter { it.string("src").startsWith("http") }
        val best = resources.maxByOrNull { it["config_width"]?.int() ?: 0 }
        val url = best?.string("src") ?: node.string("display_url").takeIf { it.startsWith("http") }
        if (url.isNullOrEmpty()) return null
        val dimensions = node["dimensions"] as? JsonObject
        return InstagramMediaSource(
            url = url,
            type = MediaType.PHOTO,
            width = best?.get("config_width")?.int() ?: dimensions?.get("width")?.int() ?: 0,
            height = best?.get("config_height")?.int() ?: dimensions?.get("height")?.int() ?: 0,
        )
    }

    private fun captionOf(media: JsonObject): String =
        (media["caption"] as? JsonObject)?.string("text").orEmpty().ifEmpty {
            ((media["edge_media_to_caption"] as? JsonObject)?.get("edges") as? JsonArray)
                ?.firstOrNull()
                ?.jsonObject
                ?.get("node")
                ?.jsonObject
                ?.string("text")
                .orEmpty()
        }

    private fun authorOf(media: JsonObject): String =
        (media["user"] as? JsonObject)?.string("username").orEmpty().ifEmpty {
            (media["owner"] as? JsonObject)?.string("username").orEmpty()
        }

    private fun looksLikeMedia(root: JsonObject): Boolean =
        root["media_type"] != null || root["carousel_media"] != null || root["image_versions2"] != null

    private fun areaOf(node: JsonObject): Int = (node["width"]?.int() ?: 0) * (node["height"]?.int() ?: 0)

    private fun parseEmbeddedObject(
        html: String,
        marker: String,
        description: String,
    ): JsonObject {
        val markerIndex = html.indexOf(marker)
        if (markerIndex < 0) {
            fail("$description marker not found")
        }
        var start = markerIndex + marker.length
        while (start < html.length && html[start].isWhitespace()) {
            start++
        }
        if (start >= html.length || html[start] != '{') {
            fail("$description is empty")
        }
        val end = findMatchingBracket(html, start) ?: fail("$description end not found")
        return parseObject(html.substring(start, end + 1))
    }

    /** Returns the index of the bracket matching the one at [start], or null. */
    private fun findMatchingBracket(
        text: String,
        start: Int,
    ): Int? {
        if (start >= text.length) return null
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
                    if (depth == 0) return index
                }
            }
        }
        return null
    }

    /** Returns the index of the quote closing the JSON string that starts at [start]. */
    private fun findStringEnd(
        text: String,
        start: Int,
    ): Int? {
        var escaped = false
        for (index in start until text.length) {
            val char = text[index]
            when {
                escaped -> escaped = false
                char == '\\' -> escaped = true
                char == '"' -> return index
            }
        }
        return null
    }

    private fun parseObject(json: String): JsonObject =
        runCatching { Json.parseToJsonElement(json).jsonObject }
            .getOrElse { fail("invalid media JSON", it) }

    private fun fail(
        message: String,
        cause: Throwable? = null,
    ): Nothing = throw DownloadError.DownloadFailed("instagram: $message", cause)
}

private fun JsonObject.string(name: String): String = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull

private fun JsonElement?.boolean(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
