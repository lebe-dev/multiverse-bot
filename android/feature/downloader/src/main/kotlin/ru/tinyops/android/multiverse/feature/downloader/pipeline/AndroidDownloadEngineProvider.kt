package ru.tinyops.android.multiverse.feature.downloader.pipeline

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import ru.tinyops.android.multiverse.core.domain.PlatformDetector
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpEngines
import ru.tinyops.android.multiverse.core.usecase.download.DownloadBackendKind
import ru.tinyops.android.multiverse.core.usecase.download.DownloadBackendPlanner
import ru.tinyops.android.multiverse.core.usecase.download.DownloadBackends
import ru.tinyops.android.multiverse.core.usecase.download.DownloadEngineProvider
import ru.tinyops.android.multiverse.core.usecase.download.platformGate
import ru.tinyops.android.multiverse.feature.downloader.cobalt.CobaltDownloader
import ru.tinyops.android.multiverse.feature.downloader.composite.CompositeDownloader
import ru.tinyops.android.multiverse.feature.downloader.detector.RegexPlatformDetector
import ru.tinyops.android.multiverse.feature.downloader.giphy.GiphyDownloader
import ru.tinyops.android.multiverse.feature.downloader.lovethreads.LoveThreadsDownloader
import ru.tinyops.android.multiverse.feature.downloader.reddit.RedditDownloader
import ru.tinyops.android.multiverse.feature.downloader.savevids.SaveVidsDownloader
import ru.tinyops.android.multiverse.feature.downloader.threads.ThreadsDirectDownloader
import ru.tinyops.android.multiverse.feature.downloader.threadsandroid.ThreadsAndroidDownloader
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrl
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

        private val apiEngine: HttpEngine by lazy { HttpEngines.okHttp() }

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

            val backends =
                DownloadBackendPlanner.plan(settings).map { kind ->
                    create(kind, settings, scratchDirectory, ytDlp)
                }

            return DownloadBackends(
                downloader = CompositeDownloader(detector, backends),
                qualityDownloader = ytDlp,
                cancel = ytDlp::cancel,
            )
        }

        private fun create(
            kind: DownloadBackendKind,
            settings: AppSettings,
            scratch: File,
            ytDlp: JobYtDlpDownloader,
        ): Downloader =
            when (kind) {
                DownloadBackendKind.LOVETHREADS -> LoveThreadsDownloader(threadsEngine, directory(scratch, "threads"))
                DownloadBackendKind.THREADS_ANDROID ->
                    ThreadsAndroidDownloader(
                        cookieMaterializer = cookieMaterializer,
                        engine = apiEngine,
                        workDir = directory(scratch, "threads-android"),
                    )
                DownloadBackendKind.THREADS_DIRECT ->
                    ThreadsDirectDownloader(threadsEngine, directory(scratch, "threads-direct"))
                DownloadBackendKind.GIPHY ->
                    GiphyDownloader(tempDirectoryFactory = { directory(scratch, "giphy") })
                DownloadBackendKind.REDDIT ->
                    RedditDownloader(
                        cookieMaterializer = cookieMaterializer,
                        mediaProcessor = mediaProcessor,
                        userAgent = settings.browserUserAgent,
                        tempDirectoryFactory = { directory(scratch, "reddit") },
                    )
                DownloadBackendKind.SAVEVIDS ->
                    SaveVidsDownloader(tempDirectoryFactory = { directory(scratch, "savevids") })
                DownloadBackendKind.YTDLP -> ytDlp
                DownloadBackendKind.COBALT ->
                    CobaltDownloader(
                        apiUrl = settings.cobaltApiUrl,
                        tempDirectoryFactory = { directory(scratch, "cobalt") },
                    )
            }

        private fun directory(
            root: File,
            name: String,
        ): File = File(root, name).apply { mkdirs() }
    }
