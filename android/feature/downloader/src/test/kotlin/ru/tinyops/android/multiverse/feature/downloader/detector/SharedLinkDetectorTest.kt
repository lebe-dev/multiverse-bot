package ru.tinyops.android.multiverse.feature.downloader.detector

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.SettingsRepository

class SharedLinkDetectorTest {
    @Test
    fun `extracts the link from text with a title`() =
        runTest {
            val detector = SharedLinkDetector(FakeSettings(AppSettings()))

            val url = detector.firstSupportedUrl("Amazing clip https://youtu.be/abc123")

            assertEquals("https://youtu.be/abc123", url)
            assertEquals(Platform.YOUTUBE, detector.detect("https://youtu.be/abc123"))
        }

    @Test
    fun `picks the first supported link and skips unrelated urls`() =
        runTest {
            val detector = SharedLinkDetector(FakeSettings(AppSettings()))

            val url =
                detector.firstSupportedUrl(
                    "Read more at https://example.com/post then watch " +
                        "https://www.reddit.com/r/videos/comments/abc/title/",
                )

            assertEquals("https://www.reddit.com/r/videos/comments/abc/title/", url)
        }

    @Test
    fun `instagram links are ignored while the setting is off`() =
        runTest {
            val detector = SharedLinkDetector(FakeSettings(AppSettings(instagramDownloadsEnabled = false)))

            assertNull(detector.firstSupportedUrl("https://www.instagram.com/reel/abc/"))
            assertEquals(Platform.UNKNOWN, detector.detect("https://www.instagram.com/reel/abc/"))
        }

    @Test
    fun `instagram links are accepted when the setting is on`() =
        runTest {
            val detector = SharedLinkDetector(FakeSettings(AppSettings(instagramDownloadsEnabled = true)))

            assertEquals(
                "https://www.instagram.com/reel/abc/",
                detector.firstSupportedUrl("Reel https://www.instagram.com/reel/abc/"),
            )
            assertEquals(Platform.INSTAGRAM, detector.detect("https://www.instagram.com/reel/abc/"))
        }

    @Test
    fun `instagram share links respect the download setting`() =
        runTest {
            val url = "https://www.instagram.com/share/K8Ovi7qyV"
            val enabled = SharedLinkDetector(FakeSettings(AppSettings(instagramDownloadsEnabled = true)))
            val disabled = SharedLinkDetector(FakeSettings(AppSettings(instagramDownloadsEnabled = false)))

            assertEquals(Platform.INSTAGRAM, enabled.detect(url))
            assertEquals(url, enabled.firstSupportedUrl("Instagram $url"))
            assertNull(disabled.firstSupportedUrl(url))
        }

    @Test
    fun `text without a supported link returns null`() =
        runTest {
            val detector = SharedLinkDetector(FakeSettings(AppSettings()))

            assertNull(detector.firstSupportedUrl("no links here"))
            assertNull(detector.firstSupportedUrl("https://example.com/page"))
        }
}

private class FakeSettings(
    private val value: AppSettings,
) : SettingsRepository {
    override val settings: Flow<AppSettings> = flowOf(value)

    override suspend fun current(): AppSettings = value

    override suspend fun update(settings: AppSettings) = Unit
}
