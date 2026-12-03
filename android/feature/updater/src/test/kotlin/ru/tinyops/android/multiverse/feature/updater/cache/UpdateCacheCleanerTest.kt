package ru.tinyops.android.multiverse.feature.updater.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateCacheCleanerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `clears the cache when the version changed`() {
        val dir = temporaryFolder.newFolder("updates")
        val apk = File(dir, "multiverse-android-0.16.0-arm64-v8a.apk").apply { writeText("apk") }
        val marker = FakeMarker("0.16.0")
        val cleaner = UpdateCacheCleaner(dir, installedVersion = "0.17.0", marker = marker)

        cleaner.onStartup()

        assertFalse(apk.exists())
        assertTrue(dir.exists())
        assertEquals("0.17.0", marker.version)
    }

    @Test
    fun `keeps a downloaded apk on the first start of the same version`() {
        val dir = temporaryFolder.newFolder("updates")
        val apk = File(dir, "update.apk").apply { writeText("apk") }
        val marker = FakeMarker("0.17.0")
        val cleaner = UpdateCacheCleaner(dir, installedVersion = "0.17.0", marker = marker)

        cleaner.onStartup()

        assertTrue(apk.exists())
        assertEquals("0.17.0", marker.version)
    }

    @Test
    fun `clear removes nested files and tolerates a missing directory`() {
        val dir = temporaryFolder.newFolder("updates")
        val nested = File(dir, "nested/chunk.bin").apply { parentFile?.mkdirs() }
        nested.writeText("data")
        val marker = FakeMarker(null)
        val cleaner = UpdateCacheCleaner(dir, installedVersion = "0.17.0", marker = marker)

        cleaner.clear()
        cleaner.clear()

        assertFalse(nested.exists())
        assertEquals(0, dir.listFiles()?.size)
    }

    @Test
    fun `stores the version after the first start`() {
        val dir = temporaryFolder.newFolder("updates")
        val marker = FakeMarker(null)
        val cleaner = UpdateCacheCleaner(dir, installedVersion = "0.17.0", marker = marker)

        cleaner.onStartup()

        assertEquals("0.17.0", marker.version)
        assertNull(FakeMarker(null).version)
    }

    private class FakeMarker(
        var version: String?,
    ) : InstalledVersionMarker {
        override fun storedVersion(): String? = version

        override fun storeVersion(version: String) {
            this.version = version
        }
    }
}
