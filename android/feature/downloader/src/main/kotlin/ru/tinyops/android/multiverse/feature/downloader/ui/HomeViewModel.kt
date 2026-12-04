package ru.tinyops.android.multiverse.feature.downloader.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.DownloadRequest
import ru.tinyops.android.multiverse.core.usecase.download.DownloadService
import ru.tinyops.android.multiverse.core.usecase.download.isReportable
import ru.tinyops.android.multiverse.feature.downloader.R
import ru.tinyops.android.multiverse.feature.downloader.detector.SharedLinkDetector
import ru.tinyops.android.multiverse.feature.downloader.downloadErrorText
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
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
        settings: SettingsRepository,
        private val detector: SharedLinkDetector,
        private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
    ) : ViewModel() {
        private val url = MutableStateFlow("")
        private val clipboardUrl = MutableStateFlow<String?>(null)
        private val message = MutableStateFlow<String?>(null)
        private val sheet = MutableStateFlow<FormatSheetState?>(null)

        private val platformFlow =
            url
                .debounce(DETECT_DEBOUNCE_MS)
                .mapLatest { value ->
                    if (value.isBlank()) Platform.UNKNOWN else detector.detect(value)
                }.stateIn(viewModelScope, SharingStarted.Eagerly, Platform.UNKNOWN)

        private val baseState =
            combine(
                url,
                platformFlow,
                clipboardUrl,
                jobs.observeAll(),
                settings.settings,
            ) { value, platform, clipboard, allJobs, appSettings ->
                HomeUiState(
                    url = value,
                    platform = platform,
                    clipboardUrl = clipboard,
                    defaultQuality = appSettings.defaultQuality,
                    activeJobs =
                        allJobs
                            .filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING }
                            .sortedBy { it.createdAt },
                    failedJobs = allJobs.filter { it.status == DownloadStatus.FAILED }.take(FAILED_LIMIT),
                    allJobs = allJobs,
                )
            }

        val uiState: StateFlow<HomeUiState> =
            combine(baseState, message, sheet) { base, currentMessage, currentSheet ->
                base.copy(message = currentMessage, sheet = currentSheet)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = HomeUiState(),
            )

        fun setUrl(value: String) {
            url.value = value.trim()
            message.value = null
        }

        fun paste() {
            viewModelScope.launch {
                val text = clipboardText() ?: return@launch
                val supported = detector.firstSupportedUrl(text)
                if (supported != null) {
                    url.value = supported
                } else {
                    message.value = context.getString(R.string.home_invalid_link)
                }
            }
        }

        fun refreshClipboard() {
            viewModelScope.launch {
                val text =
                    clipboardText() ?: run {
                        clipboardUrl.value = null
                        return@launch
                    }
                clipboardUrl.value = detector.firstSupportedUrl(text)
            }
        }

        fun useClipboard() {
            clipboardUrl.value?.let { url.value = it }
        }

        fun downloadDefault() {
            enqueue(url = url.value, mode = DownloadMode.VIDEO, quality = uiState.value.defaultQuality)
        }

        fun downloadAudio() {
            enqueue(url = url.value, mode = DownloadMode.AUDIO, quality = null)
        }

        fun inspectFormats() {
            val target = url.value
            if (target.isBlank()) return
            sheet.value = FormatSheetState(url = target, platform = uiState.value.platform, loading = true)
            viewModelScope.launch {
                try {
                    val summary = service.analyzeFormats(target)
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
            val target = sheet.value?.url ?: url.value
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
        }

        fun dismissSheet() {
            sheet.value = null
        }

        private fun enqueue(
            url: String,
            mode: DownloadMode,
            quality: Quality?,
            jobId: String? = null,
        ) {
            if (url.isBlank()) return
            viewModelScope.launch {
                try {
                    val request =
                        if (jobId == null) {
                            DownloadRequest(url = url, mode = mode, quality = quality)
                        } else {
                            DownloadRequest(url = url, mode = mode, quality = quality, jobId = jobId)
                        }
                    enqueuer.enqueue(request)
                    message.value = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (isReportable(error)) {
                        errorReporter.reportError(TAG, "failed to enqueue download", error)
                    } else {
                        errorReporter.reportWarning(TAG, "rejected download link", error)
                    }
                    message.value = downloadErrorText(context, error)
                }
            }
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
