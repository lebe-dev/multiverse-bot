package ru.tinyops.android.multiverse.feature.settings

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.CookieStatus
import ru.tinyops.android.multiverse.core.domain.CookieStore
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import ru.tinyops.android.multiverse.core.domain.YtDlpChannel
import ru.tinyops.android.multiverse.core.usecase.retention.LibraryFileStore
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import ru.tinyops.android.multiverse.core.usecase.transfer.TransferService
import ru.tinyops.android.multiverse.feature.settings.backup.BackupDocumentManager
import ru.tinyops.android.multiverse.feature.settings.backup.BackupPostStore
import ru.tinyops.android.multiverse.feature.settings.backup.BackupSettingsRepository
import ru.tinyops.android.multiverse.feature.settings.backup.BackupStoryStore
import ru.tinyops.android.multiverse.feature.settings.backup.BackupSubscriptionStore
import ru.tinyops.android.multiverse.feature.updater.ytdlp.YtDlpRuntimeUpdater
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduleBackend
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduleSpec
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduler
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsViewModelTest {
    @get:Rule
    val mainRule = SettingsMainDispatcherRule()

    @Test
    fun `settings mutations update state and resync watchers when needed`() =
        runTest(mainRule.dispatcher) {
            val backend = RecordingScheduleBackend()
            val viewModel = createViewModel(scheduleBackend = backend)
            advanceUntilIdle()

            viewModel.setPlayerMode(PlayerMode.SYSTEM_CHOOSER)
            viewModel.setResumePlaybackMinDuration(180_000)
            viewModel.setInstagramWatchers(true)
            viewModel.setThemeMode(ThemeMode.DARK)
            advanceUntilIdle()

            assertEquals(PlayerMode.SYSTEM_CHOOSER, viewModel.uiState.value.settings.playerMode)
            assertEquals(180_000L, viewModel.uiState.value.settings.resumePlaybackMinDurationMs)
            assertTrue(viewModel.uiState.value.settings.instagramWatchersEnabled)
            assertEquals(ThemeMode.DARK, viewModel.uiState.value.settings.themeMode)
            assertTrue(backend.syncedCount >= 1)
        }

    @Test
    fun `saveCookies reports warning on invalid data and updates status on success`() =
        runTest(mainRule.dispatcher) {
            val cookieStore = FakeCookieStore()
            val reporter = RecordingSettingsErrorReporter()
            val viewModel = createViewModel(cookieStore = cookieStore, errorReporter = reporter)
            advanceUntilIdle()

            cookieStore.failNextSave = true
            viewModel.saveCookies(Platform.YOUTUBE, "bad".toByteArray())
            advanceUntilIdle()

            assertEquals(SettingsMessage.CookieInvalid, viewModel.uiState.value.message)
            assertEquals(1, reporter.warnings.size)

            cookieStore.failNextSave = false
            viewModel.saveCookies(Platform.YOUTUBE, "good".toByteArray())
            advanceUntilIdle()

            assertEquals(SettingsMessage.CookiesSaved, viewModel.uiState.value.message)
            val ytStatus = viewModel.uiState.value.cookies.first { it.platform == Platform.YOUTUBE }
            assertNotNull(ytStatus.updatedAt)
        }

    @Test
    fun `expired cookies are reported in the platform status`() =
        runTest(mainRule.dispatcher) {
            val cookieStore = FakeCookieStore()
            cookieStore.expired = true
            val viewModel = createViewModel(cookieStore = cookieStore)
            advanceUntilIdle()

            viewModel.saveCookies(Platform.REDDIT, "good".toByteArray())
            advanceUntilIdle()

            val status = viewModel.uiState.value.cookies.first { it.platform == Platform.REDDIT }
            assertNotNull(status.updatedAt)
            assertTrue(status.expired)
        }

    @Test
    fun `updateYtdlp updates version on success and reports error on failure`() =
        runTest(mainRule.dispatcher) {
            val ytdlp = FakeYtdlpUpdater(initialVersion = "2026.01.01", nextVersion = "2026.02.01")
            val reporter = RecordingSettingsErrorReporter()
            val viewModel = createViewModel(ytdlp = ytdlp, errorReporter = reporter)
            advanceUntilIdle()

            assertEquals("2026.01.01", viewModel.uiState.value.ytdlpVersion)

            viewModel.updateYtdlp()
            advanceUntilIdle()

            assertEquals("2026.02.01", viewModel.uiState.value.ytdlpVersion)
            assertEquals(SettingsMessage.YtdlpUpdated("2026.02.01"), viewModel.uiState.value.message)

            ytdlp.failUpdate = true
            viewModel.updateYtdlp()
            advanceUntilIdle()

            assertEquals(SettingsMessage.YtdlpFailed, viewModel.uiState.value.message)
            assertEquals(1, reporter.errors.size)
        }

    @Test
    fun `exportBackup reports error when document cannot be written`() =
        runTest(mainRule.dispatcher) {
            val reporter = RecordingSettingsErrorReporter()
            val viewModel = createViewModel(errorReporter = reporter)
            advanceUntilIdle()

            viewModel.exportBackup(Uri.parse("content://invalid/missing"))
            advanceUntilIdle()

            assertEquals(SettingsMessage.BackupExportFailed, viewModel.uiState.value.message)
            assertEquals(1, reporter.errors.size)
        }

    private fun createViewModel(
        cookieStore: CookieStore = FakeCookieStore(),
        scheduleBackend: WatcherScheduleBackend = RecordingScheduleBackend(),
        ytdlp: YtDlpRuntimeUpdater = FakeYtdlpUpdater(),
        errorReporter: ErrorReporter = RecordingSettingsErrorReporter(),
    ): SettingsViewModel {
        val settingsRepo = BackupSettingsRepository()
        val library = FakeLibraryStore()
        val retention = RetentionService(library, settingsRepo, FakeFileStore())
        val transfer =
            TransferService(
                subscriptions = BackupSubscriptionStore(),
                stories = BackupStoryStore(),
                posts = BackupPostStore(),
                settings = settingsRepo,
                youtubeFeed = { emptyList() },
                storyFetcher = FakeSettingsStoryFetcher(),
                postFetcher = FakeSettingsPostFetcher(),
            )
        val backup =
            BackupDocumentManager(
                contentResolver = RuntimeEnvironment.getApplication().contentResolver,
                transfer = transfer,
                ioDispatcher = mainRule.dispatcher,
            )
        val scheduler = WatcherScheduler(settingsRepo, scheduleBackend)
        return SettingsViewModel(
            settingsRepository = settingsRepo,
            cookieStore = cookieStore,
            library = library,
            retention = retention,
            backup = backup,
            watcherScheduler = scheduler,
            ytdlp = ytdlp,
            errorReporter = errorReporter,
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

private class FakeCookieStore : CookieStore {
    private val statuses = mutableMapOf<Platform, CookieStatus>()
    var failNextSave = false
    var expired = false

    override suspend fun save(
        platform: Platform,
        data: ByteArray,
    ) {
        require(!failNextSave) { "invalid netscape cookies" }
        statuses[platform] = CookieStatus(Instant.parse("2026-04-01T00:00:00Z"), expired = expired)
    }

    override suspend fun get(platform: Platform): ByteArray? = null

    override suspend fun delete(platform: Platform) {
        statuses.remove(platform)
    }

    override suspend fun storedPlatforms(): List<Platform> = statuses.keys.toList()

    override suspend fun status(platform: Platform): CookieStatus? = statuses[platform]
}

private class FakeLibraryStore : MediaLibraryStore {
    private val items = MutableStateFlow<List<DownloadedMedia>>(emptyList())

    override fun observeAll(): Flow<List<DownloadedMedia>> = items.asStateFlow()

    override suspend fun all(): List<DownloadedMedia> = items.value

    override suspend fun get(id: String): DownloadedMedia? = items.value.firstOrNull { it.id == id }

    override suspend fun save(media: DownloadedMedia) = Unit

    override suspend fun delete(id: String) = Unit

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ) = Unit

    override suspend fun markExportedToGallery(id: String) = Unit

    override suspend fun markSeen(id: String) = Unit

    override suspend fun deleteExpired(now: Instant): Int = 0

    override suspend fun usedBytes(): Long = 0L

    override suspend fun deleteAll(includePinned: Boolean): Int = 0
}

private class FakeFileStore : LibraryFileStore {
    override fun exists(path: String): Boolean = false

    override fun deleteFiles(paths: Collection<String>): Int = 0

    override fun deleteItemDirectory(itemId: String): Boolean = true

    override fun sweepScratch(olderThan: Instant): Int = 0
}

private class RecordingScheduleBackend : WatcherScheduleBackend {
    var syncedCount = 0

    override fun schedule(spec: WatcherScheduleSpec) {
        syncedCount++
    }

    override fun cancel(name: String) = Unit
}

private class FakeSettingsStoryFetcher : ru.tinyops.android.multiverse.core.domain.StoryFetcher {
    override suspend fun fetchStoryIds(username: String): List<ru.tinyops.android.multiverse.core.domain.StoryItem> =
        emptyList()

    override suspend fun downloadStory(
        username: String,
        storyId: String,
    ): ru.tinyops.android.multiverse.core.domain.StoryMedia = error("unused")
}

private class FakeSettingsPostFetcher : ru.tinyops.android.multiverse.core.domain.PostFetcher {
    override suspend fun fetchPosts(username: String): List<ru.tinyops.android.multiverse.core.domain.PostItem> =
        emptyList()
}

private class FakeYtdlpUpdater(
    private val initialVersion: String? = null,
    private val nextVersion: String? = null,
) : YtDlpRuntimeUpdater {
    var failUpdate = false

    override suspend fun installedVersion(): String? = initialVersion

    override suspend fun update(channel: YtDlpChannel): String? {
        if (failUpdate) error("update failed")
        return nextVersion
    }
}

private class RecordingSettingsErrorReporter : ErrorReporter {
    val errors = mutableListOf<String>()
    val warnings = mutableListOf<String>()

    override fun reportError(
        tag: String,
        message: String,
        error: Throwable?,
    ) {
        errors += "$tag: $message"
    }

    override fun reportWarning(
        tag: String,
        message: String,
        error: Throwable?,
    ) {
        warnings += "$tag: $message"
    }
}
