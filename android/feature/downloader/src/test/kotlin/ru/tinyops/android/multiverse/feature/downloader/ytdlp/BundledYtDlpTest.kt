package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.feature.downloader.R
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BundledYtDlpTest {
    @Test
    fun `bundled package matches the declared version`() {
        val context = RuntimeEnvironment.getApplication()
        val packageFile = File.createTempFile("ytdlp-bundle", ".zip")
        try {
            context.resources.openRawResource(R.raw.ytdlp).use { input ->
                packageFile.outputStream().use(input::copyTo)
            }
            ZipFile(packageFile).use { zip ->
                val entry = checkNotNull(zip.getEntry("yt_dlp/version.py")) { "missing yt_dlp version" }
                val versionLine =
                    zip.getInputStream(entry)
                        .bufferedReader()
                        .readLines()
                        .first { it.startsWith("__version__") }
                val version = versionLine.substringAfter('\'').substringBefore('\'')
                assertEquals(BUNDLED_YTDLP_VERSION, version)
            }
        } finally {
            packageFile.delete()
        }
    }
}
