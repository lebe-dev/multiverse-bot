package ru.tinyops.android.multiverse.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import ru.tinyops.android.multiverse.core.database.dao.CookieDao
import ru.tinyops.android.multiverse.core.database.dao.DownloadJobDao
import ru.tinyops.android.multiverse.core.database.dao.MediaLibraryDao
import ru.tinyops.android.multiverse.core.database.dao.PlaybackPositionDao
import ru.tinyops.android.multiverse.core.database.dao.PostSubscriptionDao
import ru.tinyops.android.multiverse.core.database.dao.StorySubscriptionDao
import ru.tinyops.android.multiverse.core.database.dao.YoutubeSubscriptionDao
import ru.tinyops.android.multiverse.core.database.entity.CookieEntity
import ru.tinyops.android.multiverse.core.database.entity.DownloadJobEntity
import ru.tinyops.android.multiverse.core.database.entity.DownloadedMediaEntity
import ru.tinyops.android.multiverse.core.database.entity.PlaybackPositionEntity
import ru.tinyops.android.multiverse.core.database.entity.PostSubscriptionEntity
import ru.tinyops.android.multiverse.core.database.entity.SeenPostEntity
import ru.tinyops.android.multiverse.core.database.entity.SeenStoryEntity
import ru.tinyops.android.multiverse.core.database.entity.SeenVideoEntity
import ru.tinyops.android.multiverse.core.database.entity.StorySubscriptionEntity
import ru.tinyops.android.multiverse.core.database.entity.YoutubeSubscriptionEntity

@Database(
    entities = [
        YoutubeSubscriptionEntity::class,
        SeenVideoEntity::class,
        StorySubscriptionEntity::class,
        SeenStoryEntity::class,
        PostSubscriptionEntity::class,
        SeenPostEntity::class,
        CookieEntity::class,
        DownloadedMediaEntity::class,
        DownloadJobEntity::class,
        PlaybackPositionEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class MultiverseDatabase : RoomDatabase() {
    abstract fun youtubeSubscriptionDao(): YoutubeSubscriptionDao

    abstract fun storySubscriptionDao(): StorySubscriptionDao

    abstract fun postSubscriptionDao(): PostSubscriptionDao

    abstract fun cookieDao(): CookieDao

    abstract fun mediaLibraryDao(): MediaLibraryDao

    abstract fun downloadJobDao(): DownloadJobDao

    abstract fun playbackPositionDao(): PlaybackPositionDao

    companion object {
        const val NAME = "multiverse.db"
    }
}
