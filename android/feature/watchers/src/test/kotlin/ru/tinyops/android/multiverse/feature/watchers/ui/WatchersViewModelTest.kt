package ru.tinyops.android.multiverse.feature.watchers.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.StoryMedia
import ru.tinyops.android.multiverse.core.domain.StoryResolver
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import ru.tinyops.android.multiverse.core.usecase.watch.PostWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.ResolvedChannel
import ru.tinyops.android.multiverse.core.usecase.watch.StoryWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatchError
import ru.tinyops.android.multiverse.core.usecase.watch.WatchNotifier
import ru.tinyops.android.multiverse.core.usecase.watch.WatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherStateStore
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeChannelResolver
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher
import ru.tinyops.android.multiverse.feature.downloader.detector.SharedLinkDetector
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduleBackend
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduleSpec
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduler
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchersViewModelTest {
    @get:Rule
    val mainRule = WatchersMainDispatcherRule()

    @Test
    fun `subscribe handles blank input expected errors and unexpected failures`() =
        runTest(mainRule.dispatcher) {
            val reporter = RecordingWatchersErrorReporter()
            val resolver = FakeYoutubeChannelResolver()
            val viewModel = createViewModel(youtubeResolver = resolver, errorReporter = reporter)
            advanceUntilIdle()

            viewModel.subscribe("   ")
            advanceUntilIdle()
            assertEquals(WatcherMessage.INVALID_INPUT, viewModel.uiState.value.message)

            resolver.error = WatchError.ChannelNotFound()
            viewModel.subscribe("@missing")
            advanceUntilIdle()
            assertEquals(WatcherMessage.INVALID_INPUT, viewModel.uiState.value.message)
            assertEquals(1, reporter.warnings.size)
            assertTrue(reporter.errors.isEmpty())

            resolver.error = IllegalStateException("unexpected crash")
            viewModel.subscribe("@broken")
            advanceUntilIdle()
            assertEquals(WatcherMessage.FAILED, viewModel.uiState.value.message)
            assertEquals(1, reporter.errors.size)
        }

    @Test
    fun `refresh reports error when poll fails`() =
        runTest(mainRule.dispatcher) {
            val reporter = RecordingWatchersErrorReporter()
            val subStore = FakeYoutubeSubStore().apply { failChannelIds = true }
            val viewModel = createViewModel(youtubeStore = subStore, errorReporter = reporter)
            advanceUntilIdle()

            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(WatcherMessage.FAILED, viewModel.uiState.value.message)
            assertEquals(1, reporter.errors.size)
        }

    private fun createViewModel(
        youtubeStore: SubscriptionStore = FakeYoutubeSubStore(),
        youtubeResolver: YoutubeChannelResolver = FakeYoutubeChannelResolver(),
        youtubeFeed: YoutubeFeedFetcher = FakeYoutubeFeed(),
        errorReporter: ErrorReporter = RecordingWatchersErrorReporter(),
    ): WatchersViewModel {
        val settings = FakeWatchersSettingsRepository()
        val stateStore = FakeWatcherStateStore()
        val notifier =
            object : WatchNotifier {
                override suspend fun notifyNewVideo(video: FeedVideo) = Unit

                override suspend fun notifyNewStory(story: StoryItem) = Unit

                override suspend fun notifyNewPost(post: PostItem) = Unit
            }
        val storyResolver =
            object : StoryResolver {
                override suspend fun resolve(input: String): String = input
            }
        val scheduler = WatcherScheduler(settings, NoopScheduleBackend())
        val enqueuer =
            DownloadEnqueuer(
                context = RuntimeEnvironment.getApplication(),
                jobs = NoopJobStore(),
                settings = settings,
                detector = SharedLinkDetector(settings),
            )
        return WatchersViewModel(
            youtube = WatchService(youtubeStore, youtubeFeed, youtubeResolver, notifier),
            stories = StoryWatchService(FakeStorySubStore(), FakeStoryFetcher(), storyResolver, notifier),
            posts = PostWatchService(FakePostSubStore(), FakePostFetcher(), storyResolver, notifier),
            settings = settings,
            stateStore = stateStore,
            scheduler = scheduler,
            enqueuer = enqueuer,
            errorReporter = errorReporter,
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WatchersMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

private class FakeWatchersSettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(AppSettings())

    override val settings: Flow<AppSettings> = state.asStateFlow()

    override suspend fun current(): AppSettings = state.value

    override suspend fun update(settings: AppSettings) {
        state.value = settings
    }
}

private class FakeWatcherStateStore : WatcherStateStore {
    override val lastChecked: StateFlow<Map<WatcherKind, Instant>> = MutableStateFlow(emptyMap())
    override val events: StateFlow<List<WatcherEvent>> = MutableStateFlow(emptyList())

    override suspend fun addEvent(event: WatcherEvent) = Unit

    override suspend fun markChecked(
        kind: WatcherKind,
        at: Instant,
    ) = Unit

    override suspend fun clearEvents() = Unit
}

private class NoopScheduleBackend : WatcherScheduleBackend {
    override fun schedule(spec: WatcherScheduleSpec) = Unit

    override fun cancel(name: String) = Unit
}

private class NoopJobStore : DownloadJobStore {
    override fun observeActive(): Flow<List<DownloadJob>> = MutableStateFlow(emptyList())

    override fun observeAll(): Flow<List<DownloadJob>> = MutableStateFlow(emptyList())

    override suspend fun active(): List<DownloadJob> = emptyList()

    override suspend fun save(job: DownloadJob) = Unit

    override suspend fun updateProgress(
        id: String,
        progress: Int,
        status: DownloadStatus,
    ) = Unit

    override suspend fun delete(id: String) = Unit

    override suspend fun deleteCompleted(): Int = 0
}

private class FakeYoutubeChannelResolver : YoutubeChannelResolver {
    var error: Throwable? = null

    override suspend fun resolve(input: String): ResolvedChannel {
        error?.let { throw it }
        return ResolvedChannel("UC123", "Channel")
    }
}

private class FakeYoutubeFeed(
    private val fail: Boolean = false,
) : YoutubeFeedFetcher {
    override suspend fun fetchFeed(channelId: String): List<FeedVideo> {
        if (fail) error("feed unavailable")
        return emptyList()
    }
}

private class FakeYoutubeSubStore : SubscriptionStore {
    private val state = MutableStateFlow<List<YoutubeSubscription>>(emptyList())
    var failChannelIds = false

    fun addDirect(
        channelId: String,
        name: String,
    ) {
        state.value += YoutubeSubscription(channelId, name, Instant.EPOCH)
    }

    override fun observeSubscriptions(): Flow<List<YoutubeSubscription>> = state.asStateFlow()

    override suspend fun subscriptions(): List<YoutubeSubscription> = state.value

    override suspend fun channelIds(): List<String> {
        if (failChannelIds) error("database error")
        return state.value.map { it.channelId }
    }

    override suspend fun addSubscription(
        channelId: String,
        channelName: String,
    ) {
        if (state.value.any { it.channelId == channelId }) throw AlreadySubscribedException()
        addDirect(channelId, channelName)
    }

    override suspend fun removeSubscription(channelId: String) = Unit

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

private class FakeStorySubStore : StorySubscriptionStore {
    override fun observeSubscriptions(): Flow<List<StorySubscription>> = MutableStateFlow(emptyList())

    override suspend fun subscriptions(): List<StorySubscription> = emptyList()

    override suspend fun usernames(): List<String> = emptyList()

    override suspend fun addSubscription(username: String) = Unit

    override suspend fun removeSubscription(username: String) = Unit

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

private class FakePostSubStore : PostSubscriptionStore {
    override fun observeSubscriptions(): Flow<List<PostSubscription>> = MutableStateFlow(emptyList())

    override suspend fun subscriptions(): List<PostSubscription> = emptyList()

    override suspend fun usernames(): List<String> = emptyList()

    override suspend fun addSubscription(username: String) = Unit

    override suspend fun removeSubscription(username: String) = Unit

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

private class FakeStoryFetcher : StoryFetcher {
    override suspend fun fetchStoryIds(username: String): List<StoryItem> = emptyList()

    override suspend fun downloadStory(
        username: String,
        storyId: String,
    ): StoryMedia = error("unused")
}

private class FakePostFetcher : PostFetcher {
    override suspend fun fetchPosts(username: String): List<PostItem> = emptyList()
}

private class RecordingWatchersErrorReporter : ErrorReporter {
    val errors = mutableListOf<String>()
    val warnings = mutableListOf<String>()

    override fun reportError(
        tag: String,
        message: String,
        error: Throwable?,
    ) {
        errors += "$tag: $message"
    }

    override fun reportWarning(
        tag: String,
        message: String,
        error: Throwable?,
    ) {
        warnings += "$tag: $message"
    }
}
