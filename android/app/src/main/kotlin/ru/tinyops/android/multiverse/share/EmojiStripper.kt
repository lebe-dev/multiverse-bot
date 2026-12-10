package ru.tinyops.android.multiverse.share

private const val ZERO_WIDTH_JOINER: Int = 0x200D
private const val VARIATION_SELECTOR_TEXT: Int = 0xFE0E
private const val VARIATION_SELECTOR_EMOJI: Int = 0xFE0F
private const val COMBINING_KEYCAP: Int = 0x20E3
private const val WAVING_BLACK_FLAG: Int = 0x1F3F4
private const val TAG_SPACE: Int = 0xE0020
private const val TAG_TILDE: Int = 0xE007E
private const val TAG_TERMINATOR: Int = 0xE007F

/** Code point ranges that render as emoji without a variation selector. */
private val EMOJI_BLOCKS =
    listOf(
        0x1F300..0x1F5FF,
        0x1F600..0x1F64F,
        0x1F680..0x1F6FF,
        0x1F900..0x1F9FF,
        0x1FA70..0x1FAFF,
        0x2600..0x26FF,
        0x2700..0x27BF,
    )

/** Single-code-point emoji symbols outside [EMOJI_BLOCKS]. */
private val EMOJI_SYMBOLS =
    listOf(
        0x1F004..0x1F004,
        0x1F0CF..0x1F0CF,
        0x1F18E..0x1F18E,
        0x1F191..0x1F19A,
        0x231A..0x231B,
        0x23E9..0x23F3,
        0x23F8..0x23FA,
        0x25FD..0x25FE,
        0x2B1B..0x2B1C,
        0x2B50..0x2B50,
        0x2B55..0x2B55,
    )

/** Symbols that render as emoji only when followed by a variation selector. */
private val TEXT_SYMBOLS =
    listOf(
        0x00A9..0x00A9,
        0x00AE..0x00AE,
        0x203C..0x203C,
        0x2049..0x2049,
        0x2122..0x2122,
        0x2139..0x2139,
        0x2194..0x2199,
        0x21A9..0x21AA,
        0x2328..0x2328,
        0x23CF..0x23CF,
        0x24C2..0x24C2,
        0x25AA..0x25AB,
        0x25B6..0x25B6,
        0x25C0..0x25C0,
        0x25FB..0x25FC,
        0x2934..0x2935,
        0x2B05..0x2B07,
        0x3030..0x3030,
        0x303D..0x303D,
        0x3297..0x3297,
        0x3299..0x3299,
        0x1F170..0x1F171,
        0x1F17E..0x1F17F,
        0x1F202..0x1F202,
        0x1F21A..0x1F21A,
        0x1F22F..0x1F22F,
        0x1F232..0x1F23A,
        0x1F250..0x1F251,
    )

private val HORIZONTAL_RUN = Regex("[ \\t]+")
private val EXTRA_BLANK_LINES = Regex("\n{3,}")

/**
 * Removes emoji sequences from [text] and normalizes the whitespace they leave behind.
 *
 * Handles keycaps, regional indicator flags, subdivision flags, skin-tone modifiers,
 * variation selectors, and zero-width-joiner chains. Characters that only look like emoji
 * are kept: digits, `#`, `*`, Cyrillic, Latin, and punctuation.
 */
fun stripEmojis(text: String): String {
    if (text.isEmpty()) {
        return text
    }
    val builder = StringBuilder(text.length)
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        val next = index + Character.charCount(codePoint)
        val keycap = if (isKeycapBase(codePoint)) keycapEnd(text, next) else -1
        val emoji = if (keycap > 0) -1 else emojiEnd(text, codePoint, next)
        when {
            keycap > 0 -> index = keycap
            emoji > 0 -> index = emoji
            else -> {
                builder.append(text, index, next)
                index = next
            }
        }
    }
    return normalizeWhitespace(builder.toString())
}

/** Returns the index after the emoji cluster that starts at [start], or -1 when there is none. */
private fun emojiEnd(
    text: String,
    codePoint: Int,
    after: Int,
): Int {
    if (isRegionalIndicator(codePoint)) {
        return regionalIndicatorEnd(text, after)
    }
    if (!isEmojiComponent(codePoint, text, after)) {
        return -1
    }
    var end = if (codePoint == WAVING_BLACK_FLAG) tagSequenceEnd(text, after) else after
    while (true) {
        val step = clusterStep(text, end)
        if (step <= end) {
            break
        }
        end = step
    }
    return end
}

/** Returns the index after a modifier or a joined emoji at [index], or [index] when neither follows. */
private fun clusterStep(
    text: String,
    index: Int,
): Int {
    if (index >= text.length) {
        return index
    }
    val next = text.codePointAt(index)
    val nextEnd = index + Character.charCount(next)
    if (isModifier(next)) {
        return nextEnd
    }
    if (next != ZERO_WIDTH_JOINER || nextEnd >= text.length) {
        return index
    }
    val joined = text.codePointAt(nextEnd)
    val joinedEnd = nextEnd + Character.charCount(joined)
    if (!isEmojiComponent(joined, text, joinedEnd)) {
        return index
    }
    return if (joined == WAVING_BLACK_FLAG) tagSequenceEnd(text, joinedEnd) else joinedEnd
}

/** Returns the index after a keycap sequence, or -1 when the base is not followed by one. */
private fun keycapEnd(
    text: String,
    afterBase: Int,
): Int {
    var end = afterBase
    if (end < text.length && text.codePointAt(end) == VARIATION_SELECTOR_EMOJI) {
        end += Character.charCount(VARIATION_SELECTOR_EMOJI)
    }
    if (end < text.length && text.codePointAt(end) == COMBINING_KEYCAP) {
        return end + Character.charCount(COMBINING_KEYCAP)
    }
    return -1
}

/** Returns the index after a subdivision flag tag sequence, or [start] when there is none. */
private fun tagSequenceEnd(
    text: String,
    start: Int,
): Int {
    var end = start
    while (end < text.length && text.codePointAt(end) in TAG_SPACE..TAG_TILDE) {
        end += Character.charCount(text.codePointAt(end))
    }
    if (end < text.length && text.codePointAt(end) == TAG_TERMINATOR) {
        return end + Character.charCount(TAG_TERMINATOR)
    }
    return start
}

/** Returns the index after the regional indicator pair, or after a single indicator. */
private fun regionalIndicatorEnd(
    text: String,
    afterFirst: Int,
): Int {
    if (afterFirst < text.length && isRegionalIndicator(text.codePointAt(afterFirst))) {
        return afterFirst + Character.charCount(text.codePointAt(afterFirst))
    }
    return afterFirst
}

/** True for one or two code points that form an emoji on their own or with a variation selector. */
private fun isEmojiComponent(
    codePoint: Int,
    text: String,
    after: Int,
): Boolean = isCoreEmoji(codePoint) || (isTextSymbol(codePoint) && followedByEmojiSelector(text, after))

private fun isCoreEmoji(codePoint: Int): Boolean =
    inRanges(codePoint, EMOJI_BLOCKS) || inRanges(codePoint, EMOJI_SYMBOLS)

private fun isTextSymbol(codePoint: Int): Boolean = inRanges(codePoint, TEXT_SYMBOLS)

private fun followedByEmojiSelector(
    text: String,
    after: Int,
): Boolean = after < text.length && text.codePointAt(after) == VARIATION_SELECTOR_EMOJI

private fun isModifier(codePoint: Int): Boolean =
    codePoint in 0x1F3FB..0x1F3FF ||
        codePoint == VARIATION_SELECTOR_TEXT ||
        codePoint == VARIATION_SELECTOR_EMOJI

private fun isRegionalIndicator(codePoint: Int): Boolean = codePoint in 0x1F1E6..0x1F1FF

private fun isKeycapBase(codePoint: Int): Boolean =
    codePoint in '0'.code..'9'.code || codePoint == '#'.code || codePoint == '*'.code

private fun inRanges(
    codePoint: Int,
    ranges: List<IntRange>,
): Boolean = ranges.any { codePoint in it }

/**
 * Collapses runs of spaces and tabs, trims horizontal space on every line, drops leading and
 * trailing blank lines, and limits consecutive blank lines to one.
 */
private fun normalizeWhitespace(text: String): String =
    text.split('\n')
        .joinToString("\n") { line -> line.replace(HORIZONTAL_RUN, " ").trim(' ', '\t') }
        .trim('\n')
        .replace(EXTRA_BLANK_LINES, "\n\n")
