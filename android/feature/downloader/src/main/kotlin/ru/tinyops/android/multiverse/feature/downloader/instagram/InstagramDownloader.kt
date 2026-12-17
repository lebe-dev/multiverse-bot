package ru.tinyops.android.multiverse.feature.downloader.instagram

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpRequest
import ru.tinyops.android.multiverse.feature.downloader.composite.MediaDownloader
import java.io.File
import java.io.IOException
import java.net.URLEncoder

/**
 * Downloads Instagram posts by scraping the public post page.
 *
 * The request goes through the provided engine; Cronet should be used in production so Meta
 * sees a Chrome TLS fingerprint. Carousels are returned as one item per slide, and the embed
 * page plus the oEmbed endpoint act as fallbacks when the main payload is unavailable.
 */
class InstagramDownloader(
    private val engine: HttpEngine,
    private val cookieMaterializer: CookieMaterializer? = null,
    private val workDir: File,
    private val baseUrl: String = InstagramUrl.DEFAULT_BASE_URL,
) : MediaDownloader {
    override fun supports(platform: Platform): Boolean = platform == Platform.INSTAGRAM

    override suspend fun download(url: String): MediaResult = downloadMedia(url)

    override suspend fun downloadMedia(url: String): MediaResult {
        val shortcode =
            InstagramUrl.shortcode(url)
                ?: InstagramUrl.shareLink(url)?.let { resolveShareLink(it) }
                ?: throw DownloadError.UnsupportedPlatform("instagram: unsupported URL: $url")
        val post = fetchPost(shortcode)
        val items = downloadSources(post.sources)
        if (items.isEmpty()) {
            throw DownloadError.DownloadFailed("instagram: every media item failed to download")
        }
        return MediaResult(
            items = items,
            title = titleOf(post),
            description = post.caption.trim(),
            platform = Platform.INSTAGRAM,
            url = url,
        )
    }

    @Suppress("ThrowsCount")
    private suspend fun resolveShareLink(shareLink: HttpUrl): String {
        var current = shareLink
        repeat(MAX_SHARE_REDIRECTS) {
            val response =
                try {
                    engine.execute(
                        HttpRequest(
                            url = current.toString(),
                            headers = pageHeaders(cookies = null),
                            followRedirects = false,
                        ),
                    )
                } catch (error: IOException) {
                    throw DownloadError.DownloadFailed("instagram: resolve share link: ${error.message}", error)
                }
            val location = response.header("Location")
            val next = location?.let { current.resolve(it) }?.let { InstagramUrl.parse(it.toString()) }
            if (response.statusCode !in REDIRECT_STATUS_CODES || next == null) {
                throw pageFailure(response.statusCode, response.finalUrl, response.bodyText())
                    ?: DownloadError.ContentUnavailable("instagram: share link did not resolve to a post")
            }
            InstagramUrl.shortcode(next.toString())?.let { return it }
            current = next
        }
        throw DownloadError.DownloadFailed("instagram: too many share link redirects")
    }

    @Suppress("ThrowsCount")
    private suspend fun fetchPost(shortcode: String): InstagramPostMedia {
        val postUrl = InstagramUrl.postUrl(shortcode, baseUrl)
        val cookies = cookieHeader()
        var mainError: DownloadError? = null
        try {
            val response =
                engine.execute(
                    HttpRequest(
                        url = postUrl,
                        headers = pageHeaders(cookies),
                    ),
                )
            val body = response.bodyText()
            pageFailure(response.statusCode, response.finalUrl, body)?.let { throw it }
            return InstagramPageParser.parse(body)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: DownloadError) {
            mainError = error
        } catch (error: Exception) {
            mainError = DownloadError.DownloadFailed("instagram: fetch page: ${error.message}", error)
        }

        fetchEmbed(postUrl, cookies)?.let { return it }
        fetchOEmbed(postUrl, cookies)?.let { return it }
        throw mainError ?: DownloadError.DownloadFailed("instagram: no media payload")
    }

    @Suppress("SwallowedException")
    private suspend fun fetchEmbed(
        postUrl: String,
        cookies: String?,
    ): InstagramPostMedia? {
        return try {
            val embedUrl = "${postUrl.trimEnd('/')}/embed/captioned/"
            val response = engine.execute(HttpRequest(url = embedUrl, headers = pageHeaders(cookies)))
            if (!response.isSuccessful) {
                null
            } else {
                InstagramPageParser.parseEmbed(response.bodyText())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Throwable) {
            null
        }
    }

    @Suppress("SwallowedException")
    private suspend fun fetchOEmbed(
        postUrl: String,
        cookies: String?,
    ): InstagramPostMedia? {
        return try {
            val encoded = URLEncoder.encode(postUrl, Charsets.UTF_8.name())
            val url = "${baseUrl.trimEnd('/')}/api/v1/oembed/?url=$encoded"
            val response = engine.execute(HttpRequest(url = url, headers = pageHeaders(cookies)))
            if (!response.isSuccessful) {
                null
            } else {
                oEmbedPost(response.bodyText())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Throwable) {
            null
        }
    }

    private fun oEmbedPost(body: String): InstagramPostMedia? {
        val root = Json.parseToJsonElement(body).jsonObject
        val thumbnail = root.string("thumbnail_url")
        if (thumbnail.isEmpty()) return null
        return InstagramPostMedia(
            sources =
                listOf(
                    InstagramMediaSource(
                        url = thumbnail,
                        type = MediaType.PHOTO,
                        width = root["thumbnail_width"]?.int() ?: 0,
                        height = root["thumbnail_height"]?.int() ?: 0,
                    ),
                ),
            caption = root.string("title"),
            author = root.string("author_name"),
        )
    }

    private suspend fun downloadSources(sources: List<InstagramMediaSource>): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        sources.forEachIndexed { index, source ->
            val item = downloadSource(source, index) ?: return@forEachIndexed
            items += item
        }
        return items
    }

    @Suppress("SwallowedException")
    private suspend fun downloadSource(
        source: InstagramMediaSource,
        index: Int,
    ): MediaItem? {
        val isPhoto = source.type == MediaType.PHOTO
        val extension = if (isPhoto) "jpg" else "mp4"
        val target = File(workDir, "instagram-$index.$extension")
        val size =
            try {
                engine.download(
                    HttpRequest(
                        url = source.url,
                        headers =
                            mapOf(
                                "User-Agent" to engine.userAgent,
                                "Referer" to "$DEFAULT_REFERER/",
                                "Accept" to "*/*",
                            ),
                    ),
                    target,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Throwable) {
                target.delete()
                return null
            }
        return MediaItem(
            type = source.type,
            filePath = target.absolutePath,
            size = size,
            url = source.url,
            mimeType = if (isPhoto) "image/jpeg" else "video/mp4",
            width = source.width,
            height = source.height,
        )
    }

    private fun pageFailure(
        statusCode: Int,
        finalUrl: String,
        body: String,
    ): DownloadError? =
        when {
            finalUrl.contains("/accounts/login/") || finalUrl.contains("/challenge/") ->
                DownloadError.ContentUnavailable("instagram: login required")
            body.contains("\"require_login\":true") || body.contains("Restricted Video") ->
                DownloadError.ContentUnavailable("instagram: login required")
            statusCode == 404 || statusCode == 410 ->
                DownloadError.ContentUnavailable("instagram: post is unavailable")
            statusCode == 401 || statusCode == 403 ->
                DownloadError.ContentUnavailable("instagram: access is restricted")
            statusCode !in 200..299 -> DownloadError.DownloadFailed("instagram: unexpected status $statusCode")
            else -> null
        }

    private suspend fun cookieHeader(): String? {
        val file =
            try {
                cookieMaterializer?.materialize(Platform.INSTAGRAM)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: return null
        return file
            .readLines()
            .asSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() }
            .filter { !it.startsWith("#") || it.startsWith("#HttpOnly_") }
            .map { it.removePrefix("#HttpOnly_").split('\t') }
            .filter { fields -> fields.size >= 7 && fields[0].contains("instagram.com") }
            .joinToString("; ") { fields -> "${fields[5]}=${fields[6]}" }
            .takeIf { it.isNotEmpty() }
    }

    private fun pageHeaders(cookies: String?): Map<String, String> =
        buildMap {
            put("User-Agent", engine.userAgent)
            put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            put("Accept-Language", "en-US,en;q=0.9")
            put("Sec-Fetch-Mode", "navigate")
            put("Sec-Fetch-Site", "none")
            put("Sec-Fetch-Dest", "document")
            put("Sec-Fetch-User", "?1")
            put("Upgrade-Insecure-Requests", "1")
            cookies?.takeIf { it.isNotEmpty() }?.let { put("Cookie", it) }
        }

    private fun titleOf(post: InstagramPostMedia): String =
        post.caption
            .lineSequence()
            .map(String::trim)
            .firstOrNull { it.isNotEmpty() }
            ?.take(MAX_TITLE_LENGTH)
            ?: post.author.takeIf { it.isNotBlank() }?.let { "Instagram post by @$it" }
            ?: "Instagram post"

    private companion object {
        const val DEFAULT_REFERER = "https://www.instagram.com"
        const val MAX_TITLE_LENGTH = 120
        const val MAX_SHARE_REDIRECTS = 10
        val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
    }
}

private fun JsonObject.string(name: String): String = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull
