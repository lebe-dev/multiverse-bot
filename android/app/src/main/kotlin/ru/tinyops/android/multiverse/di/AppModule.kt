package ru.tinyops.android.multiverse.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ru.tinyops.android.multiverse.feature.updater.ytdlp.YtDlpRuntimeUpdater
import ru.tinyops.android.multiverse.updates.YoutubeDlRuntimeUpdater

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds
    abstract fun bindYtDlpRuntimeUpdater(updater: YoutubeDlRuntimeUpdater): YtDlpRuntimeUpdater
}
