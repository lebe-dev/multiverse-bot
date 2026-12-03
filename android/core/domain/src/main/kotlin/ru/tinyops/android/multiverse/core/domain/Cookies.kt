package ru.tinyops.android.multiverse.core.domain

import java.io.File

/** Persists Netscape cookies per platform. */
interface CookieStore {
    suspend fun save(
        platform: Platform,
        data: ByteArray,
    )

    suspend fun get(platform: Platform): ByteArray?

    suspend fun delete(platform: Platform)

    suspend fun storedPlatforms(): List<Platform>
}

/**
 * Writes cookies into a temporary Netscape file for external extractors.
 * Files live in a non-backed-up app directory and are removed on [clear].
 */
interface CookieMaterializer {
    suspend fun materialize(platform: Platform): File?

    suspend fun clear()
}
