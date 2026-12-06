package ru.tinyops.android.multiverse.feature.downloader.pipeline

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.MediaProber
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.DownloadEngineProvider
import ru.tinyops.android.multiverse.core.usecase.download.DownloadErrorReporter
import ru.tinyops.android.multiverse.core.usecase.download.DownloadService
import ru.tinyops.android.multiverse.core.usecase.download.DownloadStorage
import ru.tinyops.android.multiverse.core.usecase.download.MediaPreviewWriter
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import ru.tinyops.android.multiverse.feature.downloader.probe.AndroidMediaProber
import ru.tinyops.android.multiverse.feature.downloader.probe.FfmpegMediaProcessor
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YoutubeDlInitializer
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DownloadRuntimeModule {
    @Provides
    @Singleton
    fun provideYoutubeDlInitializer(
        @ApplicationContext context: Context,
    ): YoutubeDlInitializer = YoutubeDlInitializer(context)

    @Provides
    @Singleton
    fun provideAndroidMediaProber(): AndroidMediaProber = AndroidMediaProber()

    @Provides
    @Singleton
    fun provideMediaProcessor(initializer: YoutubeDlInitializer): MediaProcessor =
        FfmpegMediaProcessor(runtimeProvider = { initializer.ffmpegRuntime() })

    @Provides
    @Singleton
    fun provideMediaPreviewWriter(prober: AndroidMediaProber): MediaPreviewWriter = AndroidMediaPreviewWriter(prober)

    @Provides
    @Singleton
    fun provideDownloadService(
        settings: SettingsRepository,
        engines: DownloadEngineProvider,
        storage: DownloadStorage,
        library: MediaLibraryStore,
        jobs: DownloadJobStore,
        prober: MediaProber,
        processor: MediaProcessor,
        previews: MediaPreviewWriter,
        retention: RetentionService,
        reporter: DownloadErrorReporter,
        errorReporter: ErrorReporter,
    ): DownloadService =
        DownloadService(
            settings = settings,
            engines = engines,
            storage = storage,
            library = library,
            jobs = jobs,
            prober = prober,
            processor = processor,
            previews = previews,
            retention = retention,
            reporter = reporter,
            errorReporter = errorReporter,
            clock = Clock.systemUTC(),
        )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadBindingsModule {
    @Binds
    abstract fun bindMediaProber(prober: AndroidMediaProber): MediaProber

    @Binds
    abstract fun bindEngineProvider(provider: AndroidDownloadEngineProvider): DownloadEngineProvider

    @Binds
    abstract fun bindErrorReporter(reporter: SentryDownloadErrorReporter): DownloadErrorReporter
}
