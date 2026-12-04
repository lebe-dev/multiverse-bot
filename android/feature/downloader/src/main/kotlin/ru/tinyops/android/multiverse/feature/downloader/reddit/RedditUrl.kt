package ru.tinyops.android.multiverse.feature.downloader.reddit

import ru.tinyops.android.multiverse.core.domain.MediaType
import java.net.URI
import java.net.URLDecoder

/** A Reddit post id with its subreddit when the URL path names it. */
internal data class RedditPostRef(
    val id: String,
    val subreddit: String? = null,
)

/** Reddit URL parsing shared by the downloader and post parser. */
internal object RedditUrl {
    private val postId = Regex("^[A-Za-z0-9]{4,16}$")

    private val directMediaHosts = setOf("i.redd.it", "preview.redd.it", "external-preview.redd.it")

    private val imageExtensions = setOf(".jpg", ".jpeg", ".png", ".webp", ".gif")

    fun postRef(uri: URI): RedditPostRef? {
        val host = uri.host?.lowercase() ?: return null
        val parts = pathParts(uri)
        if (parts.isEmpty()) {
            return null
        }
        if (host == "redd.it") {
            return parts[0].takeIf { postId.matches(it) }?.let(::RedditPostRef)
        }
        if (!isRedditHost(host)) {
            return null
        }
        over18Destination(uri)?.let { destination ->
            val destinationUri = runCatching { URI(destination) }.getOrNull() ?: return null
            return postRef(destinationUri)
        }
        for (index in 0 until parts.size - 1) {
            val marker = parts[index]
            val isPostPath = marker.equals("comments", true) || marker.equals("gallery", true)
            if (isPostPath && postId.matches(parts[index + 1])) {
                val subreddit =
                    if (index >= 2 && parts[index - 2].equals("r", true)) {
                        parts[index - 1]
                    } else {
                        null
                    }
                return RedditPostRef(parts[index + 1], subreddit)
            }
        }
        return null
    }

    fun postId(uri: URI): String? = postRef(uri)?.id

    fun videoId(uri: URI): String? {
        val host = uri.host?.lowercase() ?: return null
        val parts = pathParts(uri)
        if (parts.isEmpty()) {
            return null
        }
        if (host == "v.redd.it" && postId.matches(parts[0])) {
            return parts[0]
        }
        if (isRedditHost(host) && parts.size >= 2) {
            val isVideoPath = parts[0].equals("video", true)
            if (isVideoPath && postId.matches(parts[1])) {
                return parts[1]
            }
        }
        return null
    }

    fun over18Destination(uri: URI): String? {
        if (!isRedditHost(uri.host)) {
            return null
        }
        if (!uri.path.orEmpty().lowercase().startsWith("/over18")) {
            return null
        }
        return queryParameter(uri, "dest")?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun isDirectMediaHost(uri: URI): Boolean =
        uri.path.orEmpty().trim('/').isNotEmpty() && directMediaHosts.contains(uri.host?.lowercase())

    fun isRedditHost(host: String?): Boolean {
        val value = host?.lowercase()?.trim() ?: return false
        return value == "reddit.com" || value.endsWith(".reddit.com")
    }

    fun isRedditCookieDomain(domain: String): Boolean {
        val value = domain.lowercase().trim().trimStart('.')
        return value == "reddit.com" || value.endsWith(".reddit.com")
    }

    fun mediaType(rawUrl: String): Pair<MediaType, String> {
        val uri = runCatching { URI(rawUrl) }.getOrNull()
        if (queryParameter(uri, "format").equals("mp4", true)) {
            return MediaType.ANIMATION to ".mp4"
        }
        return when (val extension = extension(uri?.path)) {
            ".gif" -> MediaType.ANIMATION to ".gif"
            ".mp4" -> MediaType.VIDEO to ".mp4"
            "" -> MediaType.PHOTO to ".jpg"
            else -> MediaType.PHOTO to extension
        }
    }

    fun hasImageExtension(path: String?): Boolean = imageExtensions.contains(extension(path))

    fun extension(path: String?): String {
        val name = path.orEmpty().substringAfterLast('/').substringAfterLast('.', "")
        return if (name.isEmpty()) "" else ".${name.lowercase()}"
    }

    fun extensionFromMimeOrUrl(
        mime: String,
        rawUrl: String,
        fallback: String,
    ): String {
        when (mime.lowercase().trim()) {
            "image/png" -> return ".png"
            "image/webp" -> return ".webp"
            "image/gif" -> return ".gif"
            "image/jpeg", "image/jpg" -> return ".jpg"
        }
        val extension = extension(runCatching { URI(rawUrl) }.getOrNull()?.path)
        return extension.ifEmpty { fallback }
    }

    private fun pathParts(uri: URI): List<String> = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }

    private fun queryParameter(
        uri: URI?,
        name: String,
    ): String? {
        val query = uri?.rawQuery ?: return null
        val entry = query.split('&').firstOrNull { it.substringBefore('=') == name } ?: return null
        return runCatching { URLDecoder.decode(entry.substringAfter('=', ""), "UTF-8") }.getOrNull()
    }
}
