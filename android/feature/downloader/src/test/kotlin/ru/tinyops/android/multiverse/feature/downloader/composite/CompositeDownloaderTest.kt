package ru.tinyops.android.multiverse.feature.downloader.composite

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector

class CompositeDownloaderTest {
    @Test
    fun `combined error mentions every failed backend and keeps the definitive class`() =
        runTest {
            val first = FailingBackend(DownloadError.DownloadFailed("android api returned 404"))
            val last = FailingBackend(DownloadError.NoMedia("marker not found"))
            val composite = CompositeDownloader(FixedDetector(Platform.THREADS), first, last)

            for (call in listOf<suspend () -> MediaResult>(
                { composite.download(URL) },
                { composite.download(URL, Platform.THREADS) },
            )) {
                val error = runCatching { call() }.exceptionOrNull()

                assertTrue(error is DownloadError.NoMedia)
                assertTrue(error?.message.orEmpty().contains("android api returned 404"))
                assertTrue(error?.message.orEmpty().contains("marker not found"))
                assertFalse(error is DownloadError.DownloadFailed)
            }
        }

    @Test
    fun `definitive answer wins over a later failure`() =
        runTest {
            val definitiveErrors =
                listOf(
                    DownloadError.NoMedia("media_type 19 has no video"),
                    DownloadError.ContentUnavailable("post is not available"),
                )

            for (definitive in definitiveErrors) {
                val first = FailingBackend(definitive)
                val last = FailingBackend(DownloadError.DownloadFailed("empty edges array"))
                val composite = CompositeDownloader(FixedDetector(Platform.THREADS), first, last)

                val error = runCatching { composite.download(URL) }.exceptionOrNull()

                assertEquals(definitive.javaClass, error?.javaClass)
                assertFalse(error is DownloadError.DownloadFailed)
                assertTrue(error?.message.orEmpty().contains("empty edges array"))
            }
        }

    @Test
    fun `rate limiting wins over a later generic failure`() =
        runTest {
            val first = FailingBackend(DownloadError.RateLimited("too many requests"))
            val last = FailingBackend(DownloadError.DownloadFailed("empty edges array"))
            val composite = CompositeDownloader(FixedDetector(Platform.THREADS), first, last)

            val error = runCatching { composite.download(URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.RateLimited)
            assertTrue(error?.message.orEmpty().contains("empty edges array"))
        }

    @Test
    fun `single failure keeps a plain backend message`() =
        runTest {
            val composite =
                CompositeDownloader(
                    FixedDetector(Platform.THREADS),
                    FailingBackend(IllegalStateException("boom")),
                )

            val error = runCatching { composite.download(URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertEquals("FailingBackend: boom", error?.message)
        }

    @Test
    fun `succeeds after an earlier backend failed`() =
        runTest {
            val composite =
                CompositeDownloader(
                    FixedDetector(Platform.THREADS),
                    FailingBackend(IllegalStateException("boom")),
                    OkBackend(),
                )

            val result = composite.download(URL)

            assertEquals("/tmp/video.mp4", result.firstItem()?.filePath)
        }

    @Test
    fun `skips backends that do not support the platform`() =
        runTest {
            val unsupported = FailingBackend(IllegalStateException("must not be called"), supported = false)
            val composite = CompositeDownloader(FixedDetector(Platform.THREADS), unsupported, OkBackend())

            val result = composite.download(URL)

            assertEquals("/tmp/video.mp4", result.firstItem()?.filePath)
            assertTrue(composite.supports(Platform.THREADS))
            assertFalse(composite.supports(Platform.REDDIT))
        }

    @Test
    fun `reports unsupported platform when no backend supports it`() =
        runTest {
            val gated = FailingBackend(IllegalStateException("must not be called"), supported = false)
            val composite = CompositeDownloader(FixedDetector(Platform.THREADS), gated)

            val error = runCatching { composite.download(URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.UnsupportedPlatform)
        }

    @Test
    fun `falls back to download when downloadMedia is not implemented`() =
        runTest {
            val composite = CompositeDownloader(FixedDetector(Platform.THREADS), MediaFallbackBackend())

            val result = composite.download(URL)

            assertEquals("fallback", result.title)
            assertEquals(Platform.THREADS, result.platform)
            assertEquals(URL, result.url)
        }

    @Test
    fun `prefers downloadMedia when the backend implements it`() =
        runTest {
            val composite = CompositeDownloader(FixedDetector(Platform.THREADS), MediaFirstBackend())

            val result = composite.download(URL)

            assertEquals("media", result.title)
        }

    private class FixedDetector(private val platform: Platform) : PlatformDetector {
        override fun detect(url: String): Platform = platform
    }

    private class FailingBackend(
        private val error: Exception,
        private val supported: Boolean = true,
    ) : Downloader {
        override fun supports(platform: Platform): Boolean = supported

        override suspend fun download(url: String): MediaResult = throw error
    }

    private class OkBackend : Downloader {
        override fun supports(platform: Platform): Boolean = platform == Platform.THREADS

        override suspend fun download(url: String): MediaResult =
            MediaResult(
                items = listOf(MediaItem(type = MediaType.VIDEO, filePath = "/tmp/video.mp4")),
                title = "video",
            )
    }

    private class MediaFallbackBackend : MediaDownloader {
        override fun supports(platform: Platform): Boolean = true

        override suspend fun downloadMedia(url: String): MediaResult = throw DownloadError.NotImplemented()

        override suspend fun download(url: String): MediaResult = MediaResult(title = "fallback")
    }

    private class MediaFirstBackend : MediaDownloader {
        override fun supports(platform: Platform): Boolean = true

        override suspend fun downloadMedia(url: String): MediaResult = MediaResult(title = "media")

        override suspend fun download(url: String): MediaResult = error("download must not be used")
    }

    private companion object {
        const val URL = "https://example.com"
    }
}
