package ru.tinyops.android.multiverse.core.usecase.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.FormatEntry
import ru.tinyops.android.multiverse.core.domain.FormatSummary
import ru.tinyops.android.multiverse.core.domain.MediaItem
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
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine
import ru.tinyops.android.multiverse.core.usecase.retention.LibraryFileStore
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import java.io.File
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

class DownloadServiceTest {
    @TempDir
    lateinit var temp: Path

    private val startedAt = Instant.parse("2026-01-10T09:00:00Z")
    private val clock = Clock.fixed(startedAt, ZoneOffset.UTC)

    @Test
    fun `completed download stores library rows with retention expiry`() =
        runTest {
            val fixture = fixture()

            val outcome =
                fixture.service.download(
                    DownloadRequest(url = YOUTUBE_URL, jobId = "job-1"),
                )

            assertEquals(1, outcome.items.size)
            val media = fixture.library.saved.single()
            assertEquals("job-1", media.groupId)
            assertEquals(YOUTUBE_URL, media.sourceUrl)
            assertEquals(Platform.YOUTUBE, media.platform)
            assertEquals(startedAt.plus(30, ChronoUnit.DAYS), media.expiresAt)
            assertEquals(MediaType.VIDEO, media.mediaType)
            assertEquals("Clip", media.title)
            assertEquals("Post text", media.description)
            assertEquals(1280, media.width)
            assertTrue(media.filePath.startsWith(fixture.storage.libraryRoot.absolutePath))

            val job = fixture.jobs.all().single()
            assertEquals(DownloadStatus.COMPLETED, job.status)
            assertEquals(100, job.progress)
            assertEquals("Clip", job.title)
            assertEquals(emptyList<Throwable>(), fixture.reporter.errors)
        }

    @Test
    fun `blank backend title stays empty instead of falling back to filename`() =
        runTest {
            val fixture = fixture(withQuality = false, compositeTitle = "")

            val outcome = fixture.service.download(DownloadRequest(url = "https://www.threads.com/share/BAeGmFHI3t"))

            assertEquals("", outcome.items.single().title)
            assertEquals("", fixture.library.saved.single().title)
        }

    @Test
    fun `default quality from settings is requested`() =
        runTest {
            val fixture = fixture(settings = AppSettings(defaultQuality = Quality.P480))

            fixture.service.download(DownloadRequest(url = YOUTUBE_URL))

            assertEquals(Quality.P480, fixture.quality.requestedQuality)
            assertEquals(0, fixture.composite.calls)
        }

    @Test
    fun `savevids youtube engine uses the fan-out instead of the quality path`() =
        runTest {
            val fixture = fixture(settings = AppSettings(youtubeEngine = YouTubeEngine.SAVEVIDS))

            fixture.service.download(DownloadRequest(url = YOUTUBE_URL))

            assertEquals(null, fixture.quality.requestedQuality)
            assertEquals(1, fixture.composite.calls)
        }

    @Test
    fun `instagram uses the fan-out instead of the quality path`() =
        runTest {
            val fixture = fixture(platform = Platform.INSTAGRAM)

            fixture.service.download(DownloadRequest(url = "https://www.instagram.com/p/ABC/"))

            assertEquals(null, fixture.quality.requestedQuality)
            assertEquals(1, fixture.composite.calls)
        }

    @Test
    fun `mute removes the audio track before storing`() =
        runTest {
            val fixture = fixture()

            val outcome = fixture.service.download(DownloadRequest(url = YOUTUBE_URL, mute = true))

            assertEquals(1, fixture.processor.removed.size)
            assertEquals("silent", File(outcome.items.single().filePath).readText())
        }

    @Test
    fun `audio mode uses audio extraction`() =
        runTest {
            val fixture = fixture()

            val outcome = fixture.service.download(DownloadRequest(url = YOUTUBE_URL, mode = DownloadMode.AUDIO))

            assertEquals(1, fixture.quality.audioCalls)
            assertEquals(MediaType.AUDIO, outcome.items.single().mediaType)
        }

    @Test
    fun `content unavailable is never reported`() =
        runTest {
            val fixture = fixture(compositeError = DownloadError.ContentUnavailable(), withQuality = false)

            val error = expectError(fixture, DownloadRequest(url = YOUTUBE_URL))

            assertTrue(error is DownloadError.ContentUnavailable)
            assertTrue(fixture.reporter.errors.isEmpty())
            assertEquals("ContentUnavailable", fixture.jobs.all().single().errorKind)
        }

    @Test
    fun `no media is never reported`() =
        runTest {
            val fixture = fixture(compositeError = DownloadError.NoMedia(), withQuality = false)

            val error = expectError(fixture, DownloadRequest(url = YOUTUBE_URL))

            assertTrue(error is DownloadError.NoMedia)
            assertTrue(fixture.reporter.errors.isEmpty())
            assertEquals("NoMedia", fixture.jobs.all().single().errorKind)
        }

    @Test
    fun `unsupported platform is never reported`() =
        runTest {
            val fixture = fixture(platform = Platform.UNKNOWN)

            val error = expectError(fixture, DownloadRequest(url = "https://example.com/x"))

            assertTrue(error is DownloadError.UnsupportedPlatform)
            assertTrue(fixture.reporter.errors.isEmpty())
            assertEquals("UnsupportedPlatform", fixture.jobs.all().single().errorKind)
        }

    @Test
    fun `download failure is reported`() =
        runTest {
            val fixture = fixture(compositeError = DownloadError.DownloadFailed("boom"), withQuality = false)

            val error = expectError(fixture, DownloadRequest(url = YOUTUBE_URL))

            assertTrue(error is DownloadError.DownloadFailed)
            assertEquals(1, fixture.reporter.errors.size)
            assertEquals("DownloadFailed", fixture.jobs.all().single().errorKind)
        }

    @Test
    fun `rate limiting stays local`() =
        runTest {
            val fixture = fixture(compositeError = DownloadError.RateLimited("too many requests"), withQuality = false)

            val error = expectError(fixture, DownloadRequest(url = YOUTUBE_URL))

            assertTrue(error is DownloadError.RateLimited)
            assertTrue(fixture.reporter.errors.isEmpty())
            assertEquals("RateLimited", fixture.jobs.all().single().errorKind)
        }

    @Test
    fun `unexpected exception is reported as download failure`() =
        runTest {
            val fixture = fixture(compositeError = IllegalStateException("boom"), withQuality = false)

            val error = expectError(fixture, DownloadRequest(url = YOUTUBE_URL))

            assertTrue(error is IllegalStateException)
            assertEquals(1, fixture.reporter.errors.size)
            assertEquals("DownloadFailed", fixture.jobs.all().single().errorKind)
        }

    @Test
    fun `format analysis uses the quality backend`() =
        runTest {
            val fixture = fixture()

            val summary = fixture.service.analyzeFormats(YOUTUBE_URL)

            assertEquals("Clip", summary.title)
            assertEquals(1, fixture.quality.formatCalls)
        }

    @Test
    fun `expected error on quality path does not fall through to composite`() =
        runTest {
            val fixture = fixture(qualityError = DownloadError.ContentUnavailable("private"))

            val error = expectError(fixture, DownloadRequest(url = YOUTUBE_URL))

            assertTrue(error is DownloadError.ContentUnavailable)
            assertEquals(0, fixture.composite.calls)
            assertTrue(fixture.reporter.errors.isEmpty())
        }

    @Test
    fun `coroutine cancellation invokes backend cancel and marks job cancelled`() =
        runTest {
            val fixture = fixture(qualityError = CancellationException("cancelled"))

            val error = expectError(fixture, DownloadRequest(url = YOUTUBE_URL, jobId = "job-cancel"))

            assertTrue(error is CancellationException)
            assertEquals(1, fixture.cancelCalls.size)
            assertEquals(DownloadStatus.CANCELLED, fixture.jobs.all().single().status)
            assertTrue(fixture.reporter.errors.isEmpty())
            assertFalse(fixture.service.cancel("job-cancel"))
        }

    @Test
    fun `best quality uses downloadBest`() =
        runTest {
            val fixture = fixture(settings = AppSettings(defaultQuality = Quality.BEST))

            fixture.service.download(DownloadRequest(url = YOUTUBE_URL))

            assertEquals(1, fixture.quality.bestCalls)
            assertEquals(0, fixture.composite.calls)
        }

    private suspend fun expectError(
        fixture: Fixture,
        request: DownloadRequest,
    ): Throwable = requireNotNull(runCatching { fixture.service.download(request) }.exceptionOrNull())

    private fun fixture(
        settings: AppSettings = AppSettings(),
        platform: Platform = Platform.YOUTUBE,
        compositeError: Throwable? = null,
        qualityError: Throwable? = null,
        withQuality: Boolean = true,
        compositeTitle: String = "Clip",
    ): Fixture {
        val storage = FakeStorage(File(temp.toFile(), "work"))
        val library = FakeLibrary()
        val jobs = FakeJobs()
        val reporter = FakeReporter()
        val processor = FakeMediaProcessor()
        val cancelCalls = mutableListOf<String>()
        val settingsRepository = FakeSettings(settings)
        val fileStore =
            object : LibraryFileStore {
                override fun exists(path: String): Boolean = File(path).exists()

                override fun deleteFiles(paths: Collection<String>): Int = 0

                override fun deleteItemDirectory(itemId: String): Boolean = true

                override fun sweepScratch(olderThan: Instant): Int = 0
            }
        val retention = RetentionService(library, settingsRepository, fileStore, clock)
        val composite = FakeDownloader(mediaFile("clip.mp4"), platform, compositeError, compositeTitle)
        val quality = FakeQualityDownloader(mediaFile("audio.m4a"), platform, qualityError)
        val engines =
            object : DownloadEngineProvider {
                override fun detector(settings: AppSettings): PlatformDetector =
                    object : PlatformDetector {
                        override fun detect(url: String): Platform = platform
                    }

                override fun backends(
                    settings: AppSettings,
                    scratchDirectory: File,
                    processId: String,
                    onProgress: (Int) -> Unit,
                ): DownloadBackends =
                    DownloadBackends(
                        downloader = composite,
                        qualityDownloader = quality.takeIf { withQuality },
                        cancel = {
                            cancelCalls += processId
                            true
                        },
                    )
            }
        val service =
            DownloadService(
                settings = settingsRepository,
                engines = engines,
                storage = storage,
                library = library,
                jobs = jobs,
                prober = FakeProber(),
                processor = processor,
                previews = { _, _ -> null },
                retention = retention,
                reporter = reporter,
                clock = clock,
            )
        return Fixture(service, storage, library, jobs, reporter, composite, quality, processor, cancelCalls)
    }

    private fun mediaFile(name: String): File = File(temp.toFile(), name).apply { writeBytes(ByteArray(32)) }

    private data class Fixture(
        val service: DownloadService,
        val storage: FakeStorage,
        val library: FakeLibrary,
        val jobs: FakeJobs,
        val reporter: FakeReporter,
        val composite: FakeDownloader,
        val quality: FakeQualityDownloader,
        val processor: FakeMediaProcessor,
        val cancelCalls: MutableList<String>,
    )
}

private const val YOUTUBE_URL = "https://www.youtube.com/watch?v=abc"

private class FakeSettings(
    initial: AppSettings,
) : SettingsRepository {
    private var value = initial

    override val settings: Flow<AppSettings> = flowOf(initial)

    override suspend fun current(): AppSettings = value

    override suspend fun update(settings: AppSettings) {
        value = settings
    }
}

private class FakeLibrary : MediaLibraryStore {
    val saved = mutableListOf<DownloadedMedia>()

    override fun observeAll(): Flow<List<DownloadedMedia>> = flowOf(saved.toList())

    override suspend fun all(): List<DownloadedMedia> = saved.toList()

    override suspend fun get(id: String): DownloadedMedia? = saved.firstOrNull { it.id == id }

    override suspend fun save(media: DownloadedMedia) {
        saved.removeAll { it.id == media.id }
        saved += media
    }

    override suspend fun delete(id: String) {
        saved.removeAll { it.id == id }
    }

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ) = Unit

    override suspend fun markExportedToGallery(id: String) = Unit

    override suspend fun markSeen(id: String) = Unit

    override suspend fun deleteExpired(now: Instant): Int = 0

    override suspend fun usedBytes(): Long = saved.sumOf { it.sizeBytes }

    override suspend fun deleteAll(includePinned: Boolean): Int = 0
}

private class FakeJobs : DownloadJobStore {
    private val stored = linkedMapOf<String, DownloadJob>()

    fun all(): List<DownloadJob> = stored.values.toList()

    override fun observeActive(): Flow<List<DownloadJob>> = flowOf(emptyList())

    override fun observeAll(): Flow<List<DownloadJob>> = flowOf(stored.values.toList())

    override suspend fun active(): List<DownloadJob> = stored.values.toList()

    override suspend fun save(job: DownloadJob) {
        stored[job.id] = job
    }

    override suspend fun updateProgress(
        id: String,
        progress: Int,
        status: DownloadStatus,
    ) {
        stored[id]?.let { stored[id] = it.copy(progress = progress, status = status) }
    }

    override suspend fun delete(id: String) {
        stored.remove(id)
    }

    override suspend fun deleteCompleted(): Int {
        val completed = stored.filterValues { it.status == DownloadStatus.COMPLETED }.keys
        completed.forEach(stored::remove)
        return completed.size
    }
}

private class FakeReporter : DownloadErrorReporter {
    val errors = mutableListOf<Throwable>()

    override fun capture(error: Throwable) {
        errors += error
    }
}

private class FakeProber : MediaProber {
    override suspend fun probe(filePath: String): MediaMetadata =
        MediaMetadata(width = 1280, height = 720, durationMs = 15_000, mimeType = "video/mp4")
}

private class FakeMediaProcessor : MediaProcessor {
    val removed = mutableListOf<String>()

    override suspend fun mux(
        videoPath: String,
        audioPath: String,
        outputPath: String,
    ): String = error("mux is not used by the download tests")

    override suspend fun extractAudio(
        inputPath: String,
        outputPath: String,
    ): String = error("extractAudio is not used by the download tests")

    override suspend fun removeAudio(
        inputPath: String,
        outputPath: String,
    ): String {
        removed += inputPath
        File(outputPath).writeText("silent")
        return outputPath
    }

    override suspend fun downloadHls(
        url: String,
        outputPath: String,
        headers: Map<String, String>,
    ): String = error("downloadHls is not used by the download tests")
}

private class FakeStorage(
    private val root: File,
) : DownloadStorage {
    val libraryRoot: File = File(root.parentFile, "library").apply { mkdirs() }

    override fun scratchDirectory(jobId: String): File = File(root, jobId).apply { mkdirs() }

    override fun clearScratch(jobId: String) {
        File(root, jobId).deleteRecursively()
    }

    override fun commitItems(
        jobId: String,
        items: List<StagedItem>,
    ): List<CommittedItem> {
        val committed =
            items.map { item ->
                val directory = File(libraryRoot, item.itemId).apply { mkdirs() }
                val media = File(directory, item.mediaFile.name).apply { item.mediaFile.copyTo(this, overwrite = true) }
                val thumb = item.thumbFile?.let { File(directory, it.name).apply { it.copyTo(this, overwrite = true) } }
                CommittedItem(item.itemId, media, thumb)
            }
        clearScratch(jobId)
        return committed
    }
}

private class FakeDownloader(
    private val file: File,
    private val platform: Platform,
    private val error: Throwable? = null,
    private val title: String = "Clip",
) : Downloader {
    var calls = 0

    override fun supports(platform: Platform): Boolean = platform == this.platform

    override suspend fun download(url: String): MediaResult {
        calls++
        error?.let { throw it }
        return MediaResult(
            items = listOf(MediaItem(MediaType.VIDEO, file.absolutePath, size = file.length(), url = url)),
            title = title,
            description = "Post text",
            platform = platform,
            url = url,
        )
    }
}

private class FakeQualityDownloader(
    private val file: File,
    private val platform: Platform,
    private val error: Throwable? = null,
) : QualityCapableDownloader {
    var requestedQuality: Quality? = null
    var bestCalls = 0
    var audioCalls = 0
    var formatCalls = 0

    override fun supports(platform: Platform): Boolean = platform == this.platform

    override suspend fun download(url: String): MediaResult = downloadQuality(url, Quality.default)

    override suspend fun downloadQuality(
        url: String,
        quality: Quality,
    ): MediaResult {
        requestedQuality = quality
        error?.let { throw it }
        return result(url, MediaType.VIDEO)
    }

    override suspend fun downloadBest(url: String): MediaResult {
        bestCalls++
        error?.let { throw it }
        return downloadQuality(url, Quality.BEST)
    }

    override suspend fun downloadAudio(url: String): MediaResult {
        audioCalls++
        return result(url, MediaType.AUDIO)
    }

    override suspend fun analyzeFormats(url: String): FormatSummary {
        formatCalls++
        return FormatSummary(
            title = "Clip",
            durationSeconds = 12.0,
            entries = listOf(FormatEntry(height = 720, size = 1024)),
        )
    }

    private fun result(
        url: String,
        type: MediaType,
    ): MediaResult =
        MediaResult(
            items = listOf(MediaItem(type, file.absolutePath, size = file.length(), url = url)),
            title = "Clip",
            description = "Post text",
            platform = platform,
            url = url,
        )
}
