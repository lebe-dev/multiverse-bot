package ru.tinyops.android.multiverse.feature.settings.backup

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.ExportCodec
import ru.tinyops.android.multiverse.core.domain.ExportData
import ru.tinyops.android.multiverse.core.domain.SettingsExport
import ru.tinyops.android.multiverse.core.domain.YoutubeSubExport
import ru.tinyops.android.multiverse.core.usecase.transfer.TransferService
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class BackupDocumentManagerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val uri: Uri = Uri.parse("content://test/backup.json")
    private val clock: Clock = Clock.fixed(Instant.parse("2026-03-01T12:00:00Z"), ZoneOffset.UTC)
    private val subscriptions = BackupSubscriptionStore()
    private val transfer =
        TransferService(
            subscriptions = subscriptions,
            stories = BackupStoryStore(),
            posts = BackupPostStore(),
            settings = BackupSettingsRepository(),
            youtubeFeed = backupYoutubeFeed,
            storyFetcher = BackupStoryFetcher,
            postFetcher = BackupPostFetcher,
            clock = clock,
        )
    private val manager =
        BackupDocumentManager(
            contentResolver = context.contentResolver,
            transfer = transfer,
            clock = clock,
            ioDispatcher = UnconfinedTestDispatcher(),
        )

    @Test
    fun `default file name carries the date`() {
        assertEquals("multiverse-backup-20260301.json", manager.defaultFileName())
    }

    @Test
    fun `picker contracts accept json documents`() {
        assertEquals("application/json", BackupDocumentManager.JSON_MIME_TYPE)
        assertTrue("text/plain" in manager.openMimeTypes)
    }

    @Test
    fun `export writes the transfer document`() =
        runTest {
            subscriptions.addSubscription("UC123", "Channel A")
            val output = ByteArrayOutputStream()
            shadowOf(context.contentResolver).registerOutputStream(uri, output)

            manager.exportTo(uri)

            val document = ExportCodec.decode(output.toString(Charsets.UTF_8.name()))
            assertEquals(listOf(YoutubeSubExport("UC123", "Channel A")), document.youtubeSubscriptions)
        }

    @Test
    fun `import applies the picked document`() =
        runTest {
            val document =
                ExportData(
                    version = 1,
                    exportedAt = "2026-03-01T12:00:00Z",
                    youtubeSubscriptions = listOf(YoutubeSubExport("UC456", "Channel B")),
                    settings = SettingsExport("1080p", false),
                )
            val json = ExportCodec.encode(document)
            shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(json.toByteArray()))

            val result = manager.importFrom(uri)

            assertEquals(1, result.youtubeAdded)
            assertTrue(result.settingsApplied)
            assertEquals(listOf("UC456"), subscriptions.subscriptions().map { it.channelId })
        }

    @Test
    fun `import rejects a document above the size limit`() =
        runTest {
            val oversized = ByteArray(BackupDocumentManager.MAX_BACKUP_BYTES + 1) { ' '.code.toByte() }
            shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(oversized))

            assertBackupDocumentFailure { manager.importFrom(uri) }
        }

    @Test
    fun `import fails when the document cannot be read`() =
        runTest {
            val failing =
                object : java.io.InputStream() {
                    override fun read(): Int = throw java.io.IOException("boom")
                }
            shadowOf(context.contentResolver).registerInputStream(uri, failing)

            assertBackupDocumentFailure { manager.importFrom(uri) }
        }

    private suspend fun assertBackupDocumentFailure(block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("expected BackupDocumentException, got $error", error is BackupDocumentException)
    }
}
