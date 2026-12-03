package ru.tinyops.android.multiverse.core.domain

import java.io.File
import java.time.Instant

/** Persists Netscape cookies per platform. */
interface CookieStore {
    suspend fun save(
        platform: Platform,
        data: ByteArray,
    )

    suspend fun get(platform: Platform): ByteArray?

    suspend fun delete(platform: Platform)

    suspend fun storedPlatforms(): List<Platform>

    /** Import time of the stored cookies of [platform], or null when none are stored. */
    suspend fun lastUpdated(platform: Platform): Instant?
}

/**
 * Writes cookies into a temporary Netscape file for external extractors.
 * Files live in a non-backed-up app directory and are removed on [clear].
 */
interface CookieMaterializer {
    suspend fun materialize(platform: Platform): File?

    suspend fun clear()
}
