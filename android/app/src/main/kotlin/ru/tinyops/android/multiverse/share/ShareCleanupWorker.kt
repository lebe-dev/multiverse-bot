package ru.tinyops.android.multiverse.share

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import ru.tinyops.android.multiverse.core.usecase.retention.LibraryFileStore
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Removes the files of media shared from the share sheet once the target app has had time
 * to read them. The library rows are deleted as soon as the share starts.
 */
@HiltWorker
class ShareCleanupWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val files: LibraryFileStore,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            inputData
                .getNullableStringArray(ShareCleanupWork.KEY_ITEM_IDS)
                ?.filterNotNull()
                ?.forEach { files.deleteItemDirectory(it) }
            return Result.success()
        }
    }

/** Queues the deferred file cleanup for items shared with "Delete after sharing". */
object ShareCleanupWork {
    const val KEY_ITEM_IDS = "item_ids"
    private const val CLEANUP_DELAY_HOURS = 6L

    fun schedule(
        context: Context,
        itemIds: List<String>,
    ) {
        if (itemIds.isEmpty()) return
        val work =
            OneTimeWorkRequestBuilder<ShareCleanupWorker>()
                .setInputData(workDataOf(KEY_ITEM_IDS to itemIds.toTypedArray()))
                .setInitialDelay(CLEANUP_DELAY_HOURS, TimeUnit.HOURS)
                .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "share-cleanup-${UUID.randomUUID()}",
            ExistingWorkPolicy.KEEP,
            work,
        )
    }
}
