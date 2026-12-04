package ru.tinyops.android.multiverse.share

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import ru.tinyops.android.multiverse.MainActivity
import ru.tinyops.android.multiverse.R

/**
 * Share-sheet target of the app.
 *
 * `res/xml/shortcuts.xml` declares the target class and its MIME filter. The published
 * shortcut carries the same category, which is how the system matches the two, and keeps
 * the target in the direct share row above the ranked app list.
 */
object ShareTargets {
    /** Identifier of the published shortcut. */
    const val SHORTCUT_ID: String = "share_link"

    /** Category of the shortcut published for the share target. */
    const val CATEGORY: String = "ru.tinyops.android.multiverse.category.SHARE_LINK"

    /** Publishes or refreshes the shortcut. */
    fun publish(context: Context) {
        val appContext = context.applicationContext
        val shortcut =
            ShortcutInfoCompat.Builder(appContext, SHORTCUT_ID)
                .setShortLabel(appContext.getString(R.string.share_target_short))
                .setLongLabel(appContext.getString(R.string.share_target_long))
                .setIcon(IconCompat.createWithResource(appContext, R.mipmap.ic_launcher))
                .setCategories(setOf(CATEGORY))
                .setLongLived(true)
                .setRank(0)
                .setIntent(Intent(appContext, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
                .build()
        // The system rejects a push when the app is over its shortcut limit or rate limit;
        // the target then simply falls back to the ordinary app row.
        runCatching { ShortcutManagerCompat.pushDynamicShortcut(appContext, shortcut) }
    }

    /** Records that the user shared content through the target, which improves its rank. */
    fun reportUsage(context: Context) {
        runCatching { ShortcutManagerCompat.reportShortcutUsed(context.applicationContext, SHORTCUT_ID) }
    }
}
