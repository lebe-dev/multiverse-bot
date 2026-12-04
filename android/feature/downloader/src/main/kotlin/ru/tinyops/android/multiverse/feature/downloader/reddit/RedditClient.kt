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
            val postId = attempt { resolvePostId(sourceUrl, cookieHeader) }
            if (!postId.isNullOrEmpty()) {
                val media = attempt { fetchAndParsePost(postId, cookieHeader) }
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

        val postId = RedditUrl.postId(uri) ?: resolvePostId(sourceUrl, cookieHeader)
        if (postId.isEmpty()) {
            throw DownloadError.DownloadFailed("reddit: cannot extract post id from \"$rawUrl\"")
        }
        return fetchAndParsePost(postId, cookieHeader)
    }

    @Suppress("ThrowsCount")
    fun resolvePostId(
        startUrl: String,
        cookieHeader: String,
    ): String {
        var current = startUrl
        repeat(MAX_REDIRECT_HOPS) {
            val uri =
                runCatching { URI(current) }.getOrNull()
                    ?: throw DownloadError.DownloadFailed("reddit: invalid redirect url")
            RedditUrl.postId(uri)?.let { return it }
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
        runCatching { URI(current) }.getOrNull()?.let { RedditUrl.postId(it) }?.let { return it }
        throw DownloadError.DownloadFailed("reddit: exceeded redirect limit")
    }

    fun fetchAndParsePost(
        postId: String,
        cookieHeader: String,
    ): ExtractedMedia {
        var lastError: DownloadError? = null
        for (host in apiHosts) {
            val endpoint = "${host.trimEnd('/')}/comments/$postId.json?raw_json=1"
            try {
                return RedditPostParser.parse(fetchJson(endpoint, cookieHeader))
            } catch (error: DownloadError.ContentUnavailable) {
                throw error
            } catch (error: DownloadError) {
                lastError = error
            }
        }
        throw lastError ?: DownloadError.DownloadFailed("reddit: no api host available")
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
        private const val MAX_MEDIA_SIZE = 512L * 1024 * 1024
        private const val OVER18_COOKIE = "over18=1"
        private const val HTML_ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        private const val JSON_ACCEPT = "application/json,text/plain,*/*"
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
