package ru.tinyops.android.multiverse.feature.updater.di

import android.content.Context
import android.os.Build
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import ru.tinyops.android.multiverse.feature.updater.UpdateDeviceInfo
import ru.tinyops.android.multiverse.feature.updater.cache.InstalledVersionMarker
import ru.tinyops.android.multiverse.feature.updater.cache.PreferencesVersionMarker
import ru.tinyops.android.multiverse.feature.updater.cache.UpdateCacheCleaner
import ru.tinyops.android.multiverse.feature.updater.check.UpdateCheck
import ru.tinyops.android.multiverse.feature.updater.check.UpdateChecker
import ru.tinyops.android.multiverse.feature.updater.download.HttpUpdateDownloader
import ru.tinyops.android.multiverse.feature.updater.download.UpdateArtifactDownloader
import ru.tinyops.android.multiverse.feature.updater.install.AndroidUpdateInstaller
import ru.tinyops.android.multiverse.feature.updater.install.UpdateInstaller
import ru.tinyops.android.multiverse.feature.updater.notify.AndroidUpdateNotifier
import ru.tinyops.android.multiverse.feature.updater.notify.UpdateNotifier
import ru.tinyops.android.multiverse.feature.updater.work.UpdateScheduler
import ru.tinyops.android.multiverse.feature.updater.work.WorkManagerUpdateEnqueuer
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** OkHttp client used by the release feed and APK downloads. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdaterHttpClient

/** Directory that holds downloaded APK files, `cacheDir/updates`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdaterCacheDir

@Module
@InstallIn(SingletonComponent::class)
object UpdaterModule {
    @Provides
    @Singleton
    @UpdaterHttpClient
    fun provideHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .build()

    @Provides
    @Singleton
    @UpdaterCacheDir
    fun provideUpdatesDir(
        @ApplicationContext context: Context,
    ): File = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }

    @Provides
    @Singleton
    fun provideDeviceInfo(
        @ApplicationContext context: Context,
    ): UpdateDeviceInfo =
        UpdateDeviceInfo(
            installedVersion =
                context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
        )

    @Provides
    @Singleton
    fun provideVersionMarker(
        @ApplicationContext context: Context,
    ): InstalledVersionMarker =
        PreferencesVersionMarker(
            context.getSharedPreferences(UPDATE_PREFERENCES, Context.MODE_PRIVATE),
        )

    @Provides
    @Singleton
    fun provideUpdateCacheCleaner(
        @UpdaterCacheDir updatesDir: File,
        device: UpdateDeviceInfo,
        marker: InstalledVersionMarker,
    ): UpdateCacheCleaner = UpdateCacheCleaner(updatesDir, device.installedVersion, marker)

    @Provides
    @Singleton
    fun provideUpdateScheduler(enqueuer: WorkManagerUpdateEnqueuer): UpdateScheduler = UpdateScheduler(enqueuer)

    private const val UPDATES_DIR_NAME = "updates"
    private const val UPDATE_PREFERENCES = "multiverse_updates"
}

@Module
@InstallIn(SingletonComponent::class)
abstract class UpdaterBindingsModule {
    @Binds
    abstract fun bindUpdateCheck(checker: UpdateChecker): UpdateCheck

    @Binds
    abstract fun bindUpdateDownloader(downloader: HttpUpdateDownloader): UpdateArtifactDownloader

    @Binds
    abstract fun bindUpdateInstaller(installer: AndroidUpdateInstaller): UpdateInstaller

    @Binds
    abstract fun bindUpdateNotifier(notifier: AndroidUpdateNotifier): UpdateNotifier
}
