package ru.tinyops.android.multiverse.core.database.cookies

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

/**
 * AES-256-GCM cipher backed by a non-exportable Android Keystore key.
 *
 * The stored payload is the 12-byte initialization vector followed by the ciphertext
 * and authentication tag.
 */
class AndroidKeystoreCookieCipher
    @Inject
    constructor(
        private val keyAlias: String = DEFAULT_KEY_ALIAS,
    ) : CookieCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            return cipher.iv + cipher.doFinal(plaintext)
        }

        override fun decrypt(payload: ByteArray): ByteArray {
            if (payload.size <= IV_SIZE) {
                throw IOException("cookie blob is truncated")
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(TAG_BITS, payload, 0, IV_SIZE),
            )
            return cipher.doFinal(payload, IV_SIZE, payload.size - IV_SIZE)
        }

        @Synchronized
        private fun secretKey(): SecretKey {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            val existing = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
            if (existing != null) {
                return existing.secretKey
            }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_BITS)
                    .build(),
            )
            return generator.generateKey()
        }

        companion object {
            const val DEFAULT_KEY_ALIAS = "multiverse-cookies"

            private const val KEYSTORE = "AndroidKeyStore"
            private const val TRANSFORMATION = "AES/GCM/NoPadding"
            private const val KEY_BITS = 256
            private const val IV_SIZE = 12
            private const val TAG_BITS = 128
        }
    }
