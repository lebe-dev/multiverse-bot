package ru.tinyops.android.multiverse.feature.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DiagnosticLogEntry
import ru.tinyops.android.multiverse.core.domain.Platform
import java.time.Instant

class DiagnosticsTest {
    @Test
    fun `buildDiagnosticsLog includes configuration and excludes secrets`() {
        val state =
            SettingsUiState(
                settings =
                    AppSettings(
                        instagramDownloadsEnabled = true,
                        sentryEnabled = true,
                    ),
                cookies =
                    listOf(
                        CookiePlatformStatus(Platform.YOUTUBE, Instant.parse("2026-04-01T10:00:00Z")),
                        CookiePlatformStatus(Platform.INSTAGRAM, null),
                    ),
                usedBytes = 2048L,
                ytdlpVersion = "2026.03.01",
            )

        val log =
            buildDiagnosticsLog(
                state = state,
                appVersion = "1.2.3",
                gitHash = "abc1234",
                device = DeviceDescription("Google", "Pixel 9", "15", 35),
                now = Instant.parse("2026-04-02T12:00:00Z"),
            )

        assertTrue(log.contains("App: 1.2.3 (abc1234)"))
        assertTrue(log.contains("Android: 15 (SDK 35)"))
        assertTrue(log.contains("Device: Google Pixel 9"))
        assertTrue(log.contains("player=built_in"))
        assertTrue(log.contains("youtube=updated 2026-04-01T10:00:00"))
        assertTrue(log.contains("instagram=not imported"))
        assertTrue(log.contains("yt-dlp: 2026.03.01"))
        assertTrue(log.contains("Sentry: on"))
        assertFalse(log.contains("sessionid"))
    }

    @Test
    fun `buildDiagnosticsLog includes recent errors when present`() {
        val state =
            SettingsUiState(
                recentLogs =
                    listOf(
                        DiagnosticLogEntry(
                            timestamp = Instant.parse("2026-04-02T11:59:00Z"),
                            level = "ERROR",
                            tag = "DownloadService",
                            message = "threads: HTTP 429",
                            errorType = "RateLimited",
                        ),
                    ),
            )

        val log =
            buildDiagnosticsLog(
                state = state,
                appVersion = "1.2.3",
                gitHash = "abc1234",
                device = DeviceDescription("Google", "Pixel 9", "15", 35),
                now = Instant.parse("2026-04-02T12:00:00Z"),
            )

        assertTrue(log.contains("Recent errors:"))
        assertTrue(log.contains("2026-04-02T11:59:00 [ERROR/DownloadService] (RateLimited): threads: HTTP 429"))
    }
}
