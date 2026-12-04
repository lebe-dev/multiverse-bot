package ru.tinyops.android.multiverse.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import ru.tinyops.android.multiverse.core.domain.ThreadsEngine
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine
import ru.tinyops.android.multiverse.core.domain.YtDlpChannel
import java.io.File
import java.time.Instant

@RunWith(JUnit4::class)
class DataStoreSettingsRepositoryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: DataStoreSettingsRepository

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(temporaryFolder.root, "settings.preferences_pb") },
            )
        repository = DataStoreSettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `returns plan defaults on a clean install`() =
        runTest {
            val settings = repository.current()

            assertEquals(Quality.P720, settings.defaultQuality)
            assertEquals(PlayerMode.BUILT_IN, settings.playerMode)
            assertTrue(settings.includeCaptionOnShare)
            assertFalse(settings.wifiOnlyBackground)
            assertEquals(YouTubeEngine.DEFAULT, settings.youtubeEngine)
            assertEquals(ThreadsEngine.DEFAULT, settings.threadsEngine)
            assertEquals("https://api.cobalt.tools", settings.cobaltApiUrl)
            assertEquals(AppSettings.DEFAULT_BROWSER_USER_AGENT, settings.browserUserAgent)
            assertFalse(settings.instagramFeaturesEnabled)
            assertFalse(settings.watchAutoDownload)
            assertEquals(15, settings.watchYoutubeIntervalMinutes)
            assertEquals(24, settings.watchInstagramStoriesIntervalHours)
            assertEquals(24, settings.watchInstagramPostsIntervalHours)
            assertEquals(7, settings.retentionDays)
            assertEquals(2L * 1024 * 1024 * 1024, settings.maxCacheBytes)
            assertFalse(settings.autoUpdateEnabled)
            assertFalse(settings.betaChannelEnabled)
            assertEquals(YtDlpChannel.STABLE, settings.ytdlpUpdateChannel)
            assertTrue(settings.sentryEnabled)
            assertEquals(ThemeMode.SYSTEM, settings.themeMode)
            assertTrue(settings.dynamicColor)
        }

    @Test
    fun `persists an updated settings object`() =
        runTest {
            val updated =
                AppSettings(
                    defaultQuality = Quality.P1080,
                    playerMode = PlayerMode.SYSTEM_CHOOSER,
                    includeCaptionOnShare = false,
                    wifiOnlyBackground = true,
                    youtubeEngine = YouTubeEngine.SAVEVIDS,
                    threadsEngine = ThreadsEngine.ANDROID,
                    cobaltApiUrl = "https://cobalt.example",
                    browserUserAgent = "test-agent",
                    instagramFeaturesEnabled = true,
                    watchAutoDownload = true,
                    watchYoutubeIntervalMinutes = 30,
                    watchInstagramStoriesIntervalHours = 6,
                    watchInstagramPostsIntervalHours = 12,
                    retentionDays = 14,
                    maxCacheBytes = 1024,
                    autoUpdateEnabled = true,
                    betaChannelEnabled = true,
                    ytdlpUpdateChannel = YtDlpChannel.NIGHTLY,
                    sentryEnabled = false,
                    themeMode = ThemeMode.DARK,
                    dynamicColor = false,
                )

            repository.update(updated)

            assertEquals(updated, repository.current())
            assertEquals(updated, repository.settings.first())
        }

    @Test
    fun `supports partial updates through a transform`() =
        runTest {
            repository.update { it.copy(defaultQuality = Quality.BEST, retentionDays = 30) }

            val settings = repository.current()
            assertEquals(Quality.BEST, settings.defaultQuality)
            assertEquals(30, settings.retentionDays)
            assertEquals(AppSettings.DEFAULT_BROWSER_USER_AGENT, settings.browserUserAgent)
        }

    @Test
    fun `falls back to defaults for unknown enum values`() =
        runTest {
            dataStore.edit { preferences ->
                preferences[SettingsKeys.themeMode] = "neon"
                preferences[SettingsKeys.youtubeEngine] = "unknown"
                preferences[SettingsKeys.defaultQuality] = "4320p"
                preferences[SettingsKeys.playerMode] = "streaming-service"
            }

            val settings = repository.current()
            assertEquals(ThemeMode.SYSTEM, settings.themeMode)
            assertEquals(YouTubeEngine.DEFAULT, settings.youtubeEngine)
            assertEquals(Quality.P720, settings.defaultQuality)
            assertEquals(PlayerMode.BUILT_IN, settings.playerMode)
        }

    @Test
    fun `updater metadata is empty by default and round-trips`() =
        runTest {
            val metadataRepository = DataStoreUpdaterMetadataRepository(dataStore)

            assertEquals(UpdaterMetadata(), metadataRepository.current())
            assertNull(metadataRepository.current().etag)

            val checkedAt = Instant.parse("2026-12-03T10:00:00Z")
            metadataRepository.update("etag-value", checkedAt)

            assertEquals(UpdaterMetadata("etag-value", checkedAt), metadataRepository.metadata.first())

            metadataRepository.update(null, null)

            assertEquals(UpdaterMetadata(), metadataRepository.current())
        }

    @Test
    fun `stores epoch milliseconds for the last update check`() =
        runTest {
            val metadataRepository = DataStoreUpdaterMetadataRepository(dataStore)
            metadataRepository.update(null, Instant.ofEpochMilli(1_700_000_000_000))

            val raw = dataStore.data.first()
            assertEquals(
                1_700_000_000_000,
                raw[longPreferencesKey("updater_last_checked_at")],
            )
        }
}
