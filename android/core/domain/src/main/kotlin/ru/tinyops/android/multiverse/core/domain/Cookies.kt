package ru.tinyops.android.multiverse.core.domain

import java.io.File
import java.time.Instant

/** State of the cookies stored for a platform. */
data class CookieStatus(
    /** When the cookie file was imported. */
    val updatedAt: Instant,
    /**
     * True when the session cookies of the platform have all expired. A file without session
     * cookies falls back to checking every cookie in it.
     */
    val expired: Boolean,
)

/** Persists Netscape cookies per platform. */
interface CookieStore {
    suspend fun save(
        platform: Platform,
        data: ByteArray,
    )

    suspend fun get(platform: Platform): ByteArray?

    suspend fun delete(platform: Platform)

    suspend fun storedPlatforms(): List<Platform>

    /** Stored cookie metadata of [platform], or null when none are stored. */
    suspend fun status(platform: Platform): CookieStatus?
}

/**
 * Writes cookies into a temporary Netscape file for external extractors.
 * Files live in a non-backed-up app directory and are removed on [clear].
 */
interface CookieMaterializer {
    suspend fun materialize(platform: Platform): File?

    suspend fun clear()
}
