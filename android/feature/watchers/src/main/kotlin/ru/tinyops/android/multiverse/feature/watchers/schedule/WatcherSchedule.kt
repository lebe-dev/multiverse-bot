package ru.tinyops.android.multiverse.feature.watchers.schedule

import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import java.time.Duration

/** A periodic poll registered with the background scheduler. */
data class WatcherScheduleSpec(
    val kind: WatcherKind,
    val name: String,
    val interval: Duration,
    val unmeteredOnly: Boolean,
)

/** Translates settings into periodic watcher schedules. */
object WatcherSchedulePlanner {
    const val YOUTUBE_WORK_NAME = "watch-youtube"
    const val STORIES_WORK_NAME = "watch-instagram-stories"
    const val POSTS_WORK_NAME = "watch-instagram-posts"

    private const val MIN_MINUTES = 15L
    private const val MIN_HOURS = 1L

    fun specs(settings: AppSettings): List<WatcherScheduleSpec> {
        val specs =
            mutableListOf(
                WatcherScheduleSpec(
                    kind = WatcherKind.YOUTUBE,
                    name = YOUTUBE_WORK_NAME,
                    interval = Duration.ofMinutes(settings.watchYoutubeIntervalMinutes.coerceAtLeast(MIN_MINUTES)),
                    unmeteredOnly = settings.wifiOnlyBackground,
                ),
            )
        if (settings.instagramWatchersEnabled) {
            specs +=
                WatcherScheduleSpec(
                    kind = WatcherKind.INSTAGRAM_STORIES,
                    name = STORIES_WORK_NAME,
                    interval =
                        Duration.ofHours(
                            settings.watchInstagramStoriesIntervalHours.coerceAtLeast(MIN_HOURS),
                        ),
                    unmeteredOnly = settings.wifiOnlyBackground,
                )
            specs +=
                WatcherScheduleSpec(
                    kind = WatcherKind.INSTAGRAM_POSTS,
                    name = POSTS_WORK_NAME,
                    interval =
                        Duration.ofHours(
                            settings.watchInstagramPostsIntervalHours.coerceAtLeast(MIN_HOURS),
                        ),
                    unmeteredOnly = settings.wifiOnlyBackground,
                )
        }
        return specs
    }

    fun allNames(): List<String> = listOf(YOUTUBE_WORK_NAME, STORIES_WORK_NAME, POSTS_WORK_NAME)
}

/** Applies periodic schedules to a background work backend. */
interface WatcherScheduleBackend {
    fun schedule(spec: WatcherScheduleSpec)

    fun cancel(name: String)
}

/** Keeps the registered periodic polls aligned with the current settings. */
class WatcherScheduler(
    private val settings: SettingsRepository,
    private val backend: WatcherScheduleBackend,
) {
    suspend fun syncCurrent() {
        val desired = WatcherSchedulePlanner.specs(settings.current())
        val desiredNames = desired.map { it.name }.toSet()
        WatcherSchedulePlanner.allNames().filterNot { it in desiredNames }.forEach(backend::cancel)
        desired.forEach(backend::schedule)
    }

    fun cancelAll() {
        WatcherSchedulePlanner.allNames().forEach(backend::cancel)
    }
}
