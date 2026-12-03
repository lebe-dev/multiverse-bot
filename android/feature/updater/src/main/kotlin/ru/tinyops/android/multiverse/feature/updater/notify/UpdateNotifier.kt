package ru.tinyops.android.multiverse.feature.updater.notify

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
import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate
import ru.tinyops.android.multiverse.feature.updater.R
import javax.inject.Inject

/** Announces a new release in the notification shade. */
interface UpdateNotifier {
    fun notifyUpdateAvailable(update: AvailableUpdate)
}

/** Posts an "update available" notification that opens the app update prompt. */
class AndroidUpdateNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : UpdateNotifier {
        @SuppressLint("MissingPermission")
        override fun notifyUpdateAvailable(update: AvailableUpdate) {
            if (!canPostNotifications()) {
                return
            }
            createChannel()
            val notification =
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_update_notification)
                    .setContentTitle(context.getString(R.string.update_notification_title, update.version.toString()))
                    .setContentText(context.getString(messageRes(update)))
                    .setContentIntent(tapIntent(update))
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
            try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                // Notification permission was revoked between the check and the post.
            }
        }

        private fun canPostNotifications(): Boolean {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                return false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    return false
                }
            }
            return true
        }

        private fun messageRes(update: AvailableUpdate): Int =
            if (update.isBeta) R.string.update_notification_beta_text else R.string.update_notification_text

        private fun tapIntent(update: AvailableUpdate): PendingIntent? {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
            launch.putExtra(EXTRA_OPEN_UPDATER, true)
            launch.putExtra(EXTRA_UPDATE_VERSION, update.version.toString())
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                context,
                REQUEST_CODE,
                launch,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        private fun createChannel() {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) {
                return
            }
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.update_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = context.getString(R.string.update_channel_description) }
            manager.createNotificationChannel(channel)
        }

        companion object {
            const val CHANNEL_ID = "app_updates"
            const val NOTIFICATION_ID = 4201

            /** Extra that tells the host activity to open the update prompt. */
            const val EXTRA_OPEN_UPDATER = "ru.tinyops.android.multiverse.extra.OPEN_UPDATER"
            const val EXTRA_UPDATE_VERSION = "ru.tinyops.android.multiverse.extra.UPDATE_VERSION"

            private const val REQUEST_CODE = 4202
        }
    }
