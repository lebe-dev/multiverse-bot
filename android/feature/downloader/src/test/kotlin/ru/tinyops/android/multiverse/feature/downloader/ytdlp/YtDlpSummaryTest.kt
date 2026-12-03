package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError

class YtDlpSummaryTest {
    @Test
    fun `parses title duration and formats`() {
        val summary =
            parseFormatsJson(
                """
                {
                  "title": "Test Video",
                  "duration": 120.0,
                  "formats": [
                    {"height": 360, "vcodec": "avc1.42001E", "acodec": "mp4a.40.2", "filesize": 5000000},
                    {"height": 720, "vcodec": "avc1.4d401f", "acodec": "mp4a.40.2", "filesize": 15000000},
                    {"height": 1080, "vcodec": "avc1.640028", "acodec": "mp4a.40.2", "filesize": 30000000}
                  ]
                }
                """.trimIndent(),
            )

        assertEquals("Test Video", summary.title)
        assertEquals(120.0, summary.durationSeconds, 0.001)
        assertEquals(3, summary.entries.size)
        assertTrue(summary.entries[0].height < summary.entries[1].height)
        assertEquals(360, summary.minHeight)
        assertEquals(1080, summary.maxHeight)
        assertEquals(15_000_000L, summary.height720Size)
        assertEquals(30_000_000L, summary.maxSize)
    }

    @Test
    fun `adds the audio track size to video only formats`() {
        val summary =
            buildSummary(
                title = "Split Tracks",
                duration = 60.0,
                formats =
                    listOf(
                        YtDlpFormatInfo(vcodec = "none", acodec = "mp4a", fileSize = 1_000_000),
                        YtDlpFormatInfo(height = 720, vcodec = "avc1", acodec = "none", fileSize = 10_000_000),
                    ),
            )

        assertEquals(1, summary.entries.size)
        assertEquals(11_000_000L, summary.entries[0].size)
    }

    @Test
    fun `returns an empty summary without formats`() {
        val summary = parseFormatsJson("""{"title": "Empty", "duration": 10}""")

        assertEquals("Empty", summary.title)
        assertTrue(summary.entries.isEmpty())
        assertEquals(0, summary.minHeight)
        assertEquals(0, summary.maxHeight)
    }

    @Test
    fun `estimates the size from the bitrate`() {
        val summary =
            buildSummary(
                title = "",
                duration = 100.0,
                formats = listOf(YtDlpFormatInfo(height = 480, vcodec = "avc1", acodec = "mp4a", tbr = 800.0)),
            )

        assertEquals(1, summary.entries.size)
        assertEquals(800L * 1000 / 8 * 100, summary.entries[0].size)
    }

    @Test
    fun `skips formats without a usable height`() {
        val summary =
            buildSummary(
                title = "",
                duration = 10.0,
                formats =
                    listOf(
                        YtDlpFormatInfo(height = null, vcodec = "avc1", acodec = "mp4a", fileSize = 1000),
                        YtDlpFormatInfo(height = 0, vcodec = "avc1", acodec = "mp4a", fileSize = 2000),
                        YtDlpFormatInfo(height = 480, vcodec = "avc1", acodec = "mp4a", fileSize = 5_000_000),
                    ),
            )

        assertEquals(1, summary.entries.size)
        assertEquals(480, summary.entries[0].height)
    }

    @Test
    fun `excludes low resolutions from the minimum`() {
        val summary =
            buildSummary(
                title = "",
                duration = 10.0,
                formats =
                    listOf(
                        YtDlpFormatInfo(height = 144, vcodec = "avc1", acodec = "mp4a", fileSize = 500_000),
                        YtDlpFormatInfo(height = 360, vcodec = "avc1", acodec = "mp4a", fileSize = 2_000_000),
                    ),
            )

        assertEquals(360, summary.minHeight)
        assertEquals(2, summary.entries.size)
    }

    @Test
    fun `treats null metadata fields as absent`() {
        val summary =
            parseFormatsJson(
                """
                {"title": "Nulls", "duration": 5, "formats": [
                  {"height": 720, "vcodec": "avc1", "acodec": "mp4a", "filesize": null, "filesize_approx": null, "tbr": null}
                ]}
                """.trimIndent(),
            )

        assertEquals(1, summary.entries.size)
        assertEquals(0L, summary.entries[0].size)
        assertEquals(0L, summary.maxSize)
    }

    @Test
    fun `rejects output without json`() {
        assertThrows(DownloadError.DownloadFailed::class.java) {
            parseFormatsJson("ERROR: something went wrong")
        }
    }

    @Test
    fun `rejects malformed json`() {
        assertThrows(DownloadError.DownloadFailed::class.java) {
            parseFormatsJson("""{"title": }""")
        }
    }
}
