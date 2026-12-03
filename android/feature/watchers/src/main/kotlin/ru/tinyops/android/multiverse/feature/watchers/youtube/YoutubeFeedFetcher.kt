package ru.tinyops.android.multiverse.feature.watchers.youtube

import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpRequest
import java.io.IOException
import java.net.URLEncoder
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher as YoutubeFeedPort

/** Fetches and parses a channel's Atom feed. */
class YoutubeFeedFetcher(
    private val engine: HttpEngine,
    private val baseUrl: String = DEFAULT_BASE_URL,
) : YoutubeFeedPort {
    override suspend fun fetchFeed(channelId: String): List<FeedVideo> {
        val encoded = URLEncoder.encode(channelId, Charsets.UTF_8.name())
        val response = engine.execute(HttpRequest("$baseUrl/feeds/videos.xml?channel_id=$encoded"))
        if (!response.isSuccessful) {
            throw IOException("youtube feed returned ${response.statusCode}")
        }
        return YoutubeFeedParser.parse(response.bodyText())
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.youtube.com"
    }
}
