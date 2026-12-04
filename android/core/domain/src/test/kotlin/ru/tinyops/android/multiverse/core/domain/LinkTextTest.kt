package ru.tinyops.android.multiverse.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class LinkTextTest {
    @Test
    fun `strips the https scheme`() {
        assertEquals("youtu.be/abc", displayLink("https://youtu.be/abc"))
    }

    @Test
    fun `strips the http scheme`() {
        assertEquals("example.com/path", displayLink("http://example.com/path"))
    }

    @Test
    fun `strips the www prefix`() {
        assertEquals("threads.com/t/abc", displayLink("www.threads.com/t/abc"))
    }

    @Test
    fun `keeps links without a scheme`() {
        assertEquals("example.com", displayLink("example.com"))
    }
}
