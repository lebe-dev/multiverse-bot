package ru.tinyops.android.multiverse.feature.watchers.schedule

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Registers periodic watcher polls with WorkManager. */
@Singleton
class WorkManagerWatcherScheduleBackend
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : WatcherScheduleBackend {
        override fun schedule(spec: WatcherScheduleSpec) {
            val constraints =
                Constraints.Builder()
                    .setRequiredNetworkType(
                        if (spec.unmeteredOnly) NetworkType.UNMETERED else NetworkType.CONNECTED,
                    ).build()
            val request =
                PeriodicWorkRequest
                    .Builder(workerClass(spec.kind), spec.interval.toMillis(), TimeUnit.MILLISECONDS)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, MIN_BACKOFF_MINUTES, TimeUnit.MINUTES)
                    .addTag(TAG)
                    .build()
            WorkManager
                .getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(spec.name, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        override fun cancel(name: String) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(name)
        }

        private fun workerClass(kind: WatcherKind): Class<out androidx.work.ListenableWorker> =
            when (kind) {
                WatcherKind.YOUTUBE -> YoutubeWatchWorker::class.java
                WatcherKind.INSTAGRAM_STORIES -> InstagramStoryWatchWorker::class.java
                WatcherKind.INSTAGRAM_POSTS -> InstagramPostWatchWorker::class.java
            }

        private companion object {
            const val TAG = "watchers"
            const val MIN_BACKOFF_MINUTES = 15L
        }
    }
