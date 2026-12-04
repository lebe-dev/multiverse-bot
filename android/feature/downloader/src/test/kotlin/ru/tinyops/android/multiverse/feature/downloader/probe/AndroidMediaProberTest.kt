package ru.tinyops.android.multiverse.feature.downloader.probe

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidMediaProberTest {
    @Test
    fun `writes a thumbnail for a photo`() =
        runBlocking {
            val directory = Files.createTempDirectory("prober-test").toFile()
            try {
                val photo = File(directory, "photo.png")
                val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.RED)
                photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()

                val thumb = AndroidMediaProber().writeThumbnail(photo.absolutePath, File(directory, "preview"))

                assertNotNull(thumb)
                assertTrue(thumb!!.isFile)
                assertEquals("thumb.jpg", thumb.name)
                val decoded = BitmapFactory.decodeFile(thumb.absolutePath)
                assertNotNull(decoded)
                assertTrue(decoded.width <= 512)
                decoded.recycle()
            } finally {
                directory.deleteRecursively()
            }
        }
}
