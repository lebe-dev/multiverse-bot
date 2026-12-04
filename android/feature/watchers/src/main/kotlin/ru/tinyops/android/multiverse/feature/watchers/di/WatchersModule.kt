package ru.tinyops.android.multiverse.feature.watchers.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StoryMetadataEnricher
import ru.tinyops.android.multiverse.core.domain.StoryResolver
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpEngines
import ru.tinyops.android.multiverse.core.usecase.watch.FileWatcherStateStore
import ru.tinyops.android.multiverse.core.usecase.watch.PostWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.StoryWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatchNotifier
import ru.tinyops.android.multiverse.core.usecase.watch.WatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherStateStore
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YoutubeDlInitializer
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YoutubeDlProcessRunner
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProcessRunner
import ru.tinyops.android.multiverse.feature.watchers.instagram.InstagramApiClient
import ru.tinyops.android.multiverse.feature.watchers.instagram.InstagramPostFetcher
import ru.tinyops.android.multiverse.feature.watchers.instagram.InstagramStoryFetcher
import ru.tinyops.android.multiverse.feature.watchers.instagram.InstagramUsernameResolver
import ru.tinyops.android.multiverse.feature.watchers.notify.AndroidWatchNotifier
import ru.tinyops.android.multiverse.feature.watchers.notify.WatcherNotifications
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduleBackend
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduler
import ru.tinyops.android.multiverse.feature.watchers.schedule.WorkManagerWatcherScheduleBackend
import ru.tinyops.android.multiverse.feature.watchers.youtube.YoutubeChannelResolver
import ru.tinyops.android.multiverse.feature.watchers.youtube.YoutubeFeedFetcher
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeChannelResolver as YoutubeChannelPort
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher as YoutubeFeedPort

/** OkHttp engine used by the watcher feed and Instagram API clients. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class WatcherHttpEngine

@Module
@InstallIn(SingletonComponent::class)
object WatchersModule {
    private const val STATE_FILE = "watcher-state.json"
    private const val STORY_DIRECTORY = "watch-stories"

    @Provides
    @Singleton
    @WatcherHttpEngine
    fun provideHttpEngine(): HttpEngine = HttpEngines.okHttp()

    @Provides
    @Singleton
    fun provideWatcherStateStore(
        @ApplicationContext context: Context,
    ): WatcherStateStore = FileWatcherStateStore(File(context.filesDir, STATE_FILE))

    @Provides
    @Singleton
    fun provideYtDlpRunner(initializer: YoutubeDlInitializer): YtDlpProcessRunner = YoutubeDlProcessRunner(initializer)

    @Provides
    @Singleton
    fun provideYoutubeFeedFetcher(
        @WatcherHttpEngine engine: HttpEngine,
    ): YoutubeFeedPort = YoutubeFeedFetcher(engine)

    @Provides
    @Singleton
    fun provideYoutubeChannelResolver(
        feed: YoutubeFeedPort,
        runner: YtDlpProcessRunner,
        cookies: CookieMaterializer,
    ): YoutubeChannelPort = YoutubeChannelResolver(feed, runner, cookies)

    @Provides
    @Singleton
    fun provideStoryResolver(): StoryResolver = InstagramUsernameResolver()

    @Provides
    @Singleton
    fun provideStoryFetcher(
        runner: YtDlpProcessRunner,
        cookies: CookieMaterializer,
        errorReporter: ErrorReporter,
        @ApplicationContext context: Context,
    ): StoryFetcher =
        InstagramStoryFetcher(
            runner = runner,
            cookies = cookies,
            workDirectory = File(context.cacheDir, STORY_DIRECTORY),
            errorReporter = errorReporter,
        )

    @Provides
    @Singleton
    fun providePostFetcher(
        runner: YtDlpProcessRunner,
        cookies: CookieMaterializer,
        errorReporter: ErrorReporter,
    ): PostFetcher = InstagramPostFetcher(runner, cookies, errorReporter = errorReporter)

    @Provides
    @Singleton
    fun provideStoryMetadataEnricher(
        @WatcherHttpEngine engine: HttpEngine,
        cookies: CookieMaterializer,
        errorReporter: ErrorReporter,
    ): StoryMetadataEnricher = InstagramApiClient(engine, cookies, errorReporter = errorReporter)

    @Provides
    @Singleton
    fun provideWatchNotifier(
        settings: SettingsRepository,
        state: WatcherStateStore,
        notifications: WatcherNotifications,
        enqueuer: DownloadEnqueuer,
        enricher: StoryMetadataEnricher,
    ): WatchNotifier = AndroidWatchNotifier(settings, state, notifications, enqueuer, enricher)

    @Provides
    @Singleton
    fun provideWatchService(
        store: SubscriptionStore,
        fetcher: YoutubeFeedPort,
        resolver: YoutubeChannelPort,
        notifier: WatchNotifier,
    ): WatchService = WatchService(store, fetcher, resolver, notifier)

    @Provides
    @Singleton
    fun provideStoryWatchService(
        store: StorySubscriptionStore,
        fetcher: StoryFetcher,
        resolver: StoryResolver,
        notifier: WatchNotifier,
    ): StoryWatchService = StoryWatchService(store, fetcher, resolver, notifier)

    @Provides
    @Singleton
    fun providePostWatchService(
        store: PostSubscriptionStore,
        fetcher: PostFetcher,
        resolver: StoryResolver,
        notifier: WatchNotifier,
    ): PostWatchService = PostWatchService(store, fetcher, resolver, notifier)

    @Provides
    @Singleton
    fun provideScheduleBackend(
        @ApplicationContext context: Context,
    ): WatcherScheduleBackend = WorkManagerWatcherScheduleBackend(context)

    @Provides
    @Singleton
    fun provideWatcherScheduler(
        settings: SettingsRepository,
        backend: WatcherScheduleBackend,
    ): WatcherScheduler = WatcherScheduler(settings, backend)
}
