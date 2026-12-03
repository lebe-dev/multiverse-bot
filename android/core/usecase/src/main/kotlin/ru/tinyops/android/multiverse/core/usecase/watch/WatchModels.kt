package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.flow.StateFlow
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.StoryItem
import java.time.Instant

/** A watched source kind. Every kind has its own poll cycle and notification feed. */
enum class WatcherKind {
    YOUTUBE,
    INSTAGRAM_STORIES,
    INSTAGRAM_POSTS,
}

/** A discovered item shown in the recent feed of the Watchers screen. */
data class WatcherEvent(
    val id: String,
    val kind: WatcherKind,
    val title: String,
    val subtitle: String,
    val url: String,
    val detectedAt: Instant,
)

/** Upper bounds for watched sources. */
data class WatchLimits(
    val maxSubscriptions: Int = 20,
    val maxChannels: Int = 100,
)

/** A channel resolved from user input. */
data class ResolvedChannel(
    val channelId: String,
    val channelName: String,
)

/** Lists the recent videos of a YouTube channel. */
fun interface YoutubeFeedFetcher {
    suspend fun fetchFeed(channelId: String): List<FeedVideo>
}

/** Validates and normalizes a YouTube channel URL, handle, or ID. */
fun interface YoutubeChannelResolver {
    suspend fun resolve(input: String): ResolvedChannel
}

/** Delivers new watched items to the user. */
interface WatchNotifier {
    suspend fun notifyNewVideo(video: FeedVideo)

    suspend fun notifyNewStory(story: StoryItem)

    suspend fun notifyNewPost(post: PostItem)
}

/** Failures of subscription input validation and limits. */
sealed class WatchError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class ChannelNotFound(
        cause: Throwable? = null,
    ) : WatchError("channel not found", cause)

    class UsernameNotFound(
        cause: Throwable? = null,
    ) : WatchError("username not found", cause)

    class MaxSubscriptions : WatchError("subscription limit reached")

    class MaxChannels : WatchError("channel limit reached")
}

/** Persists the recent watcher feed and the last successful poll time per kind. */
interface WatcherStateStore {
    val events: StateFlow<List<WatcherEvent>>

    val lastChecked: StateFlow<Map<WatcherKind, Instant>>

    suspend fun addEvent(event: WatcherEvent)

    suspend fun markChecked(
        kind: WatcherKind,
        at: Instant,
    )

    suspend fun clearEvents()
}
