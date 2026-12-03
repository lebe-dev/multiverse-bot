package ru.tinyops.android.multiverse.feature.settings.backup

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.usecase.transfer.TransferService
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher
import javax.inject.Singleton

/** Backup dependencies shared by the Settings screen and the document pickers. */
@Module
@InstallIn(SingletonComponent::class)
object BackupModule {
    @Provides
    @Singleton
    fun provideTransferService(
        subscriptions: SubscriptionStore,
        stories: StorySubscriptionStore,
        posts: PostSubscriptionStore,
        settings: SettingsRepository,
        youtubeFeed: YoutubeFeedFetcher,
        storyFetcher: StoryFetcher,
        postFetcher: PostFetcher,
    ): TransferService =
        TransferService(
            subscriptions = subscriptions,
            stories = stories,
            posts = posts,
            settings = settings,
            youtubeFeed = youtubeFeed,
            storyFetcher = storyFetcher,
            postFetcher = postFetcher,
        )

    @Provides
    @Singleton
    fun provideBackupDocumentManager(
        @ApplicationContext context: Context,
        transfer: TransferService,
    ): BackupDocumentManager = BackupDocumentManager(context.contentResolver, transfer)
}
