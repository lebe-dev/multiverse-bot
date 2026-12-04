package ru.tinyops.android.multiverse.feature.watchers.schedule

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import java.time.Duration

class WatcherSchedulePlannerTest {
    @Test
    fun `instagram schedules are registered only when enabled`() {
        val disabled = WatcherSchedulePlanner.specs(AppSettings())
        assertEquals(listOf(WatcherSchedulePlanner.YOUTUBE_WORK_NAME), disabled.map { it.name })

        val enabled = WatcherSchedulePlanner.specs(AppSettings(instagramWatchersEnabled = true))
        assertEquals(
            listOf(
                WatcherSchedulePlanner.YOUTUBE_WORK_NAME,
                WatcherSchedulePlanner.STORIES_WORK_NAME,
                WatcherSchedulePlanner.POSTS_WORK_NAME,
            ),
            enabled.map { it.name },
        )
    }

    @Test
    fun `default intervals are fifteen minutes and twenty four hours`() {
        val specs = WatcherSchedulePlanner.specs(AppSettings(instagramWatchersEnabled = true))

        assertEquals(Duration.ofMinutes(15), specs[0].interval)
        assertEquals(Duration.ofHours(24), specs[1].interval)
        assertEquals(Duration.ofHours(24), specs[2].interval)
        assertEquals(WatcherKind.INSTAGRAM_STORIES, specs[1].kind)
        assertEquals(WatcherKind.INSTAGRAM_POSTS, specs[2].kind)
    }

    @Test
    fun `wifi only maps to unmetered schedules`() {
        val specs =
            WatcherSchedulePlanner.specs(
                AppSettings(instagramWatchersEnabled = true, wifiOnlyBackground = true),
            )

        assertTrue(specs.all { it.unmeteredOnly })
    }

    @Test
    fun `intervals are raised to the platform minimums`() {
        val specs =
            WatcherSchedulePlanner.specs(
                AppSettings(
                    instagramWatchersEnabled = true,
                    watchYoutubeIntervalMinutes = 1,
                    watchInstagramStoriesIntervalHours = 0,
                    watchInstagramPostsIntervalHours = 0,
                ),
            )

        assertEquals(Duration.ofMinutes(15), specs[0].interval)
        assertEquals(Duration.ofHours(1), specs[1].interval)
        assertEquals(Duration.ofHours(1), specs[2].interval)
    }

    @Test
    fun `custom intervals are kept`() {
        val specs =
            WatcherSchedulePlanner.specs(
                AppSettings(
                    watchYoutubeIntervalMinutes = 30,
                ),
            )

        assertEquals(Duration.ofMinutes(30), specs.single().interval)
        assertFalse(specs.single().unmeteredOnly)
    }
}

class WatcherSchedulerTest {
    @Test
    fun `disabled instagram cancels the instagram schedules`() =
        runTest {
            val settings = FakeSettings(AppSettings())
            val backend = RecordingBackend()
            val scheduler = WatcherScheduler(settings, backend)

            scheduler.syncCurrent()

            assertEquals(listOf(WatcherSchedulePlanner.YOUTUBE_WORK_NAME), backend.scheduled.map { it.name })
            assertTrue(backend.cancelled.contains(WatcherSchedulePlanner.STORIES_WORK_NAME))
            assertTrue(backend.cancelled.contains(WatcherSchedulePlanner.POSTS_WORK_NAME))
        }

    @Test
    fun `enabling instagram registers every schedule`() =
        runTest {
            val settings = FakeSettings(AppSettings(instagramWatchersEnabled = true))
            val backend = RecordingBackend()
            val scheduler = WatcherScheduler(settings, backend)

            scheduler.syncCurrent()

            assertEquals(3, backend.scheduled.size)
            assertTrue(backend.cancelled.isEmpty())
        }

    @Test
    fun `turning instagram off on the next sync cancels its workers`() =
        runTest {
            val settings = FakeSettings(AppSettings(instagramWatchersEnabled = true))
            val backend = RecordingBackend()
            val scheduler = WatcherScheduler(settings, backend)
            scheduler.syncCurrent()

            settings.state.value = AppSettings(instagramWatchersEnabled = false)
            scheduler.syncCurrent()

            assertTrue(backend.cancelled.contains(WatcherSchedulePlanner.STORIES_WORK_NAME))
            assertTrue(backend.cancelled.contains(WatcherSchedulePlanner.POSTS_WORK_NAME))
        }

    @Test
    fun `cancel all removes every known schedule`() =
        runTest {
            val backend = RecordingBackend()
            val scheduler = WatcherScheduler(FakeSettings(AppSettings()), backend)

            scheduler.cancelAll()

            assertEquals(WatcherSchedulePlanner.allNames().toSet(), backend.cancelled.toSet())
        }

    private class RecordingBackend : WatcherScheduleBackend {
        val scheduled = mutableListOf<WatcherScheduleSpec>()
        val cancelled = mutableListOf<String>()

        override fun schedule(spec: WatcherScheduleSpec) {
            scheduled += spec
        }

        override fun cancel(name: String) {
            cancelled += name
        }
    }

    private class FakeSettings(
        initial: AppSettings,
    ) : SettingsRepository {
        val state = MutableStateFlow(initial)

        override val settings: Flow<AppSettings> = state

        override suspend fun current(): AppSettings = state.value

        override suspend fun update(settings: AppSettings) {
            state.value = settings
        }
    }
}
