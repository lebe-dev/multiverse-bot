@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.watchers.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.feature.watchers.R
import javax.inject.Inject
import javax.inject.Singleton

/** Posts new watcher item notifications with an inline download action. */
@Singleton
class WatcherNotifications
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val manager = NotificationManagerCompat.from(context)

        fun newItem(
            eventId: String,
            title: String,
            subtitle: String,
            url: String,
        ) {
            ensureChannel()
            val notificationId = notificationId(eventId)
            val notification =
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(subtitle)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
                    .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                    .setContentIntent(openAppIntent())
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .addAction(
                        0,
                        context.getString(R.string.watchers_download),
                        downloadIntent(url, title, notificationId),
                    )
                    .build()
            notify(notificationId, notification)
        }

        fun dismiss(notificationId: Int) {
            manager.cancel(notificationId)
        }

        fun notificationId(eventId: String): Int = ID_BASE + (eventId.hashCode() and ID_MASK)

        private fun downloadIntent(
            url: String,
            title: String,
            notificationId: Int,
        ): PendingIntent {
            val intent =
                Intent(context, WatcherDownloadReceiver::class.java).apply {
                    action = WatcherAction.ACTION_DOWNLOAD
                    putExtra(WatcherAction.EXTRA_URL, url)
                    putExtra(WatcherAction.EXTRA_TITLE, title)
                    putExtra(WatcherAction.EXTRA_NOTIFICATION_ID, notificationId)
                }
            return PendingIntent.getBroadcast(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        @SuppressLint("MissingPermission")
        private fun notify(
            id: Int,
            notification: android.app.Notification,
        ) {
            if (!hasNotificationPermission()) return
            try {
                manager.notify(id, notification)
            } catch (denied: SecurityException) {
                // Notifications are optional; the watcher keeps running.
            }
        }

        private fun hasNotificationPermission(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        private fun openAppIntent(): PendingIntent? {
            val intent =
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_WATCHERS, true)
                } ?: return null
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun ensureChannel() {
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.watchers_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.watchers_channel_description)
                }
            manager.createNotificationChannel(channel)
        }

        companion object {
            const val CHANNEL_ID = "watchers"

            /** Extra that opens the Watchers destination instead of the default tab. */
            const val EXTRA_OPEN_WATCHERS = "ru.tinyops.android.multiverse.extra.OPEN_WATCHERS"

            private const val ID_BASE = 20_000
            private const val ID_MASK = 0x0FFF
        }
    }
