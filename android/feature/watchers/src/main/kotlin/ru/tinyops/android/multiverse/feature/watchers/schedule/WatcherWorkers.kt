package ru.tinyops.android.multiverse.feature.watchers.schedule

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.watch.PostWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.StoryWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherStateStore
import java.time.Instant

/** Polls every YouTube subscription once. */
@HiltWorker
class YoutubeWatchWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val service: WatchService,
        private val state: WatcherStateStore,
        private val errorReporter: ErrorReporter,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result =
            runPoll("YoutubeWatchWorker", runAttemptCount, errorReporter) {
                service.poll()
                state.markChecked(WatcherKind.YOUTUBE, Instant.now())
            }
    }

/** Polls every Instagram story subscription once. */
@HiltWorker
class InstagramStoryWatchWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val service: StoryWatchService,
        private val settings: SettingsRepository,
        private val state: WatcherStateStore,
        private val errorReporter: ErrorReporter,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (!settings.current().instagramWatchersEnabled) return Result.success()
            return runPoll("InstagramStoryWatchWorker", runAttemptCount, errorReporter) {
                service.poll()
                state.markChecked(WatcherKind.INSTAGRAM_STORIES, Instant.now())
            }
        }
    }

/** Polls every Instagram post subscription once. */
@HiltWorker
class InstagramPostWatchWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val service: PostWatchService,
        private val settings: SettingsRepository,
        private val state: WatcherStateStore,
        private val errorReporter: ErrorReporter,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (!settings.current().instagramWatchersEnabled) return Result.success()
            return runPoll("InstagramPostWatchWorker", runAttemptCount, errorReporter) {
                service.poll()
                state.markChecked(WatcherKind.INSTAGRAM_POSTS, Instant.now())
            }
        }
    }

private const val MAX_ATTEMPTS = 3

internal suspend fun runPoll(
    tag: String,
    runAttemptCount: Int,
    errorReporter: ErrorReporter,
    block: suspend () -> Unit,
): Result =
    try {
        block()
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        if (runAttemptCount >= MAX_ATTEMPTS - 1) {
            errorReporter.reportError(tag, "watcher poll failed (attempt ${runAttemptCount + 1})", error)
            Result.failure()
        } else {
            errorReporter.reportWarning(tag, "watcher poll failed, retrying", error)
            Result.retry()
        }
    }
