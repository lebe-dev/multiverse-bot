package ru.tinyops.android.multiverse.feature.downloader.ui

import android.content.ClipboardManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.CookieStatus
import ru.tinyops.android.multiverse.core.domain.CookieStore
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.FormatSummary
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.MediaMetadata
import ru.tinyops.android.multiverse.core.domain.MediaProber
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.CommittedItem
import ru.tinyops.android.multiverse.core.usecase.download.DownloadBackends
import ru.tinyops.android.multiverse.core.usecase.download.DownloadEngineProvider
import ru.tinyops.android.multiverse.core.usecase.download.DownloadErrorReporter
import ru.tinyops.android.multiverse.core.usecase.download.DownloadService
import ru.tinyops.android.multiverse.core.usecase.download.DownloadStorage
import ru.tinyops.android.multiverse.core.usecase.download.MediaPreviewWriter
import ru.tinyops.android.multiverse.core.usecase.download.QualityCapableDownloader
import ru.tinyops.android.multiverse.core.usecase.download.StagedItem
import ru.tinyops.android.multiverse.core.usecase.retention.LibraryFileStore
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import ru.tinyops.android.multiverse.feature.downloader.R
import ru.tinyops.android.multiverse.feature.downloader.detector.RegexPlatformDetector
import ru.tinyops.android.multiverse.feature.downloader.detector.SharedLinkDetector
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import java.io.File
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeViewModelTest {
    @get:Rule
    val mainRule = HomeMainDispatcherRule()

    @Test
    fun `setUrl detects platform after debounce`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            viewModel.setUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            advanceTimeBy(300)
            advanceUntilIdle()

            assertEquals(Platform.YOUTUBE, viewModel.uiState.value.platform)
            assertTrue(viewModel.uiState.value.canDownload)
        }

    @Test
    fun `setUrl accepts a link without a scheme`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            viewModel.setUrl("youtu.be/dQw4w9WgXcQ")
            advanceTimeBy(300)
            advanceUntilIdle()

            assertEquals("youtu.be/dQw4w9WgXcQ", viewModel.uiState.value.url)
            assertEquals(Platform.YOUTUBE, viewModel.uiState.value.platform)
            assertFalse(viewModel.uiState.value.unsupported)
        }

    @Test
    fun `setUrl drops text that is not part of a link`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            viewModel.setUrl("Смотрите https://youtu.be/abc сейчас")
            advanceUntilIdle()

            assertEquals("https://youtu.be/abc", viewModel.uiState.value.url)
        }

    @Test
    fun `unsupported link is reported after detection`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            viewModel.setUrl("https://vimeo.com/123")
            advanceTimeBy(300)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(Platform.UNKNOWN, state.platform)
            assertTrue(state.unsupported)
            assertFalse(state.canDownload)
        }

    @Test
    fun `inspectFormats shows error and reports warning on failure`() =
        runTest(mainRule.dispatcher) {
            val reporter = RecordingHomeErrorReporter()
            val viewModel =
                createViewModel(
                    analyzeError = DownloadError.DownloadFailed("network error"),
                    errorReporter = reporter,
                )

            viewModel.setUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            advanceTimeBy(300)
            advanceUntilIdle()

            viewModel.inspectFormats()
            advanceUntilIdle()

            val sheet = viewModel.uiState.value.sheet
            assertNotNull(sheet)
            assertNotNull(sheet!!.error)
            assertEquals(1, reporter.warnings.size)
        }

    @Test
    fun `dismiss reports error when job store delete fails`() =
        runTest(mainRule.dispatcher) {
            val reporter = RecordingHomeErrorReporter()
            val jobs = FakeHomeJobStore(failDelete = true)
            val viewModel = createViewModel(jobs = jobs, errorReporter = reporter)
            val job =
                DownloadJob(
                    id = "job-1",
                    sourceUrl = "https://youtu.be/abc",
                    platform = Platform.YOUTUBE,
                    mode = DownloadMode.VIDEO,
                    quality = Quality.BEST,
                    status = DownloadStatus.FAILED,
                    createdAt = Instant.EPOCH,
                    updatedAt = Instant.EPOCH,
                )

            viewModel.dismiss(job)
            advanceUntilIdle()

            assertEquals(1, reporter.errors.size)
            assertNull(viewModel.uiState.value.message)
        }

    @Test
    fun `pasted reddit link without cookies offers the cookie settings`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            viewModel.setUrl("https://www.reddit.com/r/golang/comments/1abc2de/my_post/")
            advanceTimeBy(300)
            advanceUntilIdle()

            assertEquals(
                HomeMessageAction.OpenCookieSettings(Platform.REDDIT),
                viewModel.uiState.value.messageAction,
            )
        }

    @Test
    fun `reddit link with expired cookies asks to update them`() =
        runTest(mainRule.dispatcher) {
            val viewModel =
                createViewModel(cookies = FakeHomeCookieStore(mutableSetOf(Platform.REDDIT), expired = true))
            viewModel.setUrl("https://www.reddit.com/r/golang/comments/1abc2de/my_post/")
            advanceTimeBy(300)
            advanceUntilIdle()

            assertEquals(
                HomeMessageAction.OpenCookieSettings(Platform.REDDIT),
                viewModel.uiState.value.messageAction,
            )
            assertEquals(
                RuntimeEnvironment.getApplication().getString(R.string.home_reddit_cookies_expired),
                viewModel.uiState.value.message,
            )
        }

    @Test
    fun `reddit download without cookies offers the cookie settings`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            viewModel.setUrl("https://www.reddit.com/r/golang/comments/1abc2de/my_post/")
            advanceTimeBy(300)
            advanceUntilIdle()

            viewModel.downloadDefault()
            advanceUntilIdle()

            assertEquals(
                HomeMessageAction.OpenCookieSettings(Platform.REDDIT),
                viewModel.uiState.value.messageAction,
            )
            assertNotNull(viewModel.uiState.value.message)
        }

    @Test
    fun `direct reddit media needs no cookie hint`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            viewModel.setUrl("https://i.redd.it/abcdef123456.gif")
            advanceTimeBy(300)
            advanceUntilIdle()

            viewModel.downloadDefault()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.messageAction)
        }

    @Test
    fun `reddit download with cookies has no cookie hint`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel(cookies = FakeHomeCookieStore(mutableSetOf(Platform.REDDIT)))
            viewModel.setUrl("https://www.reddit.com/r/golang/comments/1abc2de/my_post/")
            advanceTimeBy(300)
            advanceUntilIdle()

            viewModel.downloadDefault()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.messageAction)
        }

    @Test
    fun `clearHistory removes completed jobs and keeps failures`() =
        runTest(mainRule.dispatcher) {
            val jobs = FakeHomeJobStore()
            jobs.save(historyJob("completed", DownloadStatus.COMPLETED))
            jobs.save(historyJob("failed", DownloadStatus.FAILED))
            val viewModel = createViewModel(jobs = jobs)
            advanceUntilIdle()

            viewModel.clearHistory()
            advanceUntilIdle()

            assertEquals(listOf("failed"), viewModel.uiState.value.failedJobs.map { it.id })
            assertTrue(viewModel.uiState.value.recentJobs.isEmpty())
            assertEquals("Downloaded list cleared", viewModel.uiState.value.message)
        }

    @Test
    fun `copyLink puts the source url on the clipboard`() =
        runTest(mainRule.dispatcher) {
            val viewModel = createViewModel()
            val job =
                DownloadJob(
                    id = "job-1",
                    sourceUrl = "https://youtu.be/abc",
                    platform = Platform.YOUTUBE,
                    mode = DownloadMode.VIDEO,
                    quality = Quality.BEST,
                    status = DownloadStatus.COMPLETED,
                    createdAt = Instant.EPOCH,
                    updatedAt = Instant.EPOCH,
                )

            viewModel.copyLink(job)
            advanceUntilIdle()

            val clipboard =
                RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
            assertEquals("https://youtu.be/abc", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            assertEquals("Link copied", viewModel.uiState.value.message)
        }

    @Test
    fun `failed job keeps its place while its link exists in the library`() =
        runTest(mainRule.dispatcher) {
            val jobs = FakeHomeJobStore()
            jobs.save(historyJob("downloaded", DownloadStatus.FAILED))
            jobs.save(historyJob("missing", DownloadStatus.FAILED))
            val library =
                FakeHomeLibraryStore(
                    listOf(
                        DownloadedMedia(
                            id = "media-1",
                            sourceUrl = "https://youtu.be/downloaded",
                            platform = Platform.YOUTUBE,
                            title = "Downloaded",
                            mediaType = MediaType.VIDEO,
                            filePath = "/tmp/video.mp4",
                            createdAt = Instant.EPOCH,
                        ),
                    ),
                )
            val viewModel = createViewModel(jobs = jobs, library = library)
            advanceUntilIdle()

            assertEquals(listOf("downloaded", "missing"), viewModel.uiState.value.failedJobs.map { it.id })
            assertEquals(setOf("https://youtu.be/downloaded"), viewModel.uiState.value.libraryUrls)
        }

    private fun historyJob(
        id: String,
        status: DownloadStatus,
    ): DownloadJob =
        DownloadJob(
            id = id,
            sourceUrl = "https://youtu.be/$id",
            platform = Platform.YOUTUBE,
            mode = DownloadMode.VIDEO,
            quality = Quality.BEST,
            status = status,
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        )

    private fun createViewModel(
        jobs: DownloadJobStore = FakeHomeJobStore(),
        library: FakeHomeLibraryStore = FakeHomeLibraryStore(),
        analyzeError: Throwable? = null,
        errorReporter: ErrorReporter = RecordingHomeErrorReporter(),
        cookies: CookieStore = FakeHomeCookieStore(),
    ): HomeViewModel {
        val context = RuntimeEnvironment.getApplication()
        val settings = FakeHomeSettingsRepository()
        val retention = RetentionService(library, settings, FakeHomeFileStore())
        val detector = RegexPlatformDetector()
        val provider =
            object : DownloadEngineProvider {
                override fun detector(settings: AppSettings): PlatformDetector = detector

                override fun backends(
                    settings: AppSettings,
                    scratchDirectory: File,
                    processId: String,
                    onProgress: (Int) -> Unit,
                ): DownloadBackends {
                    val qualityDownloader =
                        object : QualityCapableDownloader {
                            override fun supports(platform: Platform): Boolean = platform == Platform.YOUTUBE

                            override suspend fun download(url: String): MediaResult = error("unused")

                            override suspend fun analyzeFormats(url: String): FormatSummary {
                                analyzeError?.let { throw it }
                                return FormatSummary(title = "Video", durationSeconds = 10.0, entries = emptyList())
                            }

                            override suspend fun downloadQuality(
                                url: String,
                                quality: Quality,
                            ): MediaResult = error("unused")

                            override suspend fun downloadBest(url: String): MediaResult = error("unused")

                            override suspend fun downloadAudio(url: String): MediaResult = error("unused")
                        }
                    return DownloadBackends(
                        downloader =
                            object : Downloader {
                                override fun supports(platform: Platform): Boolean = true

                                override suspend fun download(url: String): MediaResult = error("unused")
                            },
                        qualityDownloader = qualityDownloader,
                    )
                }
            }
        val service =
            DownloadService(
                settings = settings,
                engines = provider,
                storage = FakeHomeStorage(context.cacheDir),
                library = library,
                jobs = jobs,
                prober =
                    object : MediaProber {
                        override suspend fun probe(filePath: String): MediaMetadata = MediaMetadata()
                    },
                processor = NoopHomeMediaProcessor(),
                previews = MediaPreviewWriter { _, _ -> null },
                retention = retention,
                reporter = DownloadErrorReporter {},
            )
        val linkDetector = SharedLinkDetector(settings)
        val enqueuer = DownloadEnqueuer(context, jobs, settings, linkDetector)
        return HomeViewModel(
            context = context,
            service = service,
            enqueuer = enqueuer,
            jobs = jobs,
            library = library,
            settings = settings,
            detector = linkDetector,
            cookies = cookies,
            errorReporter = errorReporter,
        )
    }
}

private class FakeHomeCookieStore(
    private val stored: MutableSet<Platform> = mutableSetOf(),
    private val expired: Boolean = false,
) : CookieStore {
    override suspend fun save(
        platform: Platform,
        data: ByteArray,
    ) {
        stored += platform
    }

    override suspend fun get(platform: Platform): ByteArray? = if (platform in stored) ByteArray(0) else null

    override suspend fun delete(platform: Platform) {
        stored -= platform
    }

    override suspend fun storedPlatforms(): List<Platform> = stored.toList()

    override suspend fun status(platform: Platform): CookieStatus? =
        if (platform in stored) CookieStatus(updatedAt = Instant.EPOCH, expired = expired) else null
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

private class FakeHomeSettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(AppSettings())

    override val settings: Flow<AppSettings> = state.asStateFlow()

    override suspend fun current(): AppSettings = state.value

    override suspend fun update(settings: AppSettings) {
        state.value = settings
    }
}

private class FakeHomeJobStore(
    private val failDelete: Boolean = false,
) : DownloadJobStore {
    private val jobs = MutableStateFlow<List<DownloadJob>>(emptyList())

    override fun observeActive(): Flow<List<DownloadJob>> = MutableStateFlow(emptyList())

    override fun observeAll(): Flow<List<DownloadJob>> = jobs.asStateFlow()

    override suspend fun active(): List<DownloadJob> = emptyList()

    override suspend fun save(job: DownloadJob) {
        jobs.value = jobs.value.filterNot { it.id == job.id } + job
    }

    override suspend fun updateProgress(
        id: String,
        progress: Int,
        status: DownloadStatus,
    ) = Unit

    override suspend fun delete(id: String) {
        if (failDelete) error("db error")
        jobs.value = jobs.value.filterNot { it.id == id }
    }

    override suspend fun deleteCompleted(): Int {
        val completed = jobs.value.filter { it.status == DownloadStatus.COMPLETED }
        jobs.value = jobs.value - completed.toSet()
        return completed.size
    }
}

private class NoopHomeMediaProcessor : MediaProcessor {
    override suspend fun mux(
        videoPath: String,
        audioPath: String,
        outputPath: String,
    ): String = error("unused")

    override suspend fun extractAudio(
        inputPath: String,
        outputPath: String,
    ): String = error("unused")

    override suspend fun removeAudio(
        inputPath: String,
        outputPath: String,
    ): String = error("unused")

    override suspend fun downloadHls(
        url: String,
        outputPath: String,
        headers: Map<String, String>,
    ): String = error("unused")
}

private class FakeHomeLibraryStore(
    private val items: MutableStateFlow<List<DownloadedMedia>> = MutableStateFlow(emptyList()),
) : MediaLibraryStore {
    constructor(items: List<DownloadedMedia>) : this(MutableStateFlow(items))

    override fun observeAll(): Flow<List<DownloadedMedia>> = items.asStateFlow()

    override suspend fun all(): List<DownloadedMedia> = items.value

    override suspend fun get(id: String): DownloadedMedia? = null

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

private class FakeHomeFileStore : LibraryFileStore {
    override fun exists(path: String): Boolean = false

    override fun deleteFiles(paths: Collection<String>): Int = 0

    override fun deleteItemDirectory(itemId: String): Boolean = true

    override fun sweepScratch(olderThan: Instant): Int = 0
}

private class FakeHomeStorage(
    private val root: File,
) : DownloadStorage {
    override fun scratchDirectory(jobId: String): File = File(root, jobId).apply { mkdirs() }

    override fun clearScratch(jobId: String) = Unit

    override fun commitItems(
        jobId: String,
        items: List<StagedItem>,
    ): List<CommittedItem> = emptyList()
}

private class RecordingHomeErrorReporter : ErrorReporter {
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
