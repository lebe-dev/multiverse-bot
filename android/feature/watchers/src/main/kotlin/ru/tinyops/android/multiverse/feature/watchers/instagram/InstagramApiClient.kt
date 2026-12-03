@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.StoryMetadataEnricher
import ru.tinyops.android.multiverse.core.domain.StoryReshare
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpRequest
import java.io.IOException
import java.net.URLEncoder

/** Reads story metadata from the Instagram REST API to detect reshared stories. */
class InstagramApiClient(
    private val engine: HttpEngine,
    private val cookies: CookieMaterializer,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val userAgent: String = DEFAULT_USER_AGENT,
) : StoryMetadataEnricher {
    private val mutex = Mutex()
    private val userIds = mutableMapOf<String, String>()

    override suspend fun enrich(
        username: String,
        storyId: String,
    ): StoryReshare? {
        val userId = resolveUserId(username)
        val item = fetchReelsMedia(userId).firstOrNull { InstagramJson.matchStoryId(it, storyId) } ?: return null
        val reshareUser = item.reshareUsername ?: return null
        return StoryReshare(username = reshareUser, storyId = item.reshareStoryId.orEmpty())
    }

    private suspend fun resolveUserId(username: String): String {
        mutex.withLock { userIds[username] }?.let { return it }

        val encoded = URLEncoder.encode(username, Charsets.UTF_8.name())
        val response =
            engine.execute(
                HttpRequest(
                    url = "$baseUrl/api/v1/users/web_profile_info/?username=$encoded",
                    headers = headers(),
                ),
            )
        if (!response.isSuccessful) throw IOException("instagram profile API returned ${response.statusCode}")

        val id = InstagramJson.parseUserId(response.bodyText())
        mutex.withLock { userIds[username] = id }
        return id
    }

    private suspend fun fetchReelsMedia(userId: String): List<ReelsItem> {
        val encoded = URLEncoder.encode(userId, Charsets.UTF_8.name())
        val response =
            engine.execute(
                HttpRequest(
                    url = "$baseUrl/api/v1/feed/reels_media/?reel_ids=$encoded",
                    headers = headers(),
                ),
            )
        if (!response.isSuccessful) throw IOException("instagram reels media API returned ${response.statusCode}")
        return InstagramJson.parseReelsMedia(response.bodyText())
    }

    private suspend fun headers(): Map<String, String> {
        val headers =
            mutableMapOf(
                "User-Agent" to userAgent,
                "X-IG-App-ID" to APP_ID,
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "*/*",
            )
        val file =
            try {
                cookies.materialize(Platform.INSTAGRAM)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                null
            }
        val jar = file?.let { NetscapeCookieReader.read(it, "instagram.com") }.orEmpty()
        if (jar.isNotEmpty()) headers["Cookie"] = NetscapeCookieReader.header(jar)
        return headers
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.instagram.com"
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private const val APP_ID = "936619743392459"
    }
}
