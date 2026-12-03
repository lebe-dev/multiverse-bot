package ru.tinyops.android.multiverse.core.domain

/**
 * Source platform of a media item or subscription.
 */
enum class Platform(val key: String) {
    YOUTUBE("youtube"),
    INSTAGRAM("instagram"),
    TWITTER("twitter"),
    THREADS("threads"),
    GIPHY("giphy"),
    REDDIT("reddit"),
    UNKNOWN("unknown"),
    ;

    override fun toString(): String = key

    companion object {
        fun fromKey(key: String): Platform = entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: UNKNOWN
    }
}
