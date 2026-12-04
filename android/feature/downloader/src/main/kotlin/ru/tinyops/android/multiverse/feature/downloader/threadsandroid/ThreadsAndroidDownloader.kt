package ru.tinyops.android.multiverse.feature.downloader.threadsandroid

import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.feature.downloader.composite.MediaDownloader
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import java.io.File

/**
 * Downloads Threads videos through the private API of the Threads Android app.
 *
 * The engine should be OkHttp here: the API does not need a Chrome TLS
 * fingerprint and rejects web cookies, so requests go out with the Android app
 * User-Agent and a Bearer token built from the materialized session cookies.
 * Without a session the downloader reports [ru.tinyops.android.multiverse.core.domain.DownloadError.NotImplemented]
 * so the composite downloader falls back to the direct scraper.
 */
class ThreadsAndroidDownloader(
    cookieMaterializer: CookieMaterializer,
    engine: HttpEngine,
    private val workDir: File,
    private val canonicalizer: ThreadsUrlCanonicalizer = ThreadsUrlCanonicalizer(),
    baseUrl: String = ThreadsAndroidApi.DEFAULT_BASE_URL,
    graphQlDocId: String = ThreadsAndroidApi.RESOLVE_SHARE_DOC_ID,
) : MediaDownloader {
    private val client =
        ThreadsAndroidClient(
            engine = engine,
            sessions = ThreadsSessionLoader(cookieMaterializer),
            baseUrl = baseUrl.trimEnd('/'),
            graphQlDocId = graphQlDocId,
        )

    override fun supports(platform: Platform): Boolean = platform == Platform.THREADS

    override suspend fun download(url: String): MediaResult = downloadMedia(url)

    override suspend fun downloadMedia(url: String): MediaResult {
        val mediaId = client.resolveMediaId(url, canonicalizer)
        val post = client.fetchPost(mediaId)
        val videos = ThreadsAndroidMedia.videosFromPost(post)
        val items =
            videos.mapIndexed { index, video ->
                val target = File(workDir, "threads-android-$index.mp4")
                val size = client.downloadVideo(video.url, target)
                MediaItem(
                    type = MediaType.VIDEO,
                    filePath = target.absolutePath,
                    size = size,
                    url = video.url,
                    mimeType = "video/mp4",
                )
            }
        return MediaResult(
            items = items,
            title = videos.first().caption,
            description = videos.first().caption,
            platform = Platform.THREADS,
            url = url,
        )
    }
}
