package ru.tinyops.android.multiverse.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStoreSettingsRepository
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : SettingsRepository {
        override val settings: Flow<AppSettings> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }
                .map { it.toAppSettings() }

        override suspend fun current(): AppSettings = settings.first()

        override suspend fun update(settings: AppSettings) {
            dataStore.edit { it.writeAppSettings(settings) }
        }

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            dataStore.edit { preferences -> preferences.writeAppSettings(transform(preferences.toAppSettings())) }
        }
    }
