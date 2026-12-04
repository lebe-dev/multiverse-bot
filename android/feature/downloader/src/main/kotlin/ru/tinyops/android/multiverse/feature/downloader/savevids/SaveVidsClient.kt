package ru.tinyops.android.multiverse.feature.downloader.savevids

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.tinyops.android.multiverse.core.domain.DownloadError
import java.util.concurrent.TimeUnit

internal data class SaveVidsResource(
    val type: String,
    val format: String,
    val quality: String,
    val downloadUrl: String,
    val size: Long,
)

internal data class SaveVidsResult(
    val title: String,
    val downloadUrl: String,
)

/** Client for the vidssave.com media parse API. */
internal class SaveVidsClient(
    private val client: OkHttpClient,
    private val apiUrl: String,
) {
    @Suppress("ThrowsCount")
    fun fetchVideo(
        videoUrl: String,
        maxSize: Long,
    ): SaveVidsResult {
        val form =
            FormBody.Builder()
                .add("auth", AUTH)
                .add("domain", DOMAIN)
                .add("origin", ORIGIN)
                .add("link", videoUrl)
                .build()
        val request =
            Request.Builder()
                .url(apiUrl)
                .post(form)
                .header("Accept", "*/*")
                .header("Referer", "https://vidssave.com/")
                .build()

        client.newCall(request).execute().use { response ->
            if (response.code != 200) {
                throw DownloadError.DownloadFailed("vidssave returned status ${response.code}")
            }
            val body = response.body.string()
            val root =
                try {
                    Json.parseToJsonElement(body).jsonObject
                } catch (error: Exception) {
                    throw DownloadError.DownloadFailed("savevids: parse response", error)
                }
            val status = root["status"]?.jsonPrimitive?.intOrNull ?: 0
            if (status != 1) {
                throw DownloadError.DownloadFailed("vidssave status: $status")
            }
            val data =
                root["data"] as? JsonObject
                    ?: throw DownloadError.DownloadFailed("vidssave returned no data")
            val title = data["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val resources =
                (data["resources"] as? JsonArray)
                    .orEmpty()
                    .mapNotNull { it as? JsonObject }
                    .map { it.toResource() }
            return SaveVidsResult(title, SaveVidsPicker.pickBestVideo(resources, maxSize))
        }
    }

    private fun JsonObject.toResource(): SaveVidsResource =
        SaveVidsResource(
            type = string("type"),
            format = string("format"),
            quality = string("quality"),
            downloadUrl = string("download_url"),
            size = this["size"]?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0L,
        )

    private fun JsonObject.string(name: String): String = this[name]?.jsonPrimitive?.contentOrNull.orEmpty()

    companion object {
        const val API_URL: String = "https://api.vidssave.com/api/contentsite_api/media/parse"

        private const val AUTH = "20250901majwlqo"
        private const val DOMAIN = "api-ak.vidssave.com"
        private const val ORIGIN = "cache"
    }
}

/** Selects the best video rendition, preferring the largest that fits the size cap. */
internal object SaveVidsPicker {
    fun pickBestVideo(
        resources: List<SaveVidsResource>,
        maxSize: Long,
    ): String {
        val videos = resources.filter { it.type == "video" && it.downloadUrl.isNotEmpty() }
        if (videos.isEmpty()) {
            throw DownloadError.DownloadFailed("savevids: no video resources found")
        }
        val sorted = videos.sortedByDescending { it.size }
        if (maxSize <= 0) {
            return sorted.first().downloadUrl
        }
        return sorted.firstOrNull { it.size <= maxSize }?.downloadUrl ?: sorted.last().downloadUrl
    }
}

internal fun defaultSaveVidsClient(): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
