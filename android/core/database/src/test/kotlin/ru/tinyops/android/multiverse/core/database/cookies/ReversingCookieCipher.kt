package ru.tinyops.android.multiverse.core.database.cookies

import java.io.IOException

internal class ReversingCookieCipher : CookieCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.reversedArray()

    override fun decrypt(payload: ByteArray): ByteArray {
        if (payload.isEmpty()) {
            throw IOException("empty payload")
        }
        return payload.reversedArray()
    }
}
