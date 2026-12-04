package ru.tinyops.android.multiverse.feature.downloader.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.CookieStore
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.DownloadRequest
import ru.tinyops.android.multiverse.core.usecase.download.DownloadService
import ru.tinyops.android.multiverse.core.usecase.download.isReportable
import ru.tinyops.android.multiverse.feature.downloader.R
import ru.tinyops.android.multiverse.feature.downloader.detector.SharedLinkDetector
import ru.tinyops.android.multiverse.feature.downloader.downloadErrorText
import ru.tinyops.android.multiverse.feature.downloader.reddit.RedditUrl
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import java.net.URI
import javax.inject.Inject

/** State holder of the Home screen: URL entry, live detection, queue, and format picker. */
@OptIn(FlowPreview::class)
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val service: DownloadService,
        private val enqueuer: DownloadEnqueuer,
        private val jobs: DownloadJobStore,
        private val library: MediaLibraryStore,
        settings: SettingsRepository,
        private val detector: SharedLinkDetector,
        private val cookies: CookieStore,
        private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
    ) : ViewModel() {
        private val url = MutableStateFlow("")
        private val clipboardUrl = MutableStateFlow<String?>(null)
        private val message = MutableStateFlow<String?>(null)
        private val messageAction = MutableStateFlow<HomeMessageAction?>(null)
        private val sheet = MutableStateFlow<FormatSheetState?>(null)
        private var formatJob: Job? = null
        private var promptedRedditUrl: String? = null

        private data class LinkDetection(
            val input: String = "",
            val platform: Platform = Platform.UNKNOWN,
            val unsupported: Boolean = false,
        )

        private val detectionFlow =
            combine(
                url.debounce(DETECT_DEBOUNCE_MS),
                settings.settings,
            ) { value, _ -> value }
                .mapLatest { value ->
                    val target = UrlInput.normalize(value)
                    if (target.isBlank() || !UrlInput.looksLikeUrl(target)) {
                        LinkDetection(input = value)
                    } else {
                        val platform = detector.detect(target)
                        LinkDetection(
                            input = value,
                            platform = platform,
                            unsupported = platform == Platform.UNKNOWN,
                        )
                    }
                }.stateIn(viewModelScope, SharingStarted.Eagerly, LinkDetection())

        private val queueState =
            combine(
                jobs.observeAll(),
                library.observeAll().map { items -> items.mapTo(HashSet()) { it.sourceUrl } },
            ) { allJobs, libraryUrls -> allJobs to libraryUrls }

        private val baseState =
            combine(
                url,
                detectionFlow,
                clipboardUrl,
                queueState,
                settings.settings,
            ) { value, detection, clipboard, (allJobs, libraryUrls), appSettings ->
                val current = detection.input == value
                HomeUiState(
                    url = value,
                    platform = detection.platform.takeIf { current } ?: Platform.UNKNOWN,
                    unsupported = current && detection.unsupported,
                    clipboardUrl = clipboard,
                    defaultQuality = appSettings.defaultQuality,
                    activeJobs =
                        allJobs
                            .filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING }
                            .sortedBy { it.createdAt },
                    failedJobs = allJobs.filter { it.status == DownloadStatus.FAILED }.take(FAILED_LIMIT),
                    recentJobs = recentDownloads(allJobs),
                    libraryUrls = libraryUrls,
                    allJobs = allJobs,
                )
            }

        val uiState: StateFlow<HomeUiState> =
            combine(baseState, message, messageAction, sheet) { base, currentMessage, currentAction, currentSheet ->
                base.copy(message = currentMessage, messageAction = currentAction, sheet = currentSheet)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = HomeUiState(),
            )

        init {
            viewModelScope.launch {
                detectionFlow.collect { detection ->
                    if (detection.platform != Platform.REDDIT) {
                        promptedRedditUrl = null
                        return@collect
                    }
                    if (detection.input == promptedRedditUrl) return@collect
                    val target = UrlInput.normalize(detection.input)
                    if (target.isBlank()) return@collect
                    val hint = redditCookieHint(target) ?: return@collect
                    promptedRedditUrl = detection.input
                    showRedditCookiePrompt(hint)
                }
            }
        }

        fun setUrl(value: String) {
            url.value = UrlInput.sanitizeInput(value)
            dismissMessage()
        }

        fun paste() {
            viewModelScope.launch {
                val text = clipboardText() ?: return@launch
                val candidate = UrlInput.extract(text)
                if (candidate != null) {
                    setUrl(UrlInput.normalize(candidate))
                } else {
                    showMessage(context.getString(R.string.home_invalid_link))
                }
            }
        }

        fun refreshClipboard() {
            viewModelScope.launch {
                val candidate =
                    clipboardText()?.let(UrlInput::extract) ?: run {
                        clipboardUrl.value = null
                        return@launch
                    }
                val normalized = UrlInput.normalize(candidate)
                clipboardUrl.value = normalized.takeIf { detector.detect(it) != Platform.UNKNOWN }
            }
        }

        fun useClipboard() {
            clipboardUrl.value?.let { setUrl(it) }
        }

        fun downloadDefault() {
            enqueue(url = url.value, mode = DownloadMode.VIDEO, quality = uiState.value.defaultQuality)
        }

        fun downloadAudio() {
            val target = UrlInput.normalize(sheet.value?.url ?: url.value)
            formatJob?.cancel()
            sheet.value = null
            enqueue(url = target, mode = DownloadMode.AUDIO, quality = null)
        }

        fun inspectFormats() {
            val target = UrlInput.normalize(url.value)
            if (target.isBlank()) return
            formatJob?.cancel()
            sheet.value = FormatSheetState(url = target, platform = uiState.value.platform, loading = true)
            formatJob =
                viewModelScope.launch {
                    try {
                        val summary = service.analyzeFormats(target)
                        if (sheet.value?.url != target) return@launch
                        sheet.value =
                            FormatSheetState(
                                url = target,
                                platform = uiState.value.platform,
                                title = summary.title,
                                durationSeconds = summary.durationSeconds,
                                entries = summary.resolutions,
                            )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        // DownloadService.analyzeFormats already reports reportable errors to Sentry.
                        errorReporter.reportWarning(TAG, "format analysis failed for $target", error)
                        if (sheet.value?.url != target) return@launch
                        sheet.value =
                            FormatSheetState(
                                url = target,
                                platform = uiState.value.platform,
                                error = context.getString(R.string.home_formats_failed),
                            )
                    }
                }
        }

        fun downloadFormat(height: Int) {
            val quality = qualityForHeight(height)
            val target = UrlInput.normalize(sheet.value?.url ?: url.value)
            formatJob?.cancel()
            sheet.value = null
            enqueue(url = target, mode = DownloadMode.VIDEO, quality = quality)
        }

        fun cancel(job: DownloadJob) {
            enqueuer.cancel(job.id)
            launchJobAction("cancel job ${job.id}") {
                jobs.save(job.copy(status = DownloadStatus.CANCELLED))
            }
        }

        fun retry(job: DownloadJob) {
            enqueue(
                url = job.sourceUrl,
                mode = job.mode,
                quality = job.quality,
                jobId = job.id,
            )
        }

        fun dismiss(job: DownloadJob) {
            launchJobAction("dismiss job ${job.id}") {
                jobs.delete(job.id)
            }
        }

        fun clearHistory() {
            launchJobAction("clear download history") {
                jobs.deleteCompleted()
                showMessage(context.getString(R.string.home_history_cleared))
            }
        }

        fun copyLink(job: DownloadJob) {
            try {
                val manager = context.getSystemService(ClipboardManager::class.java) ?: return
                manager.setPrimaryClip(
                    ClipData.newPlainText(context.getString(R.string.home_link_label), job.sourceUrl),
                )
                showMessage(context.getString(R.string.home_link_copied))
            } catch (error: Exception) {
                errorReporter.reportWarning(TAG, "failed to copy link for ${job.id}", error)
            }
        }

        private fun launchJobAction(
            description: String,
            block: suspend () -> Unit,
        ) {
            viewModelScope.launch {
                try {
                    block()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to $description", error)
                }
            }
        }

        fun dismissMessage() {
            message.value = null
            messageAction.value = null
        }

        fun dismissSheet() {
            formatJob?.cancel()
            sheet.value = null
        }

        private fun showMessage(
            text: String,
            action: HomeMessageAction? = null,
        ) {
            message.value = text
            messageAction.value = action
        }

        private fun enqueue(
            url: String,
            mode: DownloadMode,
            quality: Quality?,
            jobId: String? = null,
        ) {
            val target = UrlInput.normalize(url)
            if (target.isBlank()) return
            viewModelScope.launch {
                val cookieHint = redditCookieHint(target)
                if (cookieHint != null) {
                    showRedditCookiePrompt(cookieHint)
                }
                try {
                    val request =
                        if (jobId == null) {
                            DownloadRequest(url = target, mode = mode, quality = quality)
                        } else {
                            DownloadRequest(url = target, mode = mode, quality = quality, jobId = jobId)
                        }
                    enqueuer.enqueue(request)
                    if (cookieHint == null) {
                        dismissMessage()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (isReportable(error)) {
                        errorReporter.reportError(TAG, "failed to enqueue download", error)
                    } else {
                        errorReporter.reportWarning(TAG, "rejected download link", error)
                    }
                    showMessage(
                        text = downloadErrorText(context, error),
                        action =
                            if (cookieHint != null) {
                                HomeMessageAction.OpenCookieSettings(Platform.REDDIT)
                            } else {
                                null
                            },
                    )
                }
            }
        }

        private fun showRedditCookiePrompt(text: String) {
            showMessage(
                text = text,
                action = HomeMessageAction.OpenCookieSettings(Platform.REDDIT),
            )
        }

        /** Hint text when a Reddit post cannot use the stored cookies, or null when it can. */
        private suspend fun redditCookieHint(target: String): String? {
            if (detector.detect(target) != Platform.REDDIT) return null
            val uri = runCatching { URI(target) }.getOrNull() ?: return null
            if (RedditUrl.isDirectMediaHost(uri)) return null
            val status = cookies.status(Platform.REDDIT)
            if (status == null) return context.getString(R.string.home_reddit_cookies_needed)
            if (!status.expired) return null
            return context.getString(R.string.home_reddit_cookies_expired)
        }

        private fun clipboardText(): String? =
            try {
                val manager = context.getSystemService(ClipboardManager::class.java)
                val clip = manager?.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0).coerceToText(context)?.toString()
                } else {
                    null
                }
            } catch (error: Exception) {
                errorReporter.reportWarning(TAG, "failed to read clipboard", error)
                null
            }

        private companion object {
            const val TAG = "HomeViewModel"
            const val DETECT_DEBOUNCE_MS = 200L
            const val FAILED_LIMIT = 5
        }
    }
