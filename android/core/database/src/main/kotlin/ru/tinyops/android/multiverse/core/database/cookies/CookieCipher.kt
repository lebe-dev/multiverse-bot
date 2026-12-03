package ru.tinyops.android.multiverse.core.database.cookies

/**
 * Symmetric AES-256-GCM cipher used for cookie blobs.
 *
 * The implementation is injectable so tests can run without the Android Keystore.
 */
interface CookieCipher {
    /** Encrypts [plaintext] and returns a self-contained payload with its initialization vector. */
    fun encrypt(plaintext: ByteArray): ByteArray

    /** Decrypts a payload produced by [encrypt]. */
    fun decrypt(payload: ByteArray): ByteArray
}
