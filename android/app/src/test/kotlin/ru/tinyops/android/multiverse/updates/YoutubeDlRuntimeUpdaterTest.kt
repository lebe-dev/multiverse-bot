package ru.tinyops.android.multiverse.updates

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.YtDlpChannel
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpUpdateChannel

class YoutubeDlRuntimeUpdaterTest {
    @Test
    fun `installedVersion filters unknown and blank values`() =
        runTest {
            val reporter = RecordingErrorReporter()
            assertNull(updater(version = "unknown", errorReporter = reporter).installedVersion())
            assertNull(updater(version = "   ", errorReporter = reporter).installedVersion())
            assertEquals(
                "2026.03.01",
                updater(version = "2026.03.01", errorReporter = reporter).installedVersion(),
            )
            assertTrue(reporter.warnings.isEmpty())
        }

    @Test
    fun `installedVersion reports warning on exception`() =
        runTest {
            val reporter = RecordingErrorReporter()
            val instance =
                updater(
                    versionError = IllegalStateException("init failed"),
                    errorReporter = reporter,
                )

            assertNull(instance.installedVersion())
            assertEquals(1, reporter.warnings.size)
        }

    @Test
    fun `update maps channel and returns installed version`() =
        runTest {
            var updatedChannel: YtDlpUpdateChannel? = null
            val instance =
                YoutubeDlRuntimeUpdater(
                    readVersion = { "2026.03.02" },
                    performUpdate = { channel -> updatedChannel = channel },
                )

            val result = instance.update(YtDlpChannel.NIGHTLY)

            assertEquals("2026.03.02", result)
            assertEquals(YtDlpUpdateChannel.NIGHTLY, updatedChannel)
        }

    @Test
    fun `update reports error and returns null on failure`() =
        runTest {
            val reporter = RecordingErrorReporter()
            val instance =
                updater(
                    updateError = RuntimeException("network down"),
                    errorReporter = reporter,
                )

            assertNull(instance.update(YtDlpChannel.STABLE))
            assertEquals(1, reporter.errors.size)
        }

    @Test
    fun `update rethrows CancellationException`() =
        runTest {
            val instance =
                updater(
                    updateError = CancellationException("cancelled"),
                )

            val thrown = runCatching { instance.update(YtDlpChannel.STABLE) }.exceptionOrNull()
            assertTrue(thrown is CancellationException)
        }

    private fun updater(
        version: String = "2026.03.01",
        versionError: Throwable? = null,
        updateError: Throwable? = null,
        errorReporter: ErrorReporter = ErrorReporter.NOOP,
    ): YoutubeDlRuntimeUpdater =
        YoutubeDlRuntimeUpdater(
            readVersion = {
                versionError?.let { throw it }
                version
            },
            performUpdate = {
                updateError?.let { throw it }
            },
            errorReporter = errorReporter,
        )
}

private class RecordingErrorReporter : ErrorReporter {
    val errors = mutableListOf<String>()
    val warnings = mutableListOf<String>()

    override fun reportError(
        tag: String,
        message: String,
        error: Throwable?,
    ) {
        errors += "$tag: $message"
    }

    override fun reportWarning(
        tag: String,
        message: String,
        error: Throwable?,
    ) {
        warnings += "$tag: $message"
    }
}
