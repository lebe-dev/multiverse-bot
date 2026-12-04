package ru.tinyops.android.multiverse.feature.updater.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate
import ru.tinyops.android.multiverse.feature.updater.DownloadStatus
import ru.tinyops.android.multiverse.feature.updater.UpdateCheckResult
import ru.tinyops.android.multiverse.feature.updater.check.UpdateCheck
import ru.tinyops.android.multiverse.feature.updater.download.UpdateArtifactDownloader
import ru.tinyops.android.multiverse.feature.updater.install.InstallPermissionRequiredException
import ru.tinyops.android.multiverse.feature.updater.install.UpdateInstaller
import java.io.File
import javax.inject.Inject

/** Drives the manual update check, download, and install steps. */
@HiltViewModel
class UpdaterViewModel
    @Inject
    constructor(
        private val checker: UpdateCheck,
        private val downloader: UpdateArtifactDownloader,
        private val installer: UpdateInstaller,
        private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(UpdaterUiState())
        val state: StateFlow<UpdaterUiState> = mutableState.asStateFlow()

        private var downloadJob: Job? = null
        private var pendingApk: File? = null

        /** Manual check; always available regardless of the auto-update setting. */
        fun checkForUpdates() {
            if (mutableState.value.isBusy) {
                return
            }
            viewModelScope.launch {
                mutableState.update { it.copy(phase = UpdaterPhase.CHECKING, message = null) }
                val result =
                    try {
                        checker.check()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        errorReporter.reportError("UpdaterViewModel", "update check failed", error)
                        mutableState.update {
                            it.copy(phase = UpdaterPhase.FAILED, update = null, message = error.message)
                        }
                        return@launch
                    }
                when (result) {
                    is UpdateCheckResult.Available ->
                        mutableState.update {
                            it.copy(phase = UpdaterPhase.UPDATE_AVAILABLE, update = result.update)
                        }
                    is UpdateCheckResult.UpToDate ->
                        mutableState.update { it.copy(phase = UpdaterPhase.UP_TO_DATE, update = null) }
                    is UpdateCheckResult.Failed ->
                        mutableState.update {
                            it.copy(
                                phase = UpdaterPhase.FAILED,
                                update = null,
                                message = result.error.message,
                            )
                        }
                }
            }
        }

        /** Downloads the APK of the available update and verifies its checksum. */
        fun download() {
            val update = mutableState.value.update ?: return
            if (downloadJob?.isActive == true) {
                return
            }
            downloadJob =
                viewModelScope.launch {
                    downloader.download(update).collect { status -> onDownloadStatus(update, status) }
                }
        }

        private fun onDownloadStatus(
            update: AvailableUpdate,
            status: DownloadStatus,
        ) {
            when (status) {
                is DownloadStatus.Progress ->
                    mutableState.update {
                        it.copy(
                            phase = UpdaterPhase.DOWNLOADING,
                            downloadedBytes = status.downloadedBytes,
                            totalBytes = status.totalBytes,
                        )
                    }
                DownloadStatus.Verifying ->
                    mutableState.update { it.copy(phase = UpdaterPhase.VERIFYING) }
                is DownloadStatus.Verified -> {
                    pendingApk = status.apk
                    mutableState.update { it.copy(phase = UpdaterPhase.READY_TO_INSTALL, update = update) }
                }
                is DownloadStatus.Failed ->
                    mutableState.update {
                        it.copy(phase = UpdaterPhase.FAILED, message = status.message)
                    }
            }
        }

        /** Installs the verified APK, asking for the install permission when needed. */
        fun install() {
            val apk = pendingApk ?: return
            if (!installer.canInstallPackages()) {
                mutableState.update { it.copy(phase = UpdaterPhase.PERMISSION_REQUIRED) }
                return
            }
            try {
                installer.install(apk)
                mutableState.update { it.copy(phase = UpdaterPhase.INSTALLING) }
            } catch (_: InstallPermissionRequiredException) {
                mutableState.update { it.copy(phase = UpdaterPhase.PERMISSION_REQUIRED) }
            } catch (error: Exception) {
                errorReporter.reportError("UpdaterViewModel", "failed to launch apk installer", error)
                mutableState.update {
                    it.copy(phase = UpdaterPhase.FAILED, message = error.message)
                }
            }
        }

        /** Retries the install after the user returned from the permission settings. */
        fun onPermissionResult() = install()

        /** Closes the prompt and stops a running download. */
        fun dismiss() {
            downloadJob?.cancel()
            downloadJob = null
            pendingApk = null
            mutableState.value = UpdaterUiState()
        }
    }
