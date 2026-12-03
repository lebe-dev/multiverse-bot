package ru.tinyops.android.multiverse.core.database.cookies

import java.io.IOException
import javax.inject.Inject

/** Adds a format version byte around cipher payloads so the format can evolve. */
class CookieCrypto
    @Inject
    constructor(
        private val cipher: CookieCipher,
    ) {
        fun encrypt(plaintext: ByteArray): ByteArray = byteArrayOf(BLOB_VERSION) + cipher.encrypt(plaintext)

        fun decrypt(blob: ByteArray): ByteArray {
            if (blob.isEmpty() || blob[0] != BLOB_VERSION) {
                throw IOException("unsupported cookie blob format")
            }
            return cipher.decrypt(blob.copyOfRange(1, blob.size))
        }

        private companion object {
            const val BLOB_VERSION: Byte = 1
        }
    }
