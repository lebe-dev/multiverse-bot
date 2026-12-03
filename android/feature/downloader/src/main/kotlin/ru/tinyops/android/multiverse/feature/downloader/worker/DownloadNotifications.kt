@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.downloader.worker

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.usecase.download.DownloadStage
import ru.tinyops.android.multiverse.feature.downloader.R
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Foreground and result notifications of a download job.
 *
 * Posting never throws when the notification permission is denied: the download keeps
 * running and only the notification is hidden by the system.
 */
@Singleton
class DownloadNotifications
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val manager = NotificationManagerCompat.from(context)

        @SuppressLint("SpecifyForegroundServiceType")
        fun foreground(
            jobId: String,
            label: String,
            stage: DownloadStage,
            percent: Int,
            cancelIntent: PendingIntent?,
        ): ForegroundInfo {
            val notification = progressNotification(label, stage, percent, cancelIntent)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(
                    notificationId(jobId),
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                ForegroundInfo(notificationId(jobId), notification)
            }
        }

        fun progress(
            jobId: String,
            label: String,
            stage: DownloadStage,
            percent: Int,
            cancelIntent: PendingIntent?,
        ) {
            post(jobId) { progressNotification(label, stage, percent, cancelIntent) }
        }

        fun completed(
            jobId: String,
            title: String,
            itemCount: Int,
        ) {
            ensureChannel()
            val text =
                if (itemCount == 1) {
                    context.getString(R.string.download_notification_ready)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.download_notification_ready_plural,
                        itemCount,
                        itemCount,
                    )
                }
            val notification =
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(title.ifBlank { context.getString(R.string.download_title) })
                    .setContentText(text)
                    .setContentIntent(openAppIntent(openLibrary = true))
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .build()
            notify(notificationId(jobId) + RESULT_OFFSET, notification)
        }

        fun failed(
            jobId: String,
            message: String,
        ) {
            ensureChannel()
            val notification =
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(context.getString(R.string.download_title))
                    .setContentText(message)
                    .setContentIntent(openAppIntent(openLibrary = true))
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .build()
            notify(notificationId(jobId) + RESULT_OFFSET, notification)
        }

        fun dismiss(jobId: String) {
            manager.cancel(notificationId(jobId))
        }

        private fun progressNotification(
            label: String,
            stage: DownloadStage,
            percent: Int,
            cancelIntent: PendingIntent?,
        ): Notification {
            ensureChannel()
            val text = stageLabel(stage)
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(label.ifBlank { context.getString(R.string.download_title) })
                .setContentText(text)
                .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openAppIntent())
                .apply {
                    if (cancelIntent != null) {
                        addAction(
                            0,
                            context.getString(R.string.download_cancel),
                            cancelIntent,
                        )
                    }
                }
                .build()
        }

        private fun stageLabel(stage: DownloadStage): String =
            context.getString(
                when (stage) {
                    DownloadStage.EXTRACTING -> R.string.download_stage_extracting
                    DownloadStage.DOWNLOADING -> R.string.download_stage_downloading
                    DownloadStage.MUXING -> R.string.download_stage_muxing
                },
            )

        private fun post(
            jobId: String,
            build: () -> Notification,
        ) {
            if (!hasNotificationPermission()) return
            notify(notificationId(jobId), build())
        }

        /** Posts without crashing when the user denied notifications; the download keeps running. */
        @SuppressLint("MissingPermission")
        private fun notify(
            id: Int,
            notification: Notification,
        ) {
            if (!hasNotificationPermission()) return
            try {
                manager.notify(id, notification)
            } catch (denied: SecurityException) {
                // Notifications are optional; the worker still reports progress in the app.
            }
        }

        private fun hasNotificationPermission(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        private fun openAppIntent(openLibrary: Boolean = false): PendingIntent? {
            val intent =
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    if (openLibrary) putExtra(EXTRA_OPEN_LIBRARY, true)
                } ?: return null
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun ensureChannel() {
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing != null) return
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.download_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.download_channel_description)
                    setShowBadge(false)
                }
            manager.createNotificationChannel(channel)
        }

        private fun notificationId(jobId: String): Int = PROGRESS_BASE + (jobId.hashCode() and NOTIFICATION_MASK)

        companion object {
            const val CHANNEL_ID = "downloads"

            /** Extra that opens the Library destination for a finished download. */
            const val EXTRA_OPEN_LIBRARY = "ru.tinyops.android.multiverse.extra.OPEN_LIBRARY"

            private const val PROGRESS_BASE = 10_000
            private const val RESULT_OFFSET = 5_000
            private const val NOTIFICATION_MASK = 0x0FFF
        }
    }
