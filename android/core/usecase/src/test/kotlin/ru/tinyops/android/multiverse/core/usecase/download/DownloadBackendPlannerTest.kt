package ru.tinyops.android.multiverse.core.usecase.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.ThreadsEngine
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine

class DownloadBackendPlannerTest {
    @Test
    fun `default engines follow the bot order`() {
        val plan = DownloadBackendPlanner.plan(AppSettings())

        assertEquals(
            listOf(
                DownloadBackendKind.THREADS_DIRECT,
                DownloadBackendKind.GIPHY,
                DownloadBackendKind.REDDIT,
                DownloadBackendKind.INSTAGRAM,
                DownloadBackendKind.YTDLP,
            ),
            plan,
        )
    }

    @Test
    fun `threads android engine is tried before the direct scraper`() {
        val plan = DownloadBackendPlanner.plan(AppSettings(threadsEngine = ThreadsEngine.ANDROID))

        assertEquals(
            listOf(
                DownloadBackendKind.THREADS_ANDROID,
                DownloadBackendKind.THREADS_DIRECT,
                DownloadBackendKind.GIPHY,
                DownloadBackendKind.REDDIT,
                DownloadBackendKind.INSTAGRAM,
                DownloadBackendKind.YTDLP,
            ),
            plan,
        )
    }

    @Test
    fun `lovethreads replaces the other threads backends`() {
        val plan = DownloadBackendPlanner.plan(AppSettings(threadsEngine = ThreadsEngine.LOVETHREADS))

        assertEquals(DownloadBackendKind.LOVETHREADS, plan.first())
        assertFalse(plan.contains(DownloadBackendKind.THREADS_DIRECT))
        assertFalse(plan.contains(DownloadBackendKind.THREADS_ANDROID))
    }

    @Test
    fun `savevids engine is registered before yt-dlp`() {
        val plan = DownloadBackendPlanner.plan(AppSettings(youtubeEngine = YouTubeEngine.SAVEVIDS))

        val savevids = plan.indexOf(DownloadBackendKind.SAVEVIDS)
        val ytDlp = plan.indexOf(DownloadBackendKind.YTDLP)
        assertTrue(savevids >= 0)
        assertTrue(savevids < ytDlp)
        assertEquals(DownloadBackendKind.YTDLP, plan.last())
    }

    @Test
    fun `instagram downloader is registered before yt-dlp`() {
        val plan = DownloadBackendPlanner.plan(AppSettings())

        val instagram = plan.indexOf(DownloadBackendKind.INSTAGRAM)
        val ytDlp = plan.indexOf(DownloadBackendKind.YTDLP)
        assertTrue(instagram >= 0)
        assertTrue(instagram < ytDlp)
    }

    @Test
    fun `instagram stays disabled until the setting is enabled`() {
        val disabled = platformGate(AppSettings(instagramDownloadsEnabled = false))
        val enabled = platformGate(AppSettings(instagramDownloadsEnabled = true))

        assertFalse(disabled(Platform.INSTAGRAM))
        assertTrue(enabled(Platform.INSTAGRAM))
        assertTrue(disabled(Platform.YOUTUBE))
        assertTrue(disabled(Platform.THREADS))
    }
}
