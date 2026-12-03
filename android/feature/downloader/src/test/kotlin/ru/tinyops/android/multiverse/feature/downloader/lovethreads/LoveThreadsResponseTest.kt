package ru.tinyops.android.multiverse.feature.downloader.lovethreads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError

class LoveThreadsResponseTest {
    @Test
    fun `parses video links`() {
        val urls =
            LoveThreadsResponse.parse(
                """{"status":"ok","data":"<a title=\"Download Video\" """ +
                    """href=\"https://lovethreads.net/dl/v.mp4\">Download</a>"}""",
            )

        assertEquals(listOf("https://lovethreads.net/dl/v.mp4"), urls)
    }

    @Test
    fun `private post message is content unavailable`() {
        val body =
            """{"status":"ok","p":"instagram","mess":"Error: Post is private. Please use the """ +
                """<a href=\"/en/private-threads-downloader\"><b>Download Private Threads</b></a> feature.",""" +
                """"url":"https://www.threads.com/share/_-qs5kjHX/"}"""
        val error = runCatching { LoveThreadsResponse.parse(body) }.exceptionOrNull()

        assertTrue(error is DownloadError.ContentUnavailable)
        assertEquals(
            "lovethreads.net: Error: Post is private. Please use the Download Private Threads feature.",
            error?.message,
        )
    }

    @Test
    fun `other service message stays a download failure`() {
        val error =
            runCatching { LoveThreadsResponse.parse("""{"status":"ok","mess":"Error: Too many requests"}""") }
                .exceptionOrNull()

        assertTrue(error is DownloadError.DownloadFailed)
        assertEquals("lovethreads.net: Error: Too many requests", error?.message)
    }

    @Test
    fun `photo only post reports no media`() {
        val body =
            """{"status":"ok","data":"<li><span class=\"icon-dlimage\"></span>""" +
                """<select class=\"photo-option\"><option value=\"https://img.jpg\">""" +
                """1080x1350</option></select></li>"}"""
        val error = runCatching { LoveThreadsResponse.parse(body) }.exceptionOrNull()

        assertTrue(error is DownloadError.NoMedia)
        assertTrue(error?.message.orEmpty().contains("post contains only images"))
    }

    @Test
    fun `unrecognized markup fails without a definitive class`() {
        val error =
            runCatching { LoveThreadsResponse.parse("""{"status":"ok","data":"<div>something new</div>"}""") }
                .exceptionOrNull()

        assertTrue(error is DownloadError.DownloadFailed)
        assertTrue(error?.message.orEmpty().contains("no video links in lovethreads.net response"))
    }

    @Test
    fun `empty response fails`() {
        val error = runCatching { LoveThreadsResponse.parse("""{"status":"ok"}""") }.exceptionOrNull()

        assertEquals("lovethreads.net returned an empty response", error?.message)
    }

    @Test
    fun `failed status carries the service message`() {
        val error =
            runCatching { LoveThreadsResponse.parse("""{"status":"error","mess":"Invalid URL"}""") }
                .exceptionOrNull()

        assertEquals("lovethreads.net status error: Invalid URL", error?.message)
    }

    @Test
    fun `invalid json fails`() {
        val error = runCatching { LoveThreadsResponse.parse("<html>Cloudflare</html>") }.exceptionOrNull()

        assertTrue(error is DownloadError.DownloadFailed)
        assertTrue(error?.message.orEmpty().contains("parse lovethreads.net response"))
    }

    @Test
    fun `extracts urls in both attribute orders and unescapes ampersands`() {
        val html =
            """
            <a title="Download Video" href="https://lovethreads.net/dl/v1.mp4?a=1&amp;b=2">one</a>
            <a href="https://lovethreads.net/dl/v1.mp4?a=1&amp;b=2" title="Download Video">one</a>
            <a href="https://lovethreads.net/dl/v2.mp4" title="Download Video">two</a>
            """.trimIndent()

        val urls = LoveThreadsResponse.parseVideoUrls(html)

        assertEquals(
            listOf("https://lovethreads.net/dl/v1.mp4?a=1&b=2", "https://lovethreads.net/dl/v2.mp4"),
            urls,
        )
    }

    @Test
    fun `ignores pages without video links`() {
        assertTrue(LoveThreadsResponse.parseVideoUrls("").isEmpty())
        assertTrue(
            LoveThreadsResponse.parseVideoUrls(
                """<li><span class="icon-dlimage"></span><select class="photo-option"></select></li>""",
            ).isEmpty(),
        )
    }
}
