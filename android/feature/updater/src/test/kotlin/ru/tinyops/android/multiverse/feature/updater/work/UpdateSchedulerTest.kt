package ru.tinyops.android.multiverse.feature.updater.work

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.feature.updater.FakeSettingsRepository

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateSchedulerTest {
    @Test
    fun `enqueues periodic work when auto update is enabled`() {
        val enqueuer = FakeEnqueuer()
        val scheduler = UpdateScheduler(enqueuer)

        scheduler.sync(enabled = true)

        assertEquals(1, enqueuer.enqueued)
        assertEquals(0, enqueuer.cancelled)
    }

    @Test
    fun `cancels periodic work when auto update is disabled`() {
        val enqueuer = FakeEnqueuer()
        val scheduler = UpdateScheduler(enqueuer)

        scheduler.sync(enabled = false)

        assertEquals(0, enqueuer.enqueued)
        assertEquals(1, enqueuer.cancelled)
    }

    @Test
    fun `startup sync reads the stored setting`() =
        runTest {
            val enqueuer = FakeEnqueuer()
            val scheduler = UpdateScheduler(enqueuer)

            scheduler.syncCurrent(FakeSettingsRepository(AppSettings(autoUpdateEnabled = false)))

            assertEquals(0, enqueuer.enqueued)
            assertEquals(1, enqueuer.cancelled)
        }

    @Test
    fun `observing settings follows every change`() =
        runTest {
            val enqueuer = FakeEnqueuer()
            val settings = FakeSettingsRepository(AppSettings(autoUpdateEnabled = false))
            val scheduler = UpdateScheduler(enqueuer)

            backgroundScope.launch { scheduler.observe(settings) }
            runCurrent()
            settings.update(AppSettings(autoUpdateEnabled = true))
            runCurrent()
            settings.update(AppSettings(autoUpdateEnabled = false))
            runCurrent()

            assertEquals(1, enqueuer.enqueued)
            assertEquals(2, enqueuer.cancelled)
        }

    private class FakeEnqueuer : UpdateWorkEnqueuer {
        var enqueued = 0
        var cancelled = 0

        override fun enqueuePeriodic() {
            enqueued++
        }

        override fun cancelPeriodic() {
            cancelled++
        }
    }
}
