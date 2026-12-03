package ru.tinyops.android.multiverse.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStoreUpdaterMetadataRepository
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : UpdaterMetadataRepository {
        override val metadata: Flow<UpdaterMetadata> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }
                .map { it.toUpdaterMetadata() }

        override suspend fun current(): UpdaterMetadata = metadata.first()

        override suspend fun update(
            etag: String?,
            lastCheckedAt: Instant?,
        ) {
            dataStore.edit { preferences ->
                if (etag == null) {
                    preferences.remove(UpdaterKeys.etag)
                } else {
                    preferences[UpdaterKeys.etag] = etag
                }
                if (lastCheckedAt == null) {
                    preferences.remove(UpdaterKeys.lastCheckedAt)
                } else {
                    preferences[UpdaterKeys.lastCheckedAt] = lastCheckedAt.toEpochMilli()
                }
            }
        }

        private fun Preferences.toUpdaterMetadata(): UpdaterMetadata =
            UpdaterMetadata(
                etag = this[UpdaterKeys.etag],
                lastCheckedAt = this[UpdaterKeys.lastCheckedAt]?.let(Instant::ofEpochMilli),
            )

        private object UpdaterKeys {
            val etag = stringPreferencesKey("updater_etag")
            val lastCheckedAt = longPreferencesKey("updater_last_checked_at")
        }
    }
