package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.StoryMedia
import ru.tinyops.android.multiverse.core.domain.StoryResolver
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

internal class FakeSubscriptionStore : SubscriptionStore {
    private val subscriptions = MutableStateFlow<List<YoutubeSubscription>>(emptyList())
    private val seen = mutableMapOf<Pair<String, String>, Instant>()

    var lastCleanupCutoff: Instant? = null
        private set

    override fun observeSubscriptions(): Flow<List<YoutubeSubscription>> = subscriptions

    override suspend fun subscriptions(): List<YoutubeSubscription> = subscriptions.value

    override suspend fun channelIds(): List<String> = subscriptions.value.map { it.channelId }

    override suspend fun addSubscription(
        channelId: String,
        channelName: String,
    ) {
        if (subscriptions.value.any { it.channelId == channelId }) throw AlreadySubscribedException()
        subscriptions.value += YoutubeSubscription(channelId, channelName, Instant.now())
    }

    override suspend fun removeSubscription(channelId: String) {
        if (subscriptions.value.none { it.channelId == channelId }) throw NotSubscribedException()
        subscriptions.value = subscriptions.value.filterNot { it.channelId == channelId }
        seen.keys.removeAll { it.first == channelId }
    }

    override suspend fun hasSeenVideo(
        channelId: String,
        videoId: String,
    ): Boolean = seen.containsKey(channelId to videoId)

    override suspend fun markVideoSeen(
        channelId: String,
        videoId: String,
    ) {
        seen[channelId to videoId] = Instant.now()
    }

    override suspend fun cleanupSeen(olderThan: Instant): Int {
        lastCleanupCutoff = olderThan
        return 0
    }
}

internal class FakeStorySubscriptionStore : StorySubscriptionStore {
    private val subscriptions = MutableStateFlow<List<StorySubscription>>(emptyList())
    private val seen = mutableMapOf<Pair<String, String>, Instant>()

    var lastCleanupCutoff: Instant? = null
        private set

    override fun observeSubscriptions(): Flow<List<StorySubscription>> = subscriptions

    override suspend fun subscriptions(): List<StorySubscription> = subscriptions.value

    override suspend fun usernames(): List<String> = subscriptions.value.map { it.username }

    override suspend fun addSubscription(username: String) {
        if (subscriptions.value.any { it.username == username }) throw AlreadySubscribedException()
        subscriptions.value += StorySubscription(username, Instant.now())
    }

    override suspend fun removeSubscription(username: String) {
        if (subscriptions.value.none { it.username == username }) throw NotSubscribedException()
        subscriptions.value = subscriptions.value.filterNot { it.username == username }
        seen.keys.removeAll { it.first == username }
    }

    override suspend fun hasSeenStory(
        username: String,
        storyId: String,
    ): Boolean = seen.containsKey(username to storyId)

    override suspend fun markStorySeen(
        username: String,
        storyId: String,
    ) {
        seen[username to storyId] = Instant.now()
    }

    override suspend fun cleanupSeen(olderThan: Instant): Int {
        lastCleanupCutoff = olderThan
        return 0
    }
}

internal class FakePostSubscriptionStore : PostSubscriptionStore {
    private val subscriptions = MutableStateFlow<List<PostSubscription>>(emptyList())
    private val seen = mutableMapOf<Pair<String, String>, Instant>()

    var lastCleanupCutoff: Instant? = null
        private set

    override fun observeSubscriptions(): Flow<List<PostSubscription>> = subscriptions

    override suspend fun subscriptions(): List<PostSubscription> = subscriptions.value

    override suspend fun usernames(): List<String> = subscriptions.value.map { it.username }

    override suspend fun addSubscription(username: String) {
        if (subscriptions.value.any { it.username == username }) throw AlreadySubscribedException()
        subscriptions.value += PostSubscription(username, Instant.now())
    }

    override suspend fun removeSubscription(username: String) {
        if (subscriptions.value.none { it.username == username }) throw NotSubscribedException()
        subscriptions.value = subscriptions.value.filterNot { it.username == username }
        seen.keys.removeAll { it.first == username }
    }

    override suspend fun hasSeenPost(
        username: String,
        postId: String,
    ): Boolean = seen.containsKey(username to postId)

    override suspend fun markPostSeen(
        username: String,
        postId: String,
    ) {
        seen[username to postId] = Instant.now()
    }

    override suspend fun cleanupSeen(olderThan: Instant): Int {
        lastCleanupCutoff = olderThan
        return 0
    }
}

internal class RecordingNotifier : WatchNotifier {
    val videos = mutableListOf<FeedVideo>()
    val stories = mutableListOf<StoryItem>()
    val posts = mutableListOf<PostItem>()
    var fail = false

    override suspend fun notifyNewVideo(video: FeedVideo) {
        if (fail) error("notify failed")
        videos += video
    }

    override suspend fun notifyNewStory(story: StoryItem) {
        if (fail) error("notify failed")
        stories += story
    }

    override suspend fun notifyNewPost(post: PostItem) {
        if (fail) error("notify failed")
        posts += post
    }
}

internal class RecordingStoryFetcher : ru.tinyops.android.multiverse.core.domain.StoryFetcher {
    var items: List<StoryItem> = emptyList()
    var error: Throwable? = null
    val downloaded = mutableListOf<String>()

    override suspend fun fetchStoryIds(username: String): List<StoryItem> {
        error?.let { throw it }
        return items
    }

    override suspend fun downloadStory(
        username: String,
        storyId: String,
    ): StoryMedia {
        downloaded += storyId
        return StoryMedia(storyId, username, "/tmp/story", ru.tinyops.android.multiverse.core.domain.MediaType.PHOTO, 1)
    }
}

internal class RecordingPostFetcher : ru.tinyops.android.multiverse.core.domain.PostFetcher {
    var items: List<PostItem> = emptyList()
    var error: Throwable? = null
    val fetchedUsernames = mutableListOf<String>()

    override suspend fun fetchPosts(username: String): List<PostItem> {
        fetchedUsernames += username
        error?.let { throw it }
        return items
    }
}

internal class FixedStoryResolver(
    private val username: String,
    private val error: Throwable? = null,
) : StoryResolver {
    override suspend fun resolve(input: String): String {
        error?.let { throw it }
        return username
    }
}

internal class FixedChannelResolver(
    private val channelId: String,
    private val channelName: String,
    private val error: Throwable? = null,
) : YoutubeChannelResolver {
    override suspend fun resolve(input: String): ResolvedChannel {
        error?.let { throw it }
        return ResolvedChannel(channelId, channelName)
    }
}

internal object FixedClock {
    val instant: Instant = Instant.parse("2026-03-01T12:00:00Z")

    val clock: Clock = Clock.fixed(instant, ZoneOffset.UTC)
}
