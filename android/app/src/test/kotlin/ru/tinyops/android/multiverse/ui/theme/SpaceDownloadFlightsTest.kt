package ru.tinyops.android.multiverse.ui.theme

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SpaceDownloadFlightsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `battery saver disabled motion and paused screens prevent new flights`() {
        val activity = compose.activity
        val power = shadowOf(activity.getSystemService(PowerManager::class.java))
        val resolver = activity.contentResolver
        val deck = SpaceShipDeck()
        val scene = SpaceFlightScene(deck)
        var jobs by mutableStateOf(listOf(flightJob("initial")))

        power.setIsPowerSaveMode(true)
        compose.setContent { SpaceDownloadFlights(jobs, scene) }
        compose.runOnIdle {
            assertEquals(0, deck.usedMask)
            power.setIsPowerSaveMode(false)
            activity.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        }
        shadowOf(Looper.getMainLooper()).idle()
        compose.runOnIdle { assertEquals(1, Integer.bitCount(deck.usedMask)) }

        compose.runOnIdle {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        }
        shadowOf(Looper.getMainLooper()).idle()
        compose.runOnIdle { jobs = listOf(flightJob("reduced-motion")) }
        compose.runOnIdle {
            assertEquals(1, Integer.bitCount(deck.usedMask))
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
        shadowOf(Looper.getMainLooper()).idle()
        compose.runOnIdle { assertEquals(2, Integer.bitCount(deck.usedMask)) }

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.runOnIdle { jobs = listOf(flightJob("paused")) }
        compose.runOnIdle { assertEquals(2, Integer.bitCount(deck.usedMask)) }

        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.runOnIdle { assertEquals(3, Integer.bitCount(deck.usedMask)) }
    }
}
