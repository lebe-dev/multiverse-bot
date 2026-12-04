package ru.tinyops.android.multiverse.core.domain

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DomainModelsTest {
    @Test
    fun `downloaded media expiration respects pinned flag and exact boundary`() {
        val now = Instant.parse("2026-06-01T12:00:00Z")
        val base =
            DownloadedMedia(
                id = "1",
                sourceUrl = "https://example.com",
                platform = Platform.YOUTUBE,
                title = "video",
                mediaType = MediaType.VIDEO,
                filePath = "/tmp/v.mp4",
                createdAt = now.minusSeconds(60),
                expiresAt = now,
            )

        assertTrue(base.isExpired(now))
        assertFalse(base.copy(pinned = true).isExpired(now))
        assertFalse(base.copy(expiresAt = null).isExpired(now))
        assertFalse(base.copy(expiresAt = now.plusSeconds(1)).isExpired(now))
    }

    @Test
    fun `downloaded media remaining clamps past deadlines and null expiry to zero`() {
        val now = Instant.parse("2026-06-01T12:00:00Z")
        val base =
            DownloadedMedia(
                id = "1",
                sourceUrl = "https://example.com",
                platform = Platform.YOUTUBE,
                title = "video",
                mediaType = MediaType.VIDEO,
                filePath = "/tmp/v.mp4",
                createdAt = now.minusSeconds(60),
            )

        assertEquals(Duration.ZERO, base.remaining(now))
        assertEquals(Duration.ZERO, base.copy(expiresAt = now.minusSeconds(10)).remaining(now))
        assertEquals(Duration.ofMinutes(5), base.copy(expiresAt = now.plusSeconds(300)).remaining(now))
    }

    @Test
    fun `download error marks only content unavailable and no media as expected`() {
        assertTrue(DownloadError.ContentUnavailable().isExpected)
        assertTrue(DownloadError.NoMedia().isExpected)
        assertFalse(DownloadError.UnsupportedPlatform().isExpected)
        assertFalse(DownloadError.DownloadFailed().isExpected)
        assertFalse(DownloadError.RateLimited().isExpected)
        assertFalse(DownloadError.NotImplemented().isExpected)
    }

    @Test
    fun `enum parsers resolve known values and fall back to defaults`() {
        assertEquals(Platform.YOUTUBE, Platform.fromKey("YouTube"))
        assertEquals(Platform.UNKNOWN, Platform.fromKey("unknown-platform"))

        assertEquals(Quality.P1080, Quality.fromApiValue("1080p"))
        assertEquals(Quality.default, Quality.fromApiValue("4k"))

        assertEquals(ThemeMode.DARK, ThemeMode.fromValue("dark"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromValue("invalid"))

        assertEquals(YouTubeEngine.SAVEVIDS, YouTubeEngine.fromValue("savevids"))
        assertEquals(YouTubeEngine.DEFAULT, YouTubeEngine.fromValue("invalid"))

        assertEquals(ThreadsEngine.ANDROID, ThreadsEngine.fromValue("android"))
        assertEquals(ThreadsEngine.DEFAULT, ThreadsEngine.fromValue("invalid"))

        assertEquals(YtDlpChannel.NIGHTLY, YtDlpChannel.fromValue("nightly"))
        assertEquals(YtDlpChannel.STABLE, YtDlpChannel.fromValue("invalid"))

        assertEquals(PlayerMode.SYSTEM_CHOOSER, PlayerMode.fromValue("system_chooser"))
        assertEquals(PlayerMode.BUILT_IN, PlayerMode.fromValue("invalid"))

        assertEquals(Retention.DAYS_7, Retention.fromDays(7))
        assertEquals(Retention.default, Retention.fromDays(999))
    }
}
