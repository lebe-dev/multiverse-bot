package ru.tinyops.android.multiverse.share

import org.junit.Assert.assertEquals
import org.junit.Test

class EmojiStripperTest {
    @Test
    fun `removes standard emojis`() {
        assertEquals("Hello world", stripEmojis("Hello \uD83D\uDC4B world"))
        assertEquals("Cats and dogs", stripEmojis("Cats \uD83D\uDC31\uD83D\uDC36 and dogs"))
        assertEquals("Great", stripEmojis("\uD83D\uDD25Great\uD83D\uDE00"))
    }

    @Test
    fun `removes zero width joiner chains`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val technologist = "\uD83D\uDC69\u200D\uD83D\uDCBB"

        assertEquals("We are a family", stripEmojis("We are $family a family"))
        assertEquals("Developer", stripEmojis("$technologist Developer"))
    }

    @Test
    fun `removes skin tone modifiers and variation selectors`() {
        assertEquals("Great job", stripEmojis("\uD83D\uDC4D\uD83C\uDFFD Great job"))
        assertEquals("Love it", stripEmojis("Love \u2764\uFE0F it"))
        assertEquals("Sun up", stripEmojis("Sun \u2600\uFE0F up"))
    }

    @Test
    fun `removes regional and subdivision flags`() {
        val ukraine = "\uD83C\uDDFA\uD83C\uDDE6"
        val scotland = "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC73\uDB40\uDC63\uDB40\uDC74\uDB40\uDC7F"

        assertEquals("Ukraine", stripEmojis("$ukraine Ukraine"))
        assertEquals("Scotland", stripEmojis("$scotland Scotland"))
    }

    @Test
    fun `removes keycap sequences and keeps plain digits`() {
        assertEquals("Number one", stripEmojis("1\uFE0F\u20E3 Number one"))
        assertEquals("Hash", stripEmojis("#\uFE0F\u20E3 Hash"))
        assertEquals("Star", stripEmojis("*\uFE0F\u20E3 Star"))
        assertEquals("1 # * 2026", stripEmojis("1 # * 2026"))
    }

    @Test
    fun `removes text symbols only with an emoji variation selector`() {
        assertEquals("Copyright 2026", stripEmojis("Copyright \u00A9\uFE0F 2026"))
        assertEquals("Trademark", stripEmojis("Trademark \u2122\uFE0F"))
        assertEquals("Copyright \u00A9 2026, trademark \u2122", stripEmojis("Copyright \u00A9 2026, trademark \u2122"))
    }

    @Test
    fun `removes media and clock symbols`() {
        assertEquals("Time now", stripEmojis("\u23F0 Time \uD83D\uDD50 now"))
        assertEquals("Hourglass", stripEmojis("\u231B Hourglass"))
        assertEquals("Play now", stripEmojis("Play \u23F8\uFE0F now"))
    }

    @Test
    fun `keeps non-emoji text and links`() {
        val text = "Привет, мир! Hello 2026: #1 (test) https://example.com/a?b=c&d=1"

        assertEquals(text, stripEmojis(text))
    }

    @Test
    fun `drops lines that contain only emojis`() {
        assertEquals("", stripEmojis(" \uD83D\uDD25\uD83D\uDE00 "))
    }

    @Test
    fun `normalizes multi-line text`() {
        val text = "\n\nTitle \uD83D\uDD25\n\n\nBody  text\n\n"

        assertEquals("Title\n\nBody text", stripEmojis(text))
    }

    @Test
    fun `collapses horizontal whitespace and trims lines`() {
        assertEquals("Hello world\nnext line", stripEmojis("  Hello\t\tworld  \n next  line \t"))
    }
}
