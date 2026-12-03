package ru.tinyops.android.multiverse.feature.updater.install

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidUpdateInstallerTest {
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val apk = File(application.cacheDir, "updates/multiverse-android-0.17.0-arm64-v8a.apk")
    private val contentUri = Uri.parse("content://test.fileprovider/updates/${apk.name}")
    private val installer =
        AndroidUpdateInstaller(application, ContentUriFactory { contentUri })

    @Test
    fun `builds a package installer intent`() {
        val intent = installer.installIntent(apk)

        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(AndroidUpdateInstaller.APK_MIME_TYPE, intent.type)
        assertEquals(contentUri, intent.data)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun `points the permission flow at this package`() {
        val intent = installer.manageUnknownSourcesIntent()

        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, intent.action)
        assertEquals(Uri.parse("package:${application.packageName}"), intent.data)
    }

    @Test
    fun `reflects the install permission state`() {
        shadowOf(application.packageManager).setCanRequestPackageInstalls(false)
        assertFalse(installer.canInstallPackages())

        shadowOf(application.packageManager).setCanRequestPackageInstalls(true)
        assertTrue(installer.canInstallPackages())
    }

    @Test
    fun `refuses to install without the permission`() {
        shadowOf(application.packageManager).setCanRequestPackageInstalls(false)

        assertThrows(InstallPermissionRequiredException::class.java) { installer.install(apk) }
    }

    @Test
    fun `opens the system installer when allowed`() {
        shadowOf(application.packageManager).setCanRequestPackageInstalls(true)

        installer.install(apk)

        val started = shadowOf(application).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(contentUri, started.data)
    }
}
