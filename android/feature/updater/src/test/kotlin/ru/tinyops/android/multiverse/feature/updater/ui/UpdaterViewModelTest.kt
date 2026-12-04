package ru.tinyops.android.multiverse.feature.updater.ui

import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate
import ru.tinyops.android.multiverse.feature.updater.DownloadStatus
import ru.tinyops.android.multiverse.feature.updater.UpdateCheckResult
import ru.tinyops.android.multiverse.feature.updater.UpdateError
import ru.tinyops.android.multiverse.feature.updater.check.UpdateCheck
import ru.tinyops.android.multiverse.feature.updater.download.UpdateArtifactDownloader
import ru.tinyops.android.multiverse.feature.updater.install.UpdateInstaller
import ru.tinyops.android.multiverse.feature.updater.updateOf
import java.io.File
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdaterViewModelTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `manual check reports an available update`() =
        runTest(dispatcher) {
            val update = updateOf("0.17.0")
            val viewModel = viewModel(result = UpdateCheckResult.Available(update, Instant.now()))

            viewModel.checkForUpdates()

            assertEquals(UpdaterPhase.UPDATE_AVAILABLE, viewModel.state.value.phase)
            assertEquals(update, viewModel.state.value.update)
        }

    @Test
    fun `manual check reports up to date`() =
        runTest(dispatcher) {
            val viewModel = viewModel(result = UpdateCheckResult.UpToDate(Instant.now()))

            viewModel.checkForUpdates()

            assertEquals(UpdaterPhase.UP_TO_DATE, viewModel.state.value.phase)
        }

    @Test
    fun `manual check surfaces failures`() =
        runTest(dispatcher) {
            val viewModel = viewModel(result = UpdateCheckResult.Failed(UpdateError.Server(500), Instant.now()))

            viewModel.checkForUpdates()

            assertEquals(UpdaterPhase.FAILED, viewModel.state.value.phase)
            assertTrue(viewModel.state.value.message.orEmpty().contains("500"))
        }

    @Test
    fun `manual check catches unexpected exceptions without crashing`() =
        runTest(dispatcher) {
            val viewModel =
                UpdaterViewModel(
                    checker = UpdateCheck { throw IllegalStateException("storage failed") },
                    downloader = UpdateArtifactDownloader { flow {} },
                    installer =
                        object : UpdateInstaller {
                            override fun canInstallPackages(): Boolean = true

                            override fun manageUnknownSourcesIntent(): Intent = Intent()

                            override fun install(apk: File) = Unit
                        },
                )

            viewModel.checkForUpdates()

            assertEquals(UpdaterPhase.FAILED, viewModel.state.value.phase)
            assertEquals("storage failed", viewModel.state.value.message)
        }

    @Test
    fun `download verifies the apk and asks for the install permission`() =
        runTest(dispatcher) {
            val update = updateOf("0.17.0")
            val apk = temporaryFolder.newFile("update.apk")
            val downloader =
                FakeDownloader(
                    listOf(DownloadStatus.Progress(128, 256), DownloadStatus.Verifying, DownloadStatus.Verified(apk)),
                )
            val installer = FakeInstaller(canInstall = false)
            val viewModel = viewModel(update, downloader, installer)

            viewModel.checkForUpdates()
            viewModel.download()
            assertEquals(UpdaterPhase.READY_TO_INSTALL, viewModel.state.value.phase)

            viewModel.install()
            assertEquals(UpdaterPhase.PERMISSION_REQUIRED, viewModel.state.value.phase)
            assertTrue(installer.installed.isEmpty())

            installer.canInstall = true
            viewModel.onPermissionResult()
            assertEquals(UpdaterPhase.INSTALLING, viewModel.state.value.phase)
            assertEquals(listOf(apk), installer.installed)
        }

    @Test
    fun `download failure is reported`() =
        runTest(dispatcher) {
            val downloader = FakeDownloader(listOf(DownloadStatus.Failed("SHA-256 mismatch")))
            val viewModel = viewModel(updateOf("0.17.0"), downloader)

            viewModel.checkForUpdates()
            viewModel.download()

            assertEquals(UpdaterPhase.FAILED, viewModel.state.value.phase)
            assertEquals("SHA-256 mismatch", viewModel.state.value.message)
        }

    @Test
    fun `dismiss resets the state`() =
        runTest(dispatcher) {
            val viewModel = viewModel(updateOf("0.17.0"))

            viewModel.checkForUpdates()
            viewModel.dismiss()

            assertEquals(UpdaterPhase.IDLE, viewModel.state.value.phase)
            assertEquals(null, viewModel.state.value.update)
        }

    private fun viewModel(
        update: AvailableUpdate = updateOf("0.17.0"),
        downloader: UpdateArtifactDownloader = FakeDownloader(emptyList()),
        installer: UpdateInstaller = FakeInstaller(canInstall = true),
        result: UpdateCheckResult = UpdateCheckResult.Available(update, Instant.now()),
    ): UpdaterViewModel =
        UpdaterViewModel(
            checker = UpdateCheck { result },
            downloader = downloader,
            installer = installer,
        )

    private class FakeDownloader(
        private val statuses: List<DownloadStatus>,
    ) : UpdateArtifactDownloader {
        override fun download(update: AvailableUpdate): Flow<DownloadStatus> = flow { statuses.forEach { emit(it) } }
    }

    private class FakeInstaller(
        var canInstall: Boolean,
    ) : UpdateInstaller {
        val installed = mutableListOf<File>()

        override fun canInstallPackages(): Boolean = canInstall

        override fun manageUnknownSourcesIntent(): Intent =
            Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)

        override fun install(apk: File) {
            installed += apk
        }
    }
}
