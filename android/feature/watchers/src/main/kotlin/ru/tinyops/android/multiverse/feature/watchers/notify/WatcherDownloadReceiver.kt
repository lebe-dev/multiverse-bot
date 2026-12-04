package ru.tinyops.android.multiverse.feature.watchers.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import javax.inject.Inject

/** Handles the inline download action of a watcher notification. */
@AndroidEntryPoint
class WatcherDownloadReceiver : BroadcastReceiver() {
    @Inject
    lateinit var enqueuer: DownloadEnqueuer

    @Inject
    lateinit var errorReporter: ErrorReporter

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != WatcherAction.ACTION_DOWNLOAD) return
        val url = intent.getStringExtra(WatcherAction.EXTRA_URL) ?: return
        val notificationId = intent.getIntExtra(WatcherAction.EXTRA_NOTIFICATION_ID, -1)
        val pending = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                enqueuer.enqueueNew(url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorReporter.reportError("WatcherDownloadReceiver", "failed to enqueue watcher download", error)
            } finally {
                if (notificationId >= 0) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
                pending.finish()
            }
        }
    }
}
