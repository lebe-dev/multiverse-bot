package ru.tinyops.android.multiverse.feature.downloader.threadsandroid

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpRequest
import ru.tinyops.android.multiverse.core.network.HttpRequestBody
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrl
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import java.io.IOException
import java.security.SecureRandom

internal object ThreadsAndroidApi {
    const val DEFAULT_BASE_URL: String = "https://i.instagram.com"
    const val APP_ID: String = "3419628305025917"
    const val CAPABILITIES: String = "3brTv10C"
    const val USER_AGENT: String =
        "Barcelona 361.0.0.46.88 Android (34/14; 420dpi; 1080x2340; Google; Pixel 7; " +
            "panther; panther; en_US; 674675155)"
    const val GRAPHQL_PATH: String = "/api/v1/wwwgraphql/ig/query/"

    /** Persisted ResolveShareUrlQuery document id; Meta rotates it with the schema. */
    const val RESOLVE_SHARE_DOC_ID: String = "15959380893065225325831634527"
}

/** Non-200 answer of the Threads API. */
internal class ApiFailure(
    val status: Int,
    val responseBody: String,
) : IOException("unexpected status $status: $responseBody")

/**
 * Client of the private Threads Android API on i.instagram.com.
 *
 * Both endpoints reject logged-out clients and web cookies, so the session goes
 * in a Bearer IGT token built from the cookies instead of a Cookie header.
 */
internal class ThreadsAndroidClient(
    private val engine: HttpEngine,
    private val sessions: ThreadsSessionLoader,
    private val baseUrl: String,
    private val graphQlDocId: String,
) {
    private val deviceId = randomUuid()
    private val androidId = "android-" + randomHex(8)

    suspend fun resolveMediaId(
        rawUrl: String,
        canonicalizer: ThreadsUrlCanonicalizer,
    ): String {
        ThreadsUrl.shortcode(rawUrl)?.let { return mediaIdFromCode(it) }
        val shareCode =
            ThreadsUrl.shareCode(rawUrl)
                ?: failDownload("threads android: unsupported URL $rawUrl")

        // The redirect costs no API call; the GraphQL query is the fallback.
        try {
            val canonical = canonicalizer.resolve(rawUrl)
            ThreadsUrl.shortcode(canonical)?.let { return mediaIdFromCode(it) }
        } catch (error: CancellationException) {
            error.rethrow()
        } catch (error: DownloadError.ContentUnavailable) {
            error.rethrow()
        } catch (ignored: DownloadError) {
            // Unresolvable share links fall through to the GraphQL query.
        }

        val variables =
            buildJsonObject {
                put(
                    "input",
                    buildJsonObject { put("short_code", shareCode) },
                )
            }.toString()
        val body = graphQl(graphQlDocId, variables)
        ThreadsAndroidMedia.findMediaId(body)?.let { return it }
        failUnavailable("threads android: share link $shareCode did not resolve to a post")
    }

    suspend fun fetchPost(mediaId: String): JsonObject {
        var threadError: DownloadError? = null
        try {
            return threadPost(mediaId)
        } catch (error: CancellationException) {
            error.rethrow()
        } catch (error: DownloadError) {
            threadError = error
        }

        try {
            return mediaInfo(mediaId)
        } catch (error: CancellationException) {
            error.rethrow()
        } catch (error: DownloadError) {
            throw error.withContext(" (thread: ${threadError?.message})")
        }
    }

    suspend fun downloadVideo(
        url: String,
        target: java.io.File,
    ): Long =
        try {
            engine.download(
                HttpRequest(url = url, headers = mapOf("User-Agent" to ThreadsAndroidApi.USER_AGENT)),
                target,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            throw DownloadError.DownloadFailed("threads android: download video: ${error.message}", error)
        }

    private suspend fun threadPost(mediaId: String): JsonObject {
        val root = decode(apiGet("/api/v1/text_feed/$mediaId/replies/"), "decode thread")
        val status = root.string("status")
        if (status.isNotEmpty() && status != "ok") {
            throw DownloadError.DownloadFailed(firstNonEmpty(root.string("message"), status))
        }
        val threadItems =
            ((root["containing_thread"] as? JsonObject)?.get("thread_items") as? JsonArray).orEmpty()
        for (item in threadItems) {
            val post = (item as? JsonObject)?.get("post") as? JsonObject ?: continue
            if (post.string("pk") == mediaId) {
                return post
            }
        }
        throw DownloadError.DownloadFailed("threads android: post $mediaId not in its thread")
    }

    private suspend fun mediaInfo(mediaId: String): JsonObject {
        val body =
            try {
                apiRequest("/api/v1/media/$mediaId/info/")
            } catch (error: CancellationException) {
                error.rethrow()
            } catch (error: ApiFailure) {
                if (error.status == 400 && error.responseBody.contains("not found or unavailable")) {
                    failUnavailable("threads android: media info: ${error.message}", error)
                } else {
                    failDownload("threads android: media info: ${error.message}", error)
                }
            }
        val root = decode(body, "decode media info")
        val status = root.string("status")
        if (status.isNotEmpty() && status != "ok") {
            failDownload(
                "threads android: media info: ${firstNonEmpty(root.string("message"), status)}",
            )
        }

        val items = (root["items"] as? JsonArray).orEmpty()
        for (item in items) {
            val post = item as? JsonObject ?: continue
            if (post.string("pk") == mediaId || items.size == 1) {
                return post
            }
        }
        failUnavailable("threads android: post $mediaId not found")
    }

    private suspend fun graphQl(
        docId: String,
        variables: String,
    ): String {
        val form =
            HttpRequestBody.Form(
                mapOf(
                    "client_doc_id" to docId,
                    "variables" to variables,
                    "locale" to "en_US",
                ),
            )
        val session = sessions.load()
        val response =
            try {
                request(
                    HttpRequest(
                        url = baseUrl + ThreadsAndroidApi.GRAPHQL_PATH,
                        method = "POST",
                        headers = headers(session) + ("Content-Type" to form.contentType),
                        body = form,
                    ),
                )
            } catch (error: CancellationException) {
                error.rethrow()
            } catch (error: ApiFailure) {
                failDownload("threads android: ${error.message}", error)
            }
        val text = response.bodyText()
        val root = decode(text, "decode response")
        val errors = (root["errors"] as? JsonArray).orEmpty()
        if (errors.isNotEmpty()) {
            val first = errors.first() as? JsonObject
            val message = first?.string("message").orEmpty().ifEmpty { "unknown GraphQL error" }
            val code = (first?.get("code") as? JsonPrimitive)?.contentOrNull.orEmpty()
            failDownload("$message (code $code)")
        }
        return text
    }

    /** Sends an API request and returns the body of a 200 response. */
    private suspend fun apiGet(path: String): ByteArray =
        try {
            apiRequest(path)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiFailure) {
            throw DownloadError.DownloadFailed("threads android: ${error.message}", error)
        }

    private suspend fun apiRequest(path: String): ByteArray {
        val session = sessions.load()
        return request(HttpRequest(url = baseUrl + path, headers = headers(session))).body
    }

    private suspend fun request(request: HttpRequest) =
        try {
            val response = engine.execute(request)
            if (response.statusCode != 200) {
                throw ApiFailure(response.statusCode, response.bodyText().take(200))
            }
            response
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiFailure) {
            throw error
        } catch (error: Exception) {
            throw DownloadError.DownloadFailed("threads android: ${error.message}", error)
        }

    private fun headers(session: ThreadsSession): Map<String, String> =
        buildMap {
            put("User-Agent", ThreadsAndroidApi.USER_AGENT)
            put("X-IG-App-ID", ThreadsAndroidApi.APP_ID)
            put("X-IG-Capabilities", ThreadsAndroidApi.CAPABILITIES)
            put("X-IG-Device-ID", deviceId)
            put("X-IG-Family-Device-ID", deviceId)
            put("X-IG-Android-ID", androidId)
            put("IG-U-DS-USER-ID", session.userId)
            session.mid?.takeIf { it.isNotEmpty() }?.let { put("X-MID", it) }
            put("Authorization", session.authorization)
        }

    private fun mediaIdFromCode(code: String): String =
        ThreadsUrl.mediaIdFromShortcode(code)
            ?: throw DownloadError.DownloadFailed("threads android: invalid shortcode $code")

    private fun decode(
        body: ByteArray,
        what: String,
    ): JsonObject =
        try {
            Json.parseToJsonElement(body.toString(Charsets.UTF_8)) as JsonObject
        } catch (error: Exception) {
            throw DownloadError.DownloadFailed("threads android: $what: ${error.message}", error)
        }

    private fun decode(
        body: String,
        what: String,
    ): JsonObject = decode(body.toByteArray(Charsets.UTF_8), what)

    private fun firstNonEmpty(
        first: String,
        second: String,
    ): String = first.ifEmpty { second }

    private fun randomHex(length: Int): String {
        val bytes = ByteArray(length)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun randomUuid(): String {
        val hex = randomHex(16)
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-" +
            "${hex.substring(16, 20)}-${hex.substring(20, 32)}"
    }
}

private fun failDownload(
    message: String,
    cause: Throwable? = null,
): Nothing = throw DownloadError.DownloadFailed(message, cause)

private fun failUnavailable(
    message: String,
    cause: Throwable? = null,
): Nothing = throw DownloadError.ContentUnavailable(message, cause)

private fun Throwable.rethrow(): Nothing = throw this

private fun DownloadError.withContext(suffix: String): DownloadError =
    when (this) {
        is DownloadError.ContentUnavailable -> DownloadError.ContentUnavailable("$message$suffix", this)
        is DownloadError.NoMedia -> DownloadError.NoMedia("$message$suffix", this)
        is DownloadError.UnsupportedPlatform -> DownloadError.UnsupportedPlatform("$message$suffix", this)
        is DownloadError.DownloadFailed -> DownloadError.DownloadFailed("$message$suffix", this)
        is DownloadError.NotImplemented -> DownloadError.NotImplemented("$message$suffix", this)
        is DownloadError.RateLimited -> DownloadError.RateLimited("$message$suffix", this)
    }
