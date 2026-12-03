package ru.tinyops.android.multiverse.feature.downloader.cobalt

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Media type and file extension derived from a cobalt response filename. */
internal fun mediaKindFromFilename(filename: String): Pair<MediaType, String> {
    val extension = extensionOf(filename)
    if (extension.isEmpty()) {
        return MediaType.VIDEO to ".mp4"
    }
    return if (extension in PHOTO_EXTENSIONS) {
        MediaType.PHOTO to extension
    } else {
        MediaType.VIDEO to extension
    }
}

private fun extensionOf(filename: String): String {
    val name = filename.substringAfterLast('/').substringAfterLast('.', "")
    return if (name.isEmpty() || name == filename) "" else ".${name.lowercase()}"
}

private val PHOTO_EXTENSIONS = setOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".heic")

/** Downloads Instagram, Twitter/X, and Reddit media through a cobalt API. */
class CobaltDownloader(
    apiUrl: String = AppSettings.DEFAULT_COBALT_API_URL,
    private val client: OkHttpClient = defaultClient(),
    private val tempDirectoryFactory: () -> File = ::createTempDirectory,
) : Downloader {
    private val apiUrl = apiUrl.ifBlank { AppSettings.DEFAULT_COBALT_API_URL }

    override fun supports(platform: Platform): Boolean = platform in SUPPORTED_PLATFORMS

    override suspend fun download(url: String): MediaResult =
        withContext(Dispatchers.IO) {
            try {
                val response = callApi(url)
                when (response.status) {
                    "picker" -> downloadPicker(url, response.picker)
                    "tunnel", "stream", "redirect" -> downloadSingle(url, response)
                    else -> throw DownloadError.DownloadFailed("cobalt: unexpected status ${response.status}")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: DownloadError) {
                throw error
            } catch (error: Exception) {
                throw DownloadError.DownloadFailed("cobalt: ${error.message}", error)
            }
        }

    private fun callApi(url: String): CobaltResponse {
        val payload = buildJsonObject { put("url", url) }.toString()
        val request =
            Request.Builder()
                .url(apiUrl)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")
                .build()

        client.newCall(request).execute().use { response ->
            val body =
                try {
                    Json.parseToJsonElement(response.body.string()).jsonObject
                } catch (error: Exception) {
                    throw DownloadError.DownloadFailed("cobalt: invalid response", error)
                }
            val status = body.string("status")
            if (status == "error") {
                val code = (body["error"] as? JsonObject)?.string("code") ?: "unknown"
                throw DownloadError.DownloadFailed("cobalt: $code")
            }
            return CobaltResponse(
                status = status,
                url = body.string("url"),
                filename = body.string("filename"),
                picker =
                    (body["picker"] as? JsonArray)
                        .orEmpty()
                        .mapNotNull { it as? JsonObject }
                        .map {
                            CobaltPickerItem(
                                type = it.string("type"),
                                url = it.string("url"),
                            )
                        },
            )
        }
    }

    private fun downloadSingle(
        sourceUrl: String,
        response: CobaltResponse,
    ): MediaResult {
        if (response.url.isEmpty()) {
            throw DownloadError.DownloadFailed("cobalt returned no URL (status: ${response.status})")
        }
        val (type, extension) = mediaKindFromFilename(response.filename)
        val tempDir = tempDirectoryFactory()
        val file = File(tempDir, "media$extension")
        downloadToPath(response.url, file)
        return MediaResult(
            items = listOf(MediaItem(type = type, filePath = file.path, size = file.length(), url = response.url)),
            url = sourceUrl,
        )
    }

    private fun downloadPicker(
        sourceUrl: String,
        items: List<CobaltPickerItem>,
    ): MediaResult {
        val tempDir = tempDirectoryFactory()
        val downloaded = mutableListOf<MediaItem>()
        for ((index, item) in items.take(MAX_PICKER_ITEMS).withIndex()) {
            val isPhoto = item.type == "photo"
            val extension = if (isPhoto) ".jpg" else ".mp4"
            val file = File(tempDir, "item_$index$extension")
            try {
                downloadToPath(item.url, file)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                continue
            }
            downloaded +=
                MediaItem(
                    type = if (isPhoto) MediaType.PHOTO else MediaType.VIDEO,
                    filePath = file.path,
                    size = file.length(),
                    url = item.url,
                )
        }
        if (downloaded.isEmpty()) {
            tempDir.deleteRecursively()
            throw DownloadError.DownloadFailed("cobalt: all picker items failed")
        }
        return MediaResult(items = downloaded, url = sourceUrl)
    }

    private fun downloadToPath(
        url: String,
        file: File,
    ) {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (response.code != 200) {
                throw DownloadError.DownloadFailed("cobalt: unexpected status ${response.code}")
            }
            try {
                file.outputStream().use { output -> response.body.byteStream().copyTo(output) }
            } catch (error: IOException) {
                file.delete()
                throw error
            }
        }
    }

    private data class CobaltPickerItem(
        val type: String,
        val url: String,
    )

    private data class CobaltResponse(
        val status: String,
        val url: String,
        val filename: String,
        val picker: List<CobaltPickerItem>,
    )

    companion object {
        private const val MAX_PICKER_ITEMS = 20
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val SUPPORTED_PLATFORMS = setOf(Platform.INSTAGRAM, Platform.TWITTER, Platform.REDDIT)

        private fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .callTimeout(60, TimeUnit.SECONDS)
                .build()

        private fun createTempDirectory(): File = Files.createTempDirectory("multiverse-cobalt-").toFile()
    }
}

private fun JsonObject.string(name: String): String = this[name]?.jsonPrimitive?.contentOrNull.orEmpty()
