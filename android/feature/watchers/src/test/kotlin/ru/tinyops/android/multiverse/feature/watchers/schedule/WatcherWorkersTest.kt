package ru.tinyops.android.multiverse.feature.watchers.schedule

import androidx.work.ListenableWorker.Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import java.io.IOException

class WatcherWorkersTest {
    @Test
    fun `runPoll retries on early failures and fails after max attempts`() =
        runTest {
            val warnings = mutableListOf<String>()
            val errors = mutableListOf<String>()
            val reporter =
                object : ErrorReporter {
                    override fun reportWarning(
                        tag: String,
                        message: String,
                        error: Throwable?,
                    ) {
                        warnings += message
                    }

                    override fun reportError(
                        tag: String,
                        message: String,
                        error: Throwable?,
                    ) {
                        errors += message
                    }
                }

            val first =
                runPoll("TestWorker", runAttemptCount = 0, errorReporter = reporter) {
                    throw IOException("offline")
                }
            val final =
                runPoll("TestWorker", runAttemptCount = 2, errorReporter = reporter) {
                    throw IOException("still offline")
                }

            assertEquals(Result.retry(), first)
            assertEquals(Result.failure(), final)
            assertEquals(1, warnings.size)
            assertEquals(1, errors.size)
        }

    @Test
    fun `runPoll propagates cancellation`() =
        runTest {
            val caught =
                runCatching {
                    runPoll("TestWorker", runAttemptCount = 0, errorReporter = ErrorReporter.NOOP) {
                        throw CancellationException("stopped")
                    }
                }.exceptionOrNull()

            assertTrue(caught is CancellationException)
        }
}
