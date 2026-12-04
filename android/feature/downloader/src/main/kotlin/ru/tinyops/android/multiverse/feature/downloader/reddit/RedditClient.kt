package ru.tinyops.android.multiverse.feature.downloader.reddit

import kotlinx.coroutines.CancellationException
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.io.InputStream
import java.net.URI

/** Fetches Reddit post metadata and CDN media. */
internal class RedditClient(
    private val apiClient: OkHttpClient,
    private val cdnClient: OkHttpClient,
    private val userAgent: String,
    private val cookieMaterializer: CookieMaterializer,
    private val apiHosts: List<String>,
    private val vRedditBase: String,
    private val embedBase: String,
) {
    suspend fun extract(rawUrl: String): ExtractedMedia {
        val sourceUrl = rawUrl.trim()
        val uri = runCatching { URI(sourceUrl) }.getOrNull()
        if (uri == null || uri.scheme.isNullOrEmpty() || uri.host.isNullOrEmpty()) {
            throw DownloadError.DownloadFailed("reddit: invalid url \"$rawUrl\"")
        }

        if (RedditUrl.isDirectMediaHost(uri)) {
            val (type, extension) = RedditUrl.mediaType(sourceUrl)
            return ExtractedMedia.Items("", listOf(ExtractedItem(sourceUrl, type, extension)))
        }

        val cookieHeader = cookieHeader()
        RedditUrl.videoId(uri)?.let { videoId ->
            val post = attempt { resolvePostRef(sourceUrl, cookieHeader) }
            if (post != null) {
                val media = attempt { fetchAndParsePost(post, cookieHeader) }
                if (media != null) {
                    return media
                }
            }
            val base = vRedditBase.trimEnd('/')
            return ExtractedMedia.Video(
                title = "",
                video =
                    ExtractedVideo(
                        dashUrl = "$base/$videoId/DASHPlaylist.mpd",
                        hlsUrl = "$base/$videoId/HLSPlaylist.m3u8",
                    ),
            )
        }

        val post = RedditUrl.postRef(uri) ?: resolvePostRef(sourceUrl, cookieHeader)
        return fetchAndParsePost(post, cookieHeader)
    }

    @Suppress("ThrowsCount")
    fun resolvePostRef(
        startUrl: String,
        cookieHeader: String,
    ): RedditPostRef {
        var current = startUrl
        repeat(MAX_REDIRECT_HOPS) {
            val uri =
                runCatching { URI(current) }.getOrNull()
                    ?: throw DownloadError.DownloadFailed("reddit: invalid redirect url")
            RedditUrl.postRef(uri)?.let { return it }
            RedditUrl.over18Destination(uri)?.let { destination ->
                current = destination
                return@repeat
            }

            val request = Request.Builder().url(current).headers(apiHeaders(uri, cookieHeader, HTML_ACCEPT)).build()
            apiClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    throw DownloadError.ContentUnavailable("reddit: status 404")
                }
                if (response.code < 300 || response.code >= 400) {
                    throw DownloadError.DownloadFailed("reddit: unexpected status ${response.code}")
                }
                val location =
                    response.header("Location")
                        ?: throw DownloadError.DownloadFailed("reddit: redirect without location header")
                current =
                    response.request.url.resolve(location)?.toString()
                        ?: throw DownloadError.DownloadFailed("reddit: invalid redirect location")
            }
        }
        runCatching { URI(current) }.getOrNull()?.let { RedditUrl.postRef(it) }?.let { return it }
        throw DownloadError.DownloadFailed("reddit: exceeded redirect limit")
    }

    fun fetchAndParsePost(
        post: RedditPostRef,
        cookieHeader: String,
    ): ExtractedMedia {
        var lastError: DownloadError? = null
        for (host in apiHosts) {
            val endpoint = "${host.trimEnd('/')}/comments/${post.id}.json?raw_json=1"
            try {
                return RedditPostParser.parse(fetchJson(endpoint, cookieHeader))
            } catch (error: DownloadError) {
                lastError = error
            }
        }

        // The public JSON is blocked with a network-security wall on many networks,
        // while the embed page keeps serving the same post.
        val resolved =
            if (post.subreddit.isNullOrEmpty()) {
                attempt { canonicalRef(post, cookieHeader) }
            } else {
                post
            }?.takeIf { !it.subreddit.isNullOrEmpty() }
        var embedError: DownloadError? = null
        if (resolved != null) {
            try {
                return fetchEmbed(resolved, cookieHeader)
            } catch (error: DownloadError) {
                embedError = error
            }
        }
        throw selectError(lastError, embedError, post.id)
    }

    @Suppress("ThrowsCount")
    private fun fetchEmbed(
        post: RedditPostRef,
        cookieHeader: String,
    ): ExtractedMedia {
        val subreddit = post.subreddit.orEmpty()
        if (subreddit.isEmpty()) {
            throw DownloadError.DownloadFailed("reddit: embed needs a subreddit for ${post.id}")
        }
        val endpoint = "${embedBase.trimEnd('/')}/r/$subreddit/comments/${post.id}/?embed=true"
        val uri = URI(endpoint)
        val request = Request.Builder().url(endpoint).headers(apiHeaders(uri, cookieHeader, HTML_ACCEPT)).build()
        cdnClient.newCall(request).execute().use { response ->
            if (response.code != 200) {
                throw DownloadError.DownloadFailed("reddit embed returned status ${response.code}")
            }
            val html =
                response.body.byteStream().readLimited(MAX_EMBED_SIZE).toString(Charsets.UTF_8)
            return RedditEmbed.parse(html)
        }
    }

    /** Canonical post identity from the link-crawler view, which is not walled. */
    private fun canonicalRef(
        post: RedditPostRef,
        cookieHeader: String,
    ): RedditPostRef? {
        val host = apiHosts.firstOrNull()?.trimEnd('/') ?: return null
        val endpoint = "$host/comments/${post.id}/"
        val uri = URI(endpoint)
        val headers =
            Headers.Builder()
                .add("User-Agent", CRAWLER_USER_AGENT)
                .add("Accept", HTML_ACCEPT)
                .add("Accept-Language", "en-US,en;q=0.9")
        if (cookieHeader.isNotEmpty()) {
            headers.add("Cookie", cookieHeader)
        }
        val request = Request.Builder().url(endpoint).headers(headers.build()).build()
        cdnClient.newCall(request).execute().use { response ->
            if (response.code != 200) {
                return null
            }
            val html = response.body.byteStream().readLimited(MAX_CANONICAL_SIZE).toString(Charsets.UTF_8)
            return RedditEmbed.canonicalRef(html)?.takeIf { it.id == post.id }
        }
    }

    private fun selectError(
        jsonError: DownloadError?,
        embedError: DownloadError?,
        postId: String,
    ): DownloadError =
        when {
            jsonError is DownloadError.ContentUnavailable -> jsonError
            embedError is DownloadError.ContentUnavailable -> embedError
            embedError is DownloadError.NoMedia -> embedError
            embedError != null -> embedError
            jsonError != null -> jsonError
            else -> DownloadError.DownloadFailed("reddit: no source answered for $postId")
        }

    fun fetchManifest(manifestUrl: String): ByteArray {
        val request = Request.Builder().url(manifestUrl).header("User-Agent", userAgent).build()
        cdnClient.newCall(request).execute().use { response ->
            if (response.code != 200) {
                throw DownloadError.DownloadFailed("GET $manifestUrl: status ${response.code}")
            }
            return response.body.byteStream().readLimited(MAX_MANIFEST_SIZE)
        }
    }

    @Suppress("ThrowsCount")
    fun downloadToPath(
        mediaUrl: String,
        filePath: File,
    ): Long {
        val request = Request.Builder().url(mediaUrl).header("User-Agent", userAgent).build()
        cdnClient.newCall(request).execute().use { response ->
            if (response.code != 200) {
                throw DownloadError.DownloadFailed("GET $mediaUrl: status ${response.code}")
            }
            val written =
                try {
                    filePath.outputStream().use { output ->
                        response.body.byteStream().copyToLimited(output, MAX_MEDIA_SIZE)
                    }
                } catch (error: Throwable) {
                    filePath.delete()
                    throw error
                }
            if (written == 0L) {
                filePath.delete()
                throw DownloadError.DownloadFailed("empty response body")
            }
            return written
        }
    }

    @Suppress("ThrowsCount")
    private fun fetchJson(
        endpoint: String,
        cookieHeader: String,
    ): String {
        val uri = URI(endpoint)
        val request = Request.Builder().url(endpoint).headers(apiHeaders(uri, cookieHeader, JSON_ACCEPT)).build()
        apiClient.newCall(request).execute().use { response ->
            val body = response.body.byteStream().readLimited(MAX_JSON_SIZE).toString(Charsets.UTF_8)
            return when (response.code) {
                200 -> body
                404 -> throw DownloadError.ContentUnavailable("reddit: reddit returned 404")
                403 -> {
                    val reason = parseErrorReason(body)
                    if (reason in UNAVAILABLE_REASONS) {
                        throw DownloadError.ContentUnavailable("reddit: reddit returned 403 ($reason)")
                    }
                    throw DownloadError.DownloadFailed("reddit: reddit returned status 403")
                }
                else -> throw DownloadError.DownloadFailed("reddit: reddit returned status ${response.code}")
            }
        }
    }

    private suspend fun cookieHeader(): String {
        val file = cookieMaterializer.materialize(Platform.REDDIT) ?: return OVER18_COOKIE
        val header = attempt { loadRedditCookies(file, System.currentTimeMillis() / 1000) }
        return if (header.isNullOrEmpty()) OVER18_COOKIE else header
    }

    private fun apiHeaders(
        uri: URI,
        cookieHeader: String,
        accept: String,
    ): Headers {
        val builder =
            Headers.Builder()
                .add("User-Agent", userAgent)
                .add("Accept", accept)
                .add("Accept-Language", "en-US,en;q=0.9")
        if (cookieHeader.isNotEmpty() && shouldSendCookies(uri)) {
            builder.add("Cookie", cookieHeader)
        }
        return builder.build()
    }

    private fun shouldSendCookies(uri: URI): Boolean {
        val host = uri.host ?: return false
        if (RedditUrl.isRedditHost(host)) {
            return true
        }
        return apiHosts.any { runCatching { URI(it).host.equals(host, ignoreCase = true) }.getOrDefault(false) }
    }

    private fun parseErrorReason(body: String): String {
        val root =
            runCatching {
                kotlinx.serialization.json.Json.parseToJsonElement(body)
            }.getOrNull() as? kotlinx.serialization.json.JsonObject
        return root?.get("reason")?.let { element ->
            (element as? kotlinx.serialization.json.JsonPrimitive)?.content?.lowercase()?.trim()
        }.orEmpty()
    }

    private fun InputStream.readLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
        var remaining = limit
        while (remaining > 0) {
            val count = read(chunk, 0, minOf(chunk.size, remaining))
            if (count < 0) {
                break
            }
            output.write(chunk, 0, count)
            remaining -= count
        }
        return output.toByteArray()
    }

    private fun InputStream.copyToLimited(
        output: java.io.OutputStream,
        limit: Long,
    ): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) {
                break
            }
            total += count
            if (total > limit) {
                throw DownloadError.DownloadFailed("file exceeds $limit bytes")
            }
            output.write(buffer, 0, count)
        }
        return total
    }

    private inline fun <T> attempt(block: () -> T): T? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

    companion object {
        private const val MAX_REDIRECT_HOPS = 10
        private const val MAX_JSON_SIZE = 16 * 1024 * 1024
        private const val MAX_MANIFEST_SIZE = 2 * 1024 * 1024
        private const val MAX_EMBED_SIZE = 4 * 1024 * 1024
        private const val MAX_CANONICAL_SIZE = 1024 * 1024
        private const val MAX_MEDIA_SIZE = 512L * 1024 * 1024
        private const val OVER18_COOKIE = "over18=1"
        private const val HTML_ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        private const val JSON_ACCEPT = "application/json,text/plain,*/*"

        /** Link-preview crawler identity; Reddit serves it the canonical page. */
        private const val CRAWLER_USER_AGENT =
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"
        private val UNAVAILABLE_REASONS = setOf("private", "banned", "quarantined", "gated", "age_gated")
    }
}

/** Parses a Netscape cookies file into a Reddit Cookie header. */
internal fun loadRedditCookies(
    file: File,
    nowEpochSeconds: Long,
): String {
    val order = mutableListOf<String>()
    val values = mutableMapOf<String, String>()

    file.forEachLine { raw ->
        val line = raw.trim().removePrefix("#HttpOnly_")
        if (line.isEmpty() || line.startsWith("#")) {
            return@forEachLine
        }
        val fields = line.split('\t')
        if (fields.size < 7) {
            return@forEachLine
        }
        if (!RedditUrl.isRedditCookieDomain(fields[0])) {
            return@forEachLine
        }
        val expires = fields[4].trim().toLongOrNull()
        if (expires != null && expires > 0 && expires < nowEpochSeconds) {
            return@forEachLine
        }
        val name = fields[5].trim()
        val value = fields[6].trim()
        if (name.isEmpty()) {
            return@forEachLine
        }
        if (name !in values) {
            order += name
        }
        values[name] = value
    }

    if (order.isEmpty()) {
        return ""
    }
    if ("over18" !in values) {
        order += "over18"
        values["over18"] = "1"
    }
    return order.joinToString("; ") { "$it=${values[it]}" }
}
