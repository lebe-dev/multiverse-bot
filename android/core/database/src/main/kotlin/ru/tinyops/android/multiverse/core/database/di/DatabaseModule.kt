package ru.tinyops.android.multiverse.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ru.tinyops.android.multiverse.core.database.MIGRATION_1_2
import ru.tinyops.android.multiverse.core.database.MIGRATION_2_3
import ru.tinyops.android.multiverse.core.database.MIGRATION_3_4
import ru.tinyops.android.multiverse.core.database.MultiverseDatabase
import ru.tinyops.android.multiverse.core.database.dao.CookieDao
import ru.tinyops.android.multiverse.core.database.dao.DownloadJobDao
import ru.tinyops.android.multiverse.core.database.dao.MediaLibraryDao
import ru.tinyops.android.multiverse.core.database.dao.PlaybackPositionDao
import ru.tinyops.android.multiverse.core.database.dao.PostSubscriptionDao
import ru.tinyops.android.multiverse.core.database.dao.StorySubscriptionDao
import ru.tinyops.android.multiverse.core.database.dao.YoutubeSubscriptionDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): MultiverseDatabase =
        Room.databaseBuilder(context, MultiverseDatabase::class.java, MultiverseDatabase.NAME)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()

    @Provides
    fun provideYoutubeSubscriptionDao(database: MultiverseDatabase): YoutubeSubscriptionDao =
        database.youtubeSubscriptionDao()

    @Provides
    fun provideStorySubscriptionDao(database: MultiverseDatabase): StorySubscriptionDao =
        database.storySubscriptionDao()

    @Provides
    fun providePostSubscriptionDao(database: MultiverseDatabase): PostSubscriptionDao = database.postSubscriptionDao()

    @Provides
    fun provideCookieDao(database: MultiverseDatabase): CookieDao = database.cookieDao()

    @Provides
    fun provideMediaLibraryDao(database: MultiverseDatabase): MediaLibraryDao = database.mediaLibraryDao()

    @Provides
    fun provideDownloadJobDao(database: MultiverseDatabase): DownloadJobDao = database.downloadJobDao()

    @Provides
    fun providePlaybackPositionDao(database: MultiverseDatabase): PlaybackPositionDao = database.playbackPositionDao()
}
