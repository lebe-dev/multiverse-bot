package ru.tinyops.android.multiverse.feature.updater.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate
import ru.tinyops.android.multiverse.feature.updater.DownloadStatus
import ru.tinyops.android.multiverse.feature.updater.ReleaseAsset
import ru.tinyops.android.multiverse.feature.updater.UpdateError
import ru.tinyops.android.multiverse.feature.updater.di.UpdaterCacheDir
import ru.tinyops.android.multiverse.feature.updater.di.UpdaterHttpClient
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import javax.inject.Inject

/** Downloads an update APK and verifies it against the published checksums. */
fun interface UpdateArtifactDownloader {
    fun download(update: AvailableUpdate): Flow<DownloadStatus>
}

/**
 * Streams the APK and its checksum file into the update cache.
 *
 * A checksum mismatch or a missing entry deletes the partial file and fails the flow.
 */
class HttpUpdateDownloader(
    private val updatesDir: File,
    private val httpClient: OkHttpClient,
) : UpdateArtifactDownloader {
    @Inject
    constructor(
        @UpdaterHttpClient httpClient: OkHttpClient,
        @UpdaterCacheDir updatesDir: File,
    ) : this(updatesDir, httpClient)

    override fun download(update: AvailableUpdate): Flow<DownloadStatus> =
        flow {
            val apkFile = File(updatesDir, update.apk.name)
            try {
                updatesDir.mkdirs()
                val expected = readChecksums(update.checksums, update.apk.name)
                downloadAsset(update.apk, apkFile)
                emit(DownloadStatus.Verifying)
                val actual = Sha256.of(apkFile)
                if (!actual.equals(expected, ignoreCase = true)) {
                    apkFile.delete()
                    emit(DownloadStatus.Failed(UpdateError.ChecksumMismatch(update.apk.name).message.orEmpty()))
                    return@flow
                }
                emit(DownloadStatus.Verified(apkFile))
            } catch (error: CancellationException) {
                apkFile.delete()
                throw error
            } catch (error: UpdateError) {
                apkFile.delete()
                emit(DownloadStatus.Failed(error.message.orEmpty(), error))
            } catch (error: IOException) {
                apkFile.delete()
                emit(DownloadStatus.Failed("download failed", error))
            }
        }.flowOn(Dispatchers.IO)

    private suspend fun readChecksums(
        asset: ReleaseAsset,
        apkName: String,
    ): String {
        val text = fetchText(asset)
        val entries = parseChecksums(text)
        return entries[apkName] ?: throw UpdateError.MissingChecksum(apkName)
    }

    private suspend fun FlowCollector<DownloadStatus>.downloadAsset(
        asset: ReleaseAsset,
        target: File,
    ) {
        val request = Request.Builder().url(asset.url).get().build()
        httpClient.newCall(request).execute().use { response ->
            copyBody(response.bodyOrThrow(asset), asset, target)
        }
    }

    private suspend fun FlowCollector<DownloadStatus>.copyBody(
        body: ResponseBody,
        asset: ReleaseAsset,
        target: File,
    ) {
        val total = body.contentLength().takeIf { it > 0 } ?: asset.sizeBytes.takeIf { it > 0 }
        val downloaded =
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    copyStream(input, output, total)
                }
            }
        emit(DownloadStatus.Progress(downloaded, total))
    }

    private suspend fun FlowCollector<DownloadStatus>.copyStream(
        input: InputStream,
        output: OutputStream,
        total: Long?,
    ): Long {
        var downloaded = 0L
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            if (!currentCoroutineContext().isActive) {
                throw CancellationException("update download cancelled")
            }
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            downloaded += read
            emit(DownloadStatus.Progress(downloaded, total))
        }
        return downloaded
    }

    private fun fetchText(asset: ReleaseAsset): String {
        val request = Request.Builder().url(asset.url).get().build()
        return httpClient.newCall(request).execute().use { response ->
            val body = response.bodyOrThrow(asset)
            if (body.contentLength() > MAX_CHECKSUMS_BYTES) {
                throw UpdateError.InvalidResponse("checksum file is too large")
            }
            body.byteStream().use { readCappedUtf8(it, MAX_CHECKSUMS_BYTES) }
        }
    }

    private fun readCappedUtf8(
        input: InputStream,
        maxBytes: Long,
    ): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw UpdateError.InvalidResponse("checksum file is too large")
            }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun Response.bodyOrThrow(asset: ReleaseAsset): ResponseBody {
        if (!isSuccessful) {
            throw UpdateError.DownloadFailed("HTTP $code for ${asset.name}")
        }
        return body ?: throw UpdateError.DownloadFailed("empty body for ${asset.name}")
    }

    internal fun parseChecksums(text: String): Map<String, String> =
        text.lineSequence()
            .mapNotNull { line -> parseChecksumLine(line) }
            .toMap()

    private fun parseChecksumLine(line: String): Pair<String, String>? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
            return null
        }
        val parts = trimmed.split(WHITESPACE, limit = 2)
        if (parts.size != 2) {
            return null
        }
        val hash = parts[0]
        if (!HASH_PATTERN.matches(hash)) {
            return null
        }
        val name = parts[1].trim().removePrefix("*").substringAfterLast('/')
        if (name.isEmpty()) {
            return null
        }
        return name to hash.lowercase()
    }

    private companion object {
        const val MAX_CHECKSUMS_BYTES = 1L * 1024 * 1024
        val WHITESPACE = Regex("\\s+")
        val HASH_PATTERN = Regex("[0-9a-fA-F]{64}")
    }
}

/** Computes the SHA-256 digest of a file. */
object Sha256 {
    fun of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) {
                    break
                }
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }
}
