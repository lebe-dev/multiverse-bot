package ru.tinyops.android.multiverse.feature.updater.cache

import ru.tinyops.android.multiverse.feature.updater.UpdateDeviceInfo
import ru.tinyops.android.multiverse.feature.updater.di.UpdaterCacheDir
import java.io.File
import javax.inject.Inject

/** Remembers the app version under which the update cache was last cleared. */
interface InstalledVersionMarker {
    fun storedVersion(): String?

    fun storeVersion(version: String)
}

/** [InstalledVersionMarker] over a preferences file. */
class PreferencesVersionMarker(
    private val preferences: android.content.SharedPreferences,
) : InstalledVersionMarker {
    override fun storedVersion(): String? = preferences.getString(KEY_VERSION, null)

    override fun storeVersion(version: String) {
        preferences.edit().putString(KEY_VERSION, version).apply()
    }

    private companion object {
        const val KEY_VERSION = "installed_version"
    }
}

/**
 * Clears downloaded APKs after the app was upgraded.
 *
 * The installer needs the file while it runs, so the cache is emptied on the first start
 * of a new version instead of right after handing the APK to the system.
 */
class UpdateCacheCleaner(
    private val updatesDir: File,
    private val installedVersion: String,
    private val marker: InstalledVersionMarker,
) {
    @Inject
    constructor(
        @UpdaterCacheDir updatesDir: File,
        device: UpdateDeviceInfo,
        marker: InstalledVersionMarker,
    ) : this(updatesDir, device.installedVersion, marker)

    /** Call once from application start. */
    fun onStartup() {
        if (marker.storedVersion() == installedVersion) {
            return
        }
        clear()
        marker.storeVersion(installedVersion)
    }

    /** Removes every file of the update cache. */
    fun clear() {
        updatesDir.listFiles()?.forEach { it.deleteRecursively() }
    }
}
