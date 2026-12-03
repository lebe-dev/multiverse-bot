package ru.tinyops.android.multiverse.core.usecase.transfer

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.StoryMedia
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher
import java.time.Instant

internal class FakeTransferYoutubeStore : SubscriptionStore {
    private val subscriptions = MutableStateFlow<List<YoutubeSubscription>>(emptyList())
    private val seen = mutableSetOf<Pair<String, String>>()
    private val failing = mutableSetOf<String>()

    fun fail(channelId: String) {
        failing += channelId
    }

    fun seenVideos(): Set<Pair<String, String>> = seen.toSet()

    override fun observeSubscriptions(): Flow<List<YoutubeSubscription>> = subscriptions.asStateFlow()

    override suspend fun subscriptions(): List<YoutubeSubscription> = subscriptions.value

    override suspend fun channelIds(): List<String> = subscriptions.value.map { it.channelId }

    override suspend fun addSubscription(
        channelId: String,
        channelName: String,
    ) {
        if (channelId in failing) error("store failed")
        if (subscriptions.value.any { it.channelId == channelId }) throw AlreadySubscribedException()
        subscriptions.value += YoutubeSubscription(channelId, channelName, Instant.EPOCH)
    }

    override suspend fun removeSubscription(channelId: String) {
        subscriptions.value = subscriptions.value.filterNot { it.channelId == channelId }
    }

    override suspend fun hasSeenVideo(
        channelId: String,
        videoId: String,
    ): Boolean = (channelId to videoId) in seen

    override suspend fun markVideoSeen(
        channelId: String,
        videoId: String,
    ) {
        seen += channelId to videoId
    }

    override suspend fun cleanupSeen(olderThan: Instant): Int = 0
}

internal class FakeTransferStoryStore : StorySubscriptionStore {
    private val subscriptions = MutableStateFlow<List<StorySubscription>>(emptyList())
    private val seen = mutableSetOf<Pair<String, String>>()

    fun seenStories(): Set<Pair<String, String>> = seen.toSet()

    override fun observeSubscriptions(): Flow<List<StorySubscription>> = subscriptions.asStateFlow()

    override suspend fun subscriptions(): List<StorySubscription> = subscriptions.value

    override suspend fun usernames(): List<String> = subscriptions.value.map { it.username }

    override suspend fun addSubscription(username: String) {
        if (subscriptions.value.any { it.username == username }) throw AlreadySubscribedException()
        subscriptions.value += StorySubscription(username, Instant.EPOCH)
    }

    override suspend fun removeSubscription(username: String) {
        subscriptions.value = subscriptions.value.filterNot { it.username == username }
    }

    override suspend fun hasSeenStory(
        username: String,
        storyId: String,
    ): Boolean = (username to storyId) in seen

    override suspend fun markStorySeen(
        username: String,
        storyId: String,
    ) {
        seen += username to storyId
    }

    override suspend fun cleanupSeen(olderThan: Instant): Int = 0
}

internal class FakeTransferPostStore : PostSubscriptionStore {
    private val subscriptions = MutableStateFlow<List<PostSubscription>>(emptyList())
    private val seen = mutableSetOf<Pair<String, String>>()

    fun seenPosts(): Set<Pair<String, String>> = seen.toSet()

    override fun observeSubscriptions(): Flow<List<PostSubscription>> = subscriptions.asStateFlow()

    override suspend fun subscriptions(): List<PostSubscription> = subscriptions.value

    override suspend fun usernames(): List<String> = subscriptions.value.map { it.username }

    override suspend fun addSubscription(username: String) {
        if (subscriptions.value.any { it.username == username }) throw AlreadySubscribedException()
        subscriptions.value += PostSubscription(username, Instant.EPOCH)
    }

    override suspend fun removeSubscription(username: String) {
        subscriptions.value = subscriptions.value.filterNot { it.username == username }
    }

    override suspend fun hasSeenPost(
        username: String,
        postId: String,
    ): Boolean = (username to postId) in seen

    override suspend fun markPostSeen(
        username: String,
        postId: String,
    ) {
        seen += username to postId
    }

    override suspend fun cleanupSeen(olderThan: Instant): Int = 0
}

internal class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<AppSettings> = state.asStateFlow()

    override suspend fun current(): AppSettings = state.value

    override suspend fun update(settings: AppSettings) {
        state.value = settings
    }
}

internal class FakeYoutubeFeed(
    var items: List<FeedVideo> = emptyList(),
    private val error: Throwable? = null,
) : YoutubeFeedFetcher {
    val fetchedChannels = mutableListOf<String>()

    override suspend fun fetchFeed(channelId: String): List<FeedVideo> {
        fetchedChannels += channelId
        error?.let { throw it }
        return items
    }
}

internal class FakeStorySource(
    var items: List<StoryItem> = emptyList(),
    private val error: Throwable? = null,
) : StoryFetcher {
    val fetchedUsernames = mutableListOf<String>()

    override suspend fun fetchStoryIds(username: String): List<StoryItem> {
        fetchedUsernames += username
        error?.let { throw it }
        return items
    }

    override suspend fun downloadStory(
        username: String,
        storyId: String,
    ): StoryMedia = StoryMedia(storyId, username, "", MediaType.PHOTO, 0)
}

internal class FakePostSource(
    var items: List<PostItem> = emptyList(),
    private val error: Throwable? = null,
) : PostFetcher {
    val fetchedUsernames = mutableListOf<String>()

    override suspend fun fetchPosts(username: String): List<PostItem> {
        fetchedUsernames += username
        error?.let { throw it }
        return items
    }
}
