package ru.tinyops.android.multiverse.core.datastore.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import ru.tinyops.android.multiverse.core.datastore.DataStoreSettingsRepository
import ru.tinyops.android.multiverse.core.datastore.DataStoreUpdaterMetadataRepository
import ru.tinyops.android.multiverse.core.datastore.UpdaterMetadataRepository
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    private const val SETTINGS_FILE = "multiverse_settings.preferences_pb"

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = scope,
            produceFile = {
                val file = File(context.filesDir, "datastore/$SETTINGS_FILE")
                file.parentFile?.mkdirs()
                file
            },
        )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataStoreBindingsModule {
    @Binds
    abstract fun bindSettingsRepository(repository: DataStoreSettingsRepository): SettingsRepository

    @Binds
    abstract fun bindUpdaterMetadataRepository(
        repository: DataStoreUpdaterMetadataRepository,
    ): UpdaterMetadataRepository
}
