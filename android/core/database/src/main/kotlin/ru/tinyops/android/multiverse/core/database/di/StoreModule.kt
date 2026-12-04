package ru.tinyops.android.multiverse.core.database.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ru.tinyops.android.multiverse.core.database.cookies.AndroidKeystoreCookieCipher
import ru.tinyops.android.multiverse.core.database.cookies.CookieCipher
import ru.tinyops.android.multiverse.core.database.cookies.CookieCrypto
import ru.tinyops.android.multiverse.core.database.cookies.CookieManager
import ru.tinyops.android.multiverse.core.database.store.RoomDownloadJobStore
import ru.tinyops.android.multiverse.core.database.store.RoomMediaLibraryStore
import ru.tinyops.android.multiverse.core.database.store.RoomPlaybackPositionStore
import ru.tinyops.android.multiverse.core.database.store.RoomPostSubscriptionStore
import ru.tinyops.android.multiverse.core.database.store.RoomStorySubscriptionStore
import ru.tinyops.android.multiverse.core.database.store.RoomSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.CookieStore
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.PlaybackPositionStore
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class StoreModule {
    @Binds
    abstract fun bindSubscriptionStore(store: RoomSubscriptionStore): SubscriptionStore

    @Binds
    abstract fun bindStorySubscriptionStore(store: RoomStorySubscriptionStore): StorySubscriptionStore

    @Binds
    abstract fun bindPostSubscriptionStore(store: RoomPostSubscriptionStore): PostSubscriptionStore

    @Binds
    abstract fun bindMediaLibraryStore(store: RoomMediaLibraryStore): MediaLibraryStore

    @Binds
    abstract fun bindDownloadJobStore(store: RoomDownloadJobStore): DownloadJobStore

    @Binds
    abstract fun bindPlaybackPositionStore(store: RoomPlaybackPositionStore): PlaybackPositionStore

    @Binds
    abstract fun bindCookieStore(manager: CookieManager): CookieStore

    @Binds
    abstract fun bindCookieMaterializer(manager: CookieManager): CookieMaterializer
}

@Module
@InstallIn(SingletonComponent::class)
object CookieCryptoModule {
    @Provides
    @Singleton
    fun provideCookieCipher(): CookieCipher = AndroidKeystoreCookieCipher()

    @Provides
    @Singleton
    fun provideCookieCrypto(cipher: CookieCipher): CookieCrypto = CookieCrypto(cipher)
}
