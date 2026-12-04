package ru.tinyops.android.multiverse.share

import android.content.Context
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShareTargetsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `publishes a long lived shortcut that matches the declared share target`() {
        ShareTargets.publish(context)

        val shortcut =
            ShortcutManagerCompat.getDynamicShortcuts(context).single { it.id == ShareTargets.SHORTCUT_ID }

        assertEquals(setOf(ShareTargets.CATEGORY), shortcut.categories)
        assertEquals(context.getString(R.string.share_target_short), shortcut.shortLabel.toString())
        assertEquals(context.getString(R.string.share_target_long), shortcut.longLabel.toString())
        assertEquals(0, shortcut.rank)
    }

    @Test
    fun `reporting usage of an unpublished shortcut is harmless`() {
        ShareTargets.reportUsage(context)
    }
}
