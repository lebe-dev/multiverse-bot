package ru.tinyops.android.multiverse.feature.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.CookieStore
import ru.tinyops.android.multiverse.core.domain.DiagnosticLogEntry
import ru.tinyops.android.multiverse.core.domain.DiagnosticLogStore
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.ImportResult
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import ru.tinyops.android.multiverse.core.domain.ThreadsEngine
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine
import ru.tinyops.android.multiverse.core.domain.YtDlpChannel
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import ru.tinyops.android.multiverse.feature.settings.backup.BackupDocumentManager
import ru.tinyops.android.multiverse.feature.updater.ytdlp.YtDlpRuntimeUpdater
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduler
import javax.inject.Inject

/** State holder of the Settings screen. */
@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val cookieStore: CookieStore,
        private val library: MediaLibraryStore,
        private val retention: RetentionService,
        private val backup: BackupDocumentManager,
        private val watcherScheduler: WatcherScheduler,
        private val ytdlp: YtDlpRuntimeUpdater,
        private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
        private val diagnosticLogStore: DiagnosticLogStore = DiagnosticLogStore.EMPTY,
    ) : ViewModel() {
        private data class Extras(
            val cookies: List<CookiePlatformStatus> = defaultCookieStatuses(),
            val ytdlpVersion: String? = null,
            val ytdlpBusy: Boolean = false,
            val busy: Boolean = false,
            val importResult: ImportResult? = null,
            val message: SettingsMessage? = null,
            val recentLogs: List<DiagnosticLogEntry> = emptyList(),
        )

        private val extras = MutableStateFlow(Extras())
        private val updateMutex = Mutex()

        val uiState: StateFlow<SettingsUiState> =
            combine(
                settingsRepository.settings,
                library.observeAll().map { items -> items.sumOf { it.sizeBytes } },
                extras,
            ) { settings, usedBytes, extra ->
                SettingsUiState(
                    settings = settings,
                    cookies = extra.cookies,
                    usedBytes = usedBytes,
                    ytdlpVersion = extra.ytdlpVersion,
                    ytdlpBusy = extra.ytdlpBusy,
                    busy = extra.busy,
                    importResult = extra.importResult,
                    message = extra.message,
                    recentLogs = extra.recentLogs,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = SettingsUiState(),
            )

        init {
            refreshCookies()
            refreshYtdlpVersion()
            refreshRecentLogs()
        }

        fun refreshRecentLogs() {
            extras.update { it.copy(recentLogs = diagnosticLogStore.recentEntries()) }
        }

        fun dismissMessage() {
            extras.update { it.copy(message = null) }
        }

        fun dismissImportResult() {
            extras.update { it.copy(importResult = null) }
        }

        fun setDefaultQuality(value: Quality) = mutate { it.copy(defaultQuality = value) }

        fun setThemeMode(value: ThemeMode) = mutate { it.copy(themeMode = value) }

        fun setPlayerMode(value: PlayerMode) = mutate { it.copy(playerMode = value) }

        fun setResumePlaybackMinDuration(milliseconds: Long) =
            mutate { it.copy(resumePlaybackMinDurationMs = milliseconds) }

        fun setIncludeCaption(value: Boolean) = mutate { it.copy(includeCaptionOnShare = value) }

        fun setWifiOnly(value: Boolean) = mutate(resyncWatchers = true) { it.copy(wifiOnlyBackground = value) }

        fun setYoutubeEngine(value: YouTubeEngine) = mutate { it.copy(youtubeEngine = value) }

        fun setThreadsEngine(value: ThreadsEngine) = mutate { it.copy(threadsEngine = value) }

        fun setBrowserUserAgent(value: String) = mutate { it.copy(browserUserAgent = value.trim()) }

        fun setInstagramDownloads(value: Boolean) = mutate { it.copy(instagramDownloadsEnabled = value) }

        fun setInstagramWatchers(value: Boolean) =
            mutate(resyncWatchers = true) { it.copy(instagramWatchersEnabled = value) }

        fun setWatchAutoDownload(value: Boolean) = mutate { it.copy(watchAutoDownload = value) }

        fun setYoutubeInterval(minutes: Long) =
            mutate(resyncWatchers = true) { it.copy(watchYoutubeIntervalMinutes = minutes) }

        fun setStoriesInterval(hours: Long) =
            mutate(resyncWatchers = true) { it.copy(watchInstagramStoriesIntervalHours = hours) }

        fun setPostsInterval(hours: Long) =
            mutate(resyncWatchers = true) { it.copy(watchInstagramPostsIntervalHours = hours) }

        fun setMaxCacheBytes(bytes: Long) = mutate { it.copy(maxCacheBytes = bytes) }

        fun setAutoUpdate(enabled: Boolean) = mutate { it.copy(autoUpdateEnabled = enabled) }

        fun setBetaChannel(enabled: Boolean) = mutate { it.copy(betaChannelEnabled = enabled) }

        fun setSentryEnabled(enabled: Boolean) = mutate { it.copy(sentryEnabled = enabled) }

        /** Applies a new retention period and optionally recalculates existing unpinned items. */
        fun setRetention(
            days: Long,
            recalculateExisting: Boolean,
        ) {
            viewModelScope.launch {
                try {
                    updateMutex.withLock { settingsRepository.update { it.copy(retentionDays = days) } }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to update retention setting", error)
                    return@launch
                }
                val recalculated =
                    if (recalculateExisting) {
                        runOrReport("recalculate media expiry", default = 0) {
                            retention.recalculateExpiryForUnpinned(days)
                        }
                    } else {
                        0
                    }
                postMessage(SettingsMessage.RetentionUpdated(recalculated))
            }
        }

        fun cleanExpiredNow() {
            viewModelScope.launch {
                val removed = runOrReport("clean expired media", default = 0) { retention.cleanExpiredNow() }
                postMessage(SettingsMessage.Cleaned(removed))
            }
        }

        fun clearAllUnpinned() {
            viewModelScope.launch {
                val removed = runOrReport("clear unpinned media", default = 0) { retention.clearAllUnpinned() }
                postMessage(SettingsMessage.Cleared(removed))
            }
        }

        fun saveCookies(
            platform: Platform,
            data: ByteArray,
        ) {
            viewModelScope.launch {
                try {
                    cookieStore.save(platform, data)
                    refreshCookies()
                    postMessage(SettingsMessage.CookiesSaved)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (invalid: Exception) {
                    errorReporter.reportWarning(TAG, "invalid cookies for ${platform.key}", invalid)
                    postMessage(SettingsMessage.CookieInvalid)
                }
            }
        }

        /** Reports a cookie file that could not be read from the document picker. */
        fun reportCookieImportFailure() {
            postMessage(SettingsMessage.CookieImportFailed)
        }

        fun deleteCookies(platform: Platform) {
            viewModelScope.launch {
                try {
                    cookieStore.delete(platform)
                    refreshCookies()
                    postMessage(SettingsMessage.CookiesDeleted)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to delete cookies for ${platform.key}", error)
                }
            }
        }

        fun exportBackup(uri: Uri) {
            viewModelScope.launch {
                setBusy(true)
                try {
                    backup.exportTo(uri)
                    postMessage(SettingsMessage.BackupExported)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to export backup", error)
                    postMessage(SettingsMessage.BackupExportFailed)
                } finally {
                    setBusy(false)
                }
            }
        }

        fun importBackup(uri: Uri) {
            viewModelScope.launch {
                setBusy(true)
                try {
                    val result = backup.importFrom(uri)
                    extras.update { it.copy(importResult = result) }
                    refreshCookies()
                    watcherScheduler.syncCurrent()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to import backup", error)
                    postMessage(SettingsMessage.BackupImportFailed)
                } finally {
                    setBusy(false)
                }
            }
        }

        /** Updates the bundled yt-dlp package over its stable channel. */
        fun updateYtdlp() {
            if (extras.value.ytdlpBusy) return
            viewModelScope.launch {
                extras.update { it.copy(ytdlpBusy = true) }
                val version =
                    try {
                        ytdlp.update(YtDlpChannel.STABLE)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        errorReporter.reportError(TAG, "failed to update yt-dlp", error)
                        null
                    }
                extras.update {
                    it.copy(
                        ytdlpBusy = false,
                        ytdlpVersion = version ?: it.ytdlpVersion,
                        message =
                            if (version != null) {
                                SettingsMessage.YtdlpUpdated(version)
                            } else {
                                SettingsMessage.YtdlpFailed
                            },
                    )
                }
            }
        }

        private fun mutate(
            resyncWatchers: Boolean = false,
            transform: (AppSettings) -> AppSettings,
        ) {
            viewModelScope.launch {
                try {
                    updateMutex.withLock { settingsRepository.update(transform) }
                    if (resyncWatchers) {
                        runOrReport("resync watcher schedules", default = Unit) { watcherScheduler.syncCurrent() }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to persist settings", error)
                }
            }
        }

        private fun refreshCookies() {
            viewModelScope.launch {
                val statuses =
                    cookiePlatforms.map { platform ->
                        val status =
                            runOrReport("read cookie status for ${platform.key}", default = null) {
                                cookieStore.status(platform)
                            }
                        CookiePlatformStatus(
                            platform = platform,
                            updatedAt = status?.updatedAt,
                            expired = status?.expired == true,
                        )
                    }
                extras.update { it.copy(cookies = statuses) }
            }
        }

        private fun refreshYtdlpVersion() {
            viewModelScope.launch {
                val version = runOrReport("read yt-dlp version", default = null) { ytdlp.installedVersion() }
                extras.update { it.copy(ytdlpVersion = version) }
            }
        }

        private suspend fun <T> runOrReport(
            action: String,
            default: T,
            block: suspend () -> T,
        ): T =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorReporter.reportError(TAG, "failed to $action", error)
                default
            }

        private fun setBusy(value: Boolean) {
            extras.update { it.copy(busy = value) }
        }

        private fun postMessage(message: SettingsMessage) {
            extras.update { it.copy(message = message) }
        }

        private companion object {
            const val TAG = "SettingsViewModel"
        }
    }
