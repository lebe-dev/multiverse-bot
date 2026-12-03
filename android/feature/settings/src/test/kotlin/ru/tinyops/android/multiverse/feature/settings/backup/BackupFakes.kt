package ru.tinyops.android.multiverse.feature.settings.backup

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.AppSettings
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

internal class BackupSubscriptionStore : SubscriptionStore {
    private val state = MutableStateFlow<List<YoutubeSubscription>>(emptyList())

    override fun observeSubscriptions(): Flow<List<YoutubeSubscription>> = state.asStateFlow()

    override suspend fun subscriptions(): List<YoutubeSubscription> = state.value

    override suspend fun channelIds(): List<String> = state.value.map { it.channelId }

    override suspend fun addSubscription(
        channelId: String,
        channelName: String,
    ) {
        if (state.value.any { it.channelId == channelId }) throw AlreadySubscribedException()
        state.value += YoutubeSubscription(channelId, channelName, Instant.EPOCH)
    }

    override suspend fun removeSubscription(channelId: String) = error("not used")

    override suspend fun hasSeenVideo(
        channelId: String,
        videoId: String,
    ): Boolean = false

    override suspend fun markVideoSeen(
        channelId: String,
        videoId: String,
    ) = Unit

    override suspend fun cleanupSeen(olderThan: Instant): Int = 0
}

internal class BackupStoryStore : StorySubscriptionStore {
    private val state = MutableStateFlow<List<StorySubscription>>(emptyList())

    override fun observeSubscriptions(): Flow<List<StorySubscription>> = state.asStateFlow()

    override suspend fun subscriptions(): List<StorySubscription> = state.value

    override suspend fun usernames(): List<String> = state.value.map { it.username }

    override suspend fun addSubscription(username: String) {
        if (state.value.any { it.username == username }) throw AlreadySubscribedException()
        state.value += StorySubscription(username, Instant.EPOCH)
    }

    override suspend fun removeSubscription(username: String) = error("not used")

    override suspend fun hasSeenStory(
        username: String,
        storyId: String,
    ): Boolean = false

    override suspend fun markStorySeen(
        username: String,
        storyId: String,
    ) = Unit

    override suspend fun cleanupSeen(olderThan: Instant): Int = 0
}

internal class BackupPostStore : PostSubscriptionStore {
    private val state = MutableStateFlow<List<PostSubscription>>(emptyList())

    override fun observeSubscriptions(): Flow<List<PostSubscription>> = state.asStateFlow()

    override suspend fun subscriptions(): List<PostSubscription> = state.value

    override suspend fun usernames(): List<String> = state.value.map { it.username }

    override suspend fun addSubscription(username: String) {
        if (state.value.any { it.username == username }) throw AlreadySubscribedException()
        state.value += PostSubscription(username, Instant.EPOCH)
    }

    override suspend fun removeSubscription(username: String) = error("not used")

    override suspend fun hasSeenPost(
        username: String,
        postId: String,
    ): Boolean = false

    override suspend fun markPostSeen(
        username: String,
        postId: String,
    ) = Unit

    override suspend fun cleanupSeen(olderThan: Instant): Int = 0
}

internal class BackupSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<AppSettings> = state.asStateFlow()

    override suspend fun current(): AppSettings = state.value

    override suspend fun update(settings: AppSettings) {
        state.value = settings
    }
}

internal val backupYoutubeFeed = YoutubeFeedFetcher { emptyList() }

internal object BackupStoryFetcher : StoryFetcher {
    override suspend fun fetchStoryIds(username: String): List<StoryItem> = emptyList()

    override suspend fun downloadStory(
        username: String,
        storyId: String,
    ): StoryMedia = StoryMedia(storyId, username, "", MediaType.PHOTO, 0)
}

internal object BackupPostFetcher : PostFetcher {
    override suspend fun fetchPosts(username: String): List<PostItem> = emptyList()
}
