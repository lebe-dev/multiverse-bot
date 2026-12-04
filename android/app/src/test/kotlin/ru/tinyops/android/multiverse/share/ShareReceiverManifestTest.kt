package ru.tinyops.android.multiverse.share

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShareReceiverManifestTest {
    @Test
    fun `handles orientation changes without cancelling a running share`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info =
            context.packageManager.getActivityInfo(ComponentName(context, ShareReceiverActivity::class.java), 0)

        assertTrue(info.configChanges and ActivityInfo.CONFIG_ORIENTATION != 0)
        assertTrue(info.configChanges and ActivityInfo.CONFIG_SCREEN_SIZE != 0)
        assertTrue(info.configChanges and ActivityInfo.CONFIG_KEYBOARD_HIDDEN != 0)
    }
}
