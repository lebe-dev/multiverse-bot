package ru.tinyops.android.multiverse.feature.downloader.savevids

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Downloads YouTube videos through the vidssave.com API. */
class SaveVidsDownloader(
    private val client: OkHttpClient = defaultSaveVidsClient(),
    private val maxSize: Long = 0,
    apiUrl: String = SaveVidsClient.API_URL,
    private val tempDirectoryFactory: () -> File = ::createTempDirectory,
) : Downloader {
    private val api = SaveVidsClient(client, apiUrl.ifBlank { SaveVidsClient.API_URL })

    override fun supports(platform: Platform): Boolean = platform == Platform.YOUTUBE

    override suspend fun download(url: String): MediaResult =
        withContext(Dispatchers.IO) {
            try {
                val result = api.fetchVideo(url, maxSize)
                val tempDir = tempDirectoryFactory()
                val file = File(tempDir, "video.mp4")
                val size = downloadFile(result.downloadUrl, file)
                MediaResult(
                    items =
                        listOf(
                            MediaItem(
                                type = MediaType.VIDEO,
                                filePath = file.path,
                                size = size,
                                url = result.downloadUrl,
                            ),
                        ),
                    title = result.title,
                    platform = Platform.YOUTUBE,
                    url = url,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: DownloadError) {
                throw error
            } catch (error: Exception) {
                throw DownloadError.DownloadFailed("savevids: ${error.message}", error)
            }
        }

    @Suppress("ThrowsCount")
    private fun downloadFile(
        downloadUrl: String,
        file: File,
    ): Long {
        val request = Request.Builder().url(downloadUrl).build()
        client.newCall(request).execute().use { response ->
            if (response.code != 200) {
                throw DownloadError.DownloadFailed("savevids: download failed with status ${response.code}")
            }
            val size =
                try {
                    file.outputStream().use { output -> response.body.byteStream().copyTo(output) }
                } catch (error: IOException) {
                    file.delete()
                    throw error
                }
            if (size == 0L) {
                file.delete()
                throw DownloadError.DownloadFailed("savevids: empty response body")
            }
            return size
        }
    }

    companion object {
        private fun createTempDirectory(): File = Files.createTempDirectory("multiverse-savevids-").toFile()
    }
}
