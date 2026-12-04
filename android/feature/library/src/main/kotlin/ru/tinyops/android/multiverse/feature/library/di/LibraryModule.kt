package ru.tinyops.android.multiverse.feature.library.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.DownloadStorage
import ru.tinyops.android.multiverse.core.usecase.retention.LibraryFileStore
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import ru.tinyops.android.multiverse.feature.library.storage.AndroidLibraryActions
import ru.tinyops.android.multiverse.feature.library.storage.AppMediaStorage
import ru.tinyops.android.multiverse.feature.library.storage.ExternalMediaViewer
import ru.tinyops.android.multiverse.feature.library.storage.FileProviderUriProvider
import ru.tinyops.android.multiverse.feature.library.storage.LibraryActions
import ru.tinyops.android.multiverse.feature.library.storage.MediaExporter
import ru.tinyops.android.multiverse.feature.library.storage.MediaFileUriProvider
import ru.tinyops.android.multiverse.feature.library.storage.MediaGalleryExporter
import ru.tinyops.android.multiverse.feature.library.storage.MediaShareIntentFactory
import ru.tinyops.android.multiverse.feature.library.storage.MediaSharer
import ru.tinyops.android.multiverse.feature.library.storage.MediaViewIntentFactory
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LibraryStorageModule {
    @Binds
    abstract fun bindLibraryFileStore(storage: AppMediaStorage): LibraryFileStore

    @Binds
    abstract fun bindDownloadStorage(storage: AppMediaStorage): DownloadStorage

    @Binds
    abstract fun bindGalleryExporter(exporter: MediaExporter): MediaGalleryExporter

    @Binds
    abstract fun bindMediaUriProvider(provider: FileProviderUriProvider): MediaFileUriProvider

    @Binds
    abstract fun bindShareIntentFactory(sharer: MediaSharer): MediaShareIntentFactory

    @Binds
    abstract fun bindViewIntentFactory(viewer: ExternalMediaViewer): MediaViewIntentFactory

    @Binds
    abstract fun bindLibraryActions(actions: AndroidLibraryActions): LibraryActions
}

@Module
@InstallIn(SingletonComponent::class)
object LibraryModule {
    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemUTC()

    @Provides
    @Singleton
    fun provideRetentionService(
        library: MediaLibraryStore,
        settings: SettingsRepository,
        files: LibraryFileStore,
        clock: Clock,
    ): RetentionService = RetentionService(library, settings, files, clock)
}
