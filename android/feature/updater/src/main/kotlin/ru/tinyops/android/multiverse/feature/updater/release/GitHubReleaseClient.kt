package ru.tinyops.android.multiverse.feature.updater.release

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.tinyops.android.multiverse.feature.updater.ReleaseAsset
import ru.tinyops.android.multiverse.feature.updater.UpdateError
import ru.tinyops.android.multiverse.feature.updater.di.UpdaterHttpClient
import java.io.IOException
import java.time.Instant
import javax.inject.Inject

/** A release as returned by the GitHub Releases API. */
data class GitHubRelease(
    val tagName: String,
    val title: String,
    val body: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val publishedAt: Instant?,
    val assets: List<ReleaseAsset>,
)

/** Parsed answer of a release feed request. */
data class ReleaseFeed(
    val releases: List<GitHubRelease>,
    val etag: String?,
    val notModified: Boolean,
)

/**
 * Reads the shared release feed of the repository.
 *
 * The feed is shared with the bot, so it can contain releases without an Android APK.
 * Callers filter the result through [ReleaseSelector].
 */
class GitHubReleaseClient(
    private val httpClient: OkHttpClient,
    private val releasesUrl: String = DEFAULT_RELEASES_URL,
) {
    @Inject
    constructor(
        @UpdaterHttpClient httpClient: OkHttpClient,
    ) : this(httpClient, DEFAULT_RELEASES_URL)

    /** Fetches the feed, sending [ifNoneMatch] so an unchanged feed answers with 304. */
    suspend fun fetch(ifNoneMatch: String? = null): ReleaseFeed =
        withContext(Dispatchers.IO) {
            val request =
                Request.Builder()
                    .url(releasesUrl)
                    .header(HEADER_ACCEPT, ACCEPT_VALUE)
                    .apply { if (ifNoneMatch != null) header(HEADER_IF_NONE_MATCH, ifNoneMatch) }
                    .get()
                    .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    when {
                        response.code == HTTP_NOT_MODIFIED ->
                            ReleaseFeed(emptyList(), ifNoneMatch, notModified = true)
                        response.isSuccessful -> {
                            val body = response.body?.string().orEmpty()
                            ReleaseFeed(parseReleases(body), response.header(HEADER_ETAG), false)
                        }
                        response.code == HTTP_FORBIDDEN || response.code == HTTP_RATE_LIMITED ->
                            throw UpdateError.RateLimited(response.rateLimitReset())
                        else -> throw UpdateError.Server(response.code)
                    }
                }
            } catch (error: UpdateError) {
                throw error
            } catch (error: IOException) {
                throw UpdateError.Network("release feed request failed", error)
            }
        }

    private fun parseReleases(body: String): List<GitHubRelease> {
        val root =
            try {
                Json.parseToJsonElement(body)
            } catch (error: SerializationException) {
                throw UpdateError.InvalidResponse("malformed release feed", error)
            }
        val array = root as? JsonArray ?: throw UpdateError.InvalidResponse("release feed is not an array")
        return array.mapNotNull { (it as? JsonObject)?.toRelease() }
    }

    private fun JsonObject.toRelease(): GitHubRelease? {
        val tag = string("tag_name") ?: return null
        return GitHubRelease(
            tagName = tag,
            title = string("name") ?: tag,
            body = string("body").orEmpty(),
            draft = boolean("draft"),
            prerelease = boolean("prerelease"),
            publishedAt = string("published_at")?.toInstantOrNull(),
            assets = (this["assets"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.toAsset() },
        )
    }

    private fun JsonObject.toAsset(): ReleaseAsset? {
        val name = string("name") ?: return null
        val url = string("browser_download_url") ?: return null
        return ReleaseAsset(
            name = name,
            url = url,
            sizeBytes = (this["size"] as? JsonPrimitive)?.longOrNull ?: 0L,
        )
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun JsonObject.boolean(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

    private fun String.toInstantOrNull(): Instant? = runCatching { Instant.parse(this) }.getOrNull()

    private fun okhttp3.Response.rateLimitReset(): Instant? =
        header(HEADER_RATE_LIMIT_RESET)?.toLongOrNull()?.let { runCatching { Instant.ofEpochSecond(it) }.getOrNull() }

    companion object {
        const val DEFAULT_RELEASES_URL =
            "https://api.github.com/repos/lebe-dev/multiverse-bot/releases?per_page=20"

        const val HEADER_ACCEPT = "Accept"
        const val HEADER_ETAG = "ETag"
        const val HEADER_IF_NONE_MATCH = "If-None-Match"
        const val HEADER_RATE_LIMIT_RESET = "X-RateLimit-Reset"
        const val ACCEPT_VALUE = "application/vnd.github+json"

        private const val HTTP_NOT_MODIFIED = 304
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_RATE_LIMITED = 429
    }
}
