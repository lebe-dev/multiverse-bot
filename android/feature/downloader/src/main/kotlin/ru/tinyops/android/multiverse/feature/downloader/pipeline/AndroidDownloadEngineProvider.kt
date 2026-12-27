package ru.tinyops.android.multiverse.feature.downloader.pipeline

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpEngines
import ru.tinyops.android.multiverse.core.usecase.download.DownloadBackendKind
import ru.tinyops.android.multiverse.core.usecase.download.DownloadBackendPlanner
import ru.tinyops.android.multiverse.core.usecase.download.DownloadBackends
import ru.tinyops.android.multiverse.core.usecase.download.DownloadEngineProvider
import ru.tinyops.android.multiverse.core.usecase.download.platformGate
import ru.tinyops.android.multiverse.feature.downloader.composite.CompositeDownloader
import ru.tinyops.android.multiverse.feature.downloader.detector.RegexPlatformDetector
import ru.tinyops.android.multiverse.feature.downloader.giphy.GiphyDownloader
import ru.tinyops.android.multiverse.feature.downloader.instagram.InstagramDownloader
import ru.tinyops.android.multiverse.feature.downloader.lovethreads.LoveThreadsDownloader
import ru.tinyops.android.multiverse.feature.downloader.reddit.RedditDownloader
import ru.tinyops.android.multiverse.feature.downloader.savevids.SaveVidsDownloader
import ru.tinyops.android.multiverse.feature.downloader.savevids.defaultSaveVidsClient
import ru.tinyops.android.multiverse.feature.downloader.threads.ThreadsDirectDownloader
import ru.tinyops.android.multiverse.feature.downloader.threadsandroid.ThreadsAndroidDownloader
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.EngineThreadsHttpTransport
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrl
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YoutubeDlInitializer
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YoutubeDlProcessRunner
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpDownloader
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Assembles the real downloader backends per job.
 *
 * The order comes from [DownloadBackendPlanner]; every backend writes into the job scratch
 * directory, so a failed backend never leaves files in a shared temporary directory.
 */
@Singleton
class AndroidDownloadEngineProvider
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val cookieMaterializer: CookieMaterializer,
        private val mediaProcessor: MediaProcessor,
        private val initializer: YoutubeDlInitializer,
    ) : DownloadEngineProvider {
        private val threadsEngine: HttpEngine by lazy {
            HttpEngines.create(context, ThreadsUrl.DEFAULT_USER_AGENT)
        }

        private val instagramEngine: HttpEngine by lazy {
            HttpEngines.create(context, AppSettings.DEFAULT_BROWSER_USER_AGENT)
        }

        private val apiEngine: HttpEngine by lazy { HttpEngines.okHttp() }
        private val giphyClient: OkHttpClient by lazy { GiphyDownloader.defaultClient() }
        private val redditApiClient: OkHttpClient by lazy { RedditDownloader.defaultApiClient() }
        private val redditCdnClient: OkHttpClient by lazy { RedditDownloader.defaultCdnClient() }
        private val saveVidsClient: OkHttpClient by lazy { defaultSaveVidsClient() }
        private val threadsCanonicalizer: ThreadsUrlCanonicalizer by lazy {
            ThreadsUrlCanonicalizer(EngineThreadsHttpTransport(threadsEngine))
        }

        override fun detector(settings: AppSettings): PlatformDetector = RegexPlatformDetector(platformGate(settings))

        override fun backends(
            settings: AppSettings,
            scratchDirectory: File,
            processId: String,
            onProgress: (Int) -> Unit,
        ): DownloadBackends {
            val detector = detector(settings)
            val ytDlp =
                JobYtDlpDownloader(
                    delegate =
                        YtDlpDownloader(
                            runner = YoutubeDlProcessRunner(initializer),
                            platformDetector = detector,
                            scratchDirectory = { directory(scratchDirectory, "ytdlp") },
                            cookieMaterializer = cookieMaterializer,
                        ),
                    processId = processId,
                    defaultQuality = settings.defaultQuality,
                    onProgress = onProgress,
                )

            lateinit var composite: CompositeDownloader
            val linkedDownloader: suspend (String) -> MediaResult = { linkedUrl ->
                if (detector.detect(linkedUrl) != Platform.INSTAGRAM) {
                    throw DownloadError.NoMedia("threads: post links to external media: $linkedUrl")
                }
                composite.download(linkedUrl, Platform.INSTAGRAM)
            }
            val backends =
                DownloadBackendPlanner.plan(settings).map { kind ->
                    create(kind, settings, scratchDirectory, ytDlp, linkedDownloader)
                }
            composite = CompositeDownloader(detector, backends)

            return DownloadBackends(
                downloader = composite,
                qualityDownloader = ytDlp,
                cancel = ytDlp::cancel,
            )
        }

        private fun create(
            kind: DownloadBackendKind,
            settings: AppSettings,
            scratch: File,
            ytDlp: JobYtDlpDownloader,
            linkedDownloader: suspend (String) -> MediaResult,
        ): Downloader =
            when (kind) {
                DownloadBackendKind.LOVETHREADS ->
                    LoveThreadsDownloader(
                        engine = threadsEngine,
                        workDir = directory(scratch, "threads"),
                        canonicalizer = threadsCanonicalizer,
                    )
                DownloadBackendKind.THREADS_ANDROID ->
                    ThreadsAndroidDownloader(
                        cookieMaterializer = cookieMaterializer,
                        engine = apiEngine,
                        workDir = directory(scratch, "threads-android"),
                        canonicalizer = threadsCanonicalizer,
                    )
                DownloadBackendKind.THREADS_DIRECT ->
                    ThreadsDirectDownloader(
                        engine = threadsEngine,
                        workDir = directory(scratch, "threads-direct"),
                        canonicalizer = threadsCanonicalizer,
                        linkedDownloader = linkedDownloader,
                    )
                DownloadBackendKind.GIPHY ->
                    GiphyDownloader(
                        client = giphyClient,
                        tempDirectoryFactory = { directory(scratch, "giphy") },
                    )
                DownloadBackendKind.REDDIT ->
                    RedditDownloader(
                        cookieMaterializer = cookieMaterializer,
                        mediaProcessor = mediaProcessor,
                        userAgent = settings.browserUserAgent,
                        apiClient = redditApiClient,
                        cdnClient = redditCdnClient,
                        tempDirectoryFactory = { directory(scratch, "reddit") },
                    )
                DownloadBackendKind.INSTAGRAM ->
                    InstagramDownloader(
                        engine = instagramEngine,
                        cookieMaterializer = cookieMaterializer,
                        workDir = directory(scratch, "instagram"),
                    )
                DownloadBackendKind.SAVEVIDS ->
                    SaveVidsDownloader(
                        client = saveVidsClient,
                        tempDirectoryFactory = { directory(scratch, "savevids") },
                    )
                DownloadBackendKind.YTDLP -> ytDlp
            }

        private fun directory(
            root: File,
            name: String,
        ): File = File(root, name).apply { mkdirs() }
    }
