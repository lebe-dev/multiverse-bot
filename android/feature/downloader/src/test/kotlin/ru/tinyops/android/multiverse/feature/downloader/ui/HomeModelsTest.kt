package ru.tinyops.android.multiverse.feature.downloader.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.FormatEntry
import ru.tinyops.android.multiverse.core.domain.FormatSummary
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality

class HomeModelsTest {
    @Test
    fun `resolution maps to the matching quality bucket`() {
        assertEquals(Quality.P1080, qualityForHeight(2160))
        assertEquals(Quality.P1080, qualityForHeight(1080))
        assertEquals(Quality.P720, qualityForHeight(720))
        assertEquals(Quality.P480, qualityForHeight(480))
        assertEquals(Quality.P360, qualityForHeight(360))
        assertEquals(Quality.BEST, qualityForHeight(240))
    }

    @Test
    fun `download needs a url and a detected platform`() {
        assertFalse(HomeUiState().canDownload)
        assertFalse(HomeUiState(url = "https://youtu.be/x").canDownload)
        assertFalse(
            HomeUiState(
                url = "https://vimeo.com/1",
                platform = Platform.UNKNOWN,
                unsupported = true,
            ).canDownload,
        )
        assertTrue(
            HomeUiState(
                url = "https://youtu.be/x",
                platform = Platform.YOUTUBE,
            ).canDownload,
        )
    }

    @Test
    fun `clipboard chip hides when the url already matches`() {
        assertTrue(HomeUiState(clipboardUrl = "https://youtu.be/x").canUseClipboard)
        assertFalse(HomeUiState(url = "https://youtu.be/x", clipboardUrl = "https://youtu.be/x").canUseClipboard)
        assertFalse(HomeUiState().canUseClipboard)
    }

    @Test
    fun `sizes and durations are formatted for the format sheet`() {
        assertEquals("", formatSize(0))
        assertEquals("900 B", formatSize(900))
        assertEquals("1 KB", formatSize(1024))
        assertEquals("1.5 MB", formatSize(1024L * 1024L * 3 / 2))
        assertEquals("1:05", formatDuration(65.0))
        assertEquals("1:00:05", formatDuration(3605.0))
    }

    @Test
    fun `resolutions are listed highest first and skip unknown heights`() {
        val summary =
            FormatSummary(
                entries =
                    listOf(
                        FormatEntry(height = 360, size = 10),
                        FormatEntry(height = 0, size = 0),
                        FormatEntry(height = 1080, size = 40),
                        FormatEntry(height = 720, size = 20),
                    ),
            )

        assertEquals(listOf(1080, 720, 360), summary.resolutions.map { it.height })
    }
}
