package ru.tinyops.android.multiverse.core.database.cookies

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.tinyops.android.multiverse.core.database.dao.CookieDao
import ru.tinyops.android.multiverse.core.database.entity.CookieEntity
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.CookieStatus
import ru.tinyops.android.multiverse.core.domain.CookieStore
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores Netscape cookies encrypted in Room and writes temporary plain-text copies for
 * external extractors.
 */
@Singleton
class CookieManager
    @Inject
    constructor(
        private val dao: CookieDao,
        private val crypto: CookieCrypto,
        @ApplicationContext private val context: Context,
    ) : CookieStore,
        CookieMaterializer {
        private val fileMutex = Mutex()

        override suspend fun save(
            platform: Platform,
            data: ByteArray,
        ) {
            validate(platform, data)
            dao.upsert(
                CookieEntity(
                    platform = platform.key,
                    encryptedData = crypto.encrypt(data),
                    updatedAt = Instant.now().toEpochMilli(),
                ),
            )
            fileMutex.withLock {
                cookieFile(platform).delete()
            }
        }

        override suspend fun get(platform: Platform): ByteArray? {
            requireSupported(platform)
            return dao.get(platform.key)?.let { crypto.decrypt(it.encryptedData) }
        }

        override suspend fun delete(platform: Platform) {
            requireSupported(platform)
            dao.delete(platform.key)
            fileMutex.withLock {
                cookieFile(platform).delete()
            }
        }

        override suspend fun storedPlatforms(): List<Platform> =
            dao.platforms()
                .map(Platform::fromKey)
                .filter { it in SUPPORTED_PLATFORMS }

        override suspend fun status(platform: Platform): CookieStatus? {
            val entity = dao.get(platform.key) ?: return null
            return CookieStatus(
                updatedAt = Instant.ofEpochMilli(entity.updatedAt),
                expired = NetscapeCookies.isExpired(crypto.decrypt(entity.encryptedData), platform),
            )
        }

        override suspend fun materialize(platform: Platform): File? =
            fileMutex.withLock {
                val data = get(platform) ?: return@withLock null
                writeCookieFile(platform, data)
            }

        override suspend fun clear() {
            fileMutex.withLock {
                cookieDirectory(create = false).listFiles()?.forEach { it.delete() }
            }
        }

        /** Throws [InvalidCookieDataException] when [data] is not a Netscape cookie file. */
        fun validate(
            platform: Platform,
            data: ByteArray,
        ) {
            requireSupported(platform)
            if (!NetscapeCookies.looksLikeNetscape(data)) {
                throw InvalidCookieDataException(
                    "cookies are not in Netscape format: expected a tab-separated cookie line " +
                        "or the Netscape header",
                )
            }
        }

        private fun requireSupported(platform: Platform) {
            if (platform !in SUPPORTED_PLATFORMS) {
                throw UnsupportedCookiePlatformException(platform)
            }
        }

        private fun writeCookieFile(
            platform: Platform,
            data: ByteArray,
        ): File {
            val directory = cookieDirectory(create = true)
            val file = File(directory, "${platform.key}.txt")
            val temporary = File(directory, "${platform.key}.txt.tmp")
            temporary.writeBytes(data)
            restrictToOwner(temporary)
            if (!temporary.renameTo(file)) {
                temporary.delete()
                throw IOException("cannot move cookie file into place")
            }
            return file
        }

        private fun cookieFile(platform: Platform): File = File(cookieDirectory(create = false), "${platform.key}.txt")

        private fun cookieDirectory(create: Boolean): File {
            val directory = File(context.noBackupFilesDir, COOKIE_DIRECTORY)
            if (create && !directory.exists() && !directory.mkdirs()) {
                throw IOException("cannot create cookie directory")
            }
            return directory
        }

        private fun restrictToOwner(file: File) {
            try {
                Os.chmod(file.absolutePath, OWNER_READ_WRITE)
            } catch (error: ErrnoException) {
                throw IOException("cannot restrict cookie file permissions", error)
            }
        }

        companion object {
            val SUPPORTED_PLATFORMS: Set<Platform> =
                setOf(Platform.YOUTUBE, Platform.INSTAGRAM, Platform.THREADS, Platform.REDDIT)

            private const val COOKIE_DIRECTORY = "cookies"

            /** 0600: owner read and write only. */
            private const val OWNER_READ_WRITE = 0b110_000_000
        }
    }
