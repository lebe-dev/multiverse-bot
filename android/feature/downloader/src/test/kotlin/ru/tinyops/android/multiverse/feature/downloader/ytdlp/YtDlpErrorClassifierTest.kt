package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError

class YtDlpErrorClassifierTest {
    @Test
    fun `classifies private and missing content as unavailable`() {
        val messages =
            listOf(
                "ERROR: [youtube] abc: Private video. Sign in if you've been granted access",
                "ERROR: [instagram] abc: This content is not available",
                "ERROR: [twitter] abc: HTTP Error 404: Not Found",
                "ERROR: [youtube] abc: This video has been removed by the uploader",
                "ERROR: [youtube] abc: Sign in to confirm you're not a bot",
            )

        for (message in messages) {
            val error = YtDlpErrorClassifier.classify(message)
            assertTrue(message, error is DownloadError.ContentUnavailable)
            assertTrue(error.isExpected)
        }
    }

    @Test
    fun `classifies posts without media as no media`() {
        val messages =
            listOf(
                "ERROR: [instagram] abc: There is no video in this post",
                "ERROR: [twitter] abc: No media found",
            )

        for (message in messages) {
            val error = YtDlpErrorClassifier.classify(message)
            assertTrue(message, error is DownloadError.NoMedia)
            assertTrue(error.isExpected)
        }
    }

    @Test
    fun `classifies rate limiting as a retryable state`() {
        val messages =
            listOf(
                "ERROR: Unable to download video subtitles for 'en': HTTP Error 429: Too Many Requests",
                "ERROR: [youtube] abc: HTTP Error 429: Too Many Requests",
            )

        for (message in messages) {
            val error = YtDlpErrorClassifier.classify(message)
            assertTrue(message, error is DownloadError.RateLimited)
            assertEquals(false, error.isExpected)
        }
    }

    @Test
    fun `classifies everything else as a failure`() {
        val messages =
            listOf(
                "ERROR: [youtube] abc: Requested format is not available",
                "ERROR: Unable to download webpage: timeout",
                "ERROR: Unsupported URL: https://example.com/video",
            )

        for (message in messages) {
            val error = YtDlpErrorClassifier.classify(message)
            assertTrue(message, error is DownloadError.DownloadFailed)
            assertEquals(false, error.isExpected)
        }
    }

    @Test
    fun `keeps only the first non-empty line as the message`() {
        val error =
            YtDlpErrorClassifier.classify(
                "WARNING: something\n\nERROR: [youtube] abc: Private video\nERROR: more detail",
            )

        assertEquals("WARNING: something", error.message)
    }

    @Test
    fun `falls back to a generic message`() {
        val error = YtDlpErrorClassifier.classify("\n\n")

        assertTrue(error is DownloadError.DownloadFailed)
        assertEquals("yt-dlp failed", error.message)
    }
}
