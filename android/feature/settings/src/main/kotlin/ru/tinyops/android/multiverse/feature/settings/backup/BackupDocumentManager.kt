package ru.tinyops.android.multiverse.feature.settings.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.ImportResult
import ru.tinyops.android.multiverse.core.usecase.transfer.TransferService
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Thrown when the picked backup document cannot be read or written. */
class BackupDocumentException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Exports and imports backup documents through the Storage Access Framework.
 *
 * The document is streamed on demand, so no storage permission is required.
 */
class BackupDocumentManager(
    private val contentResolver: ContentResolver,
    private val transfer: TransferService,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Launch argument for [createDocumentContract]. */
    fun defaultFileName(): String = "multiverse-backup-${FILE_DATE.format(LocalDate.now(clock))}.json"

    /** Picks the export destination. */
    val createDocumentContract: ActivityResultContracts.CreateDocument =
        ActivityResultContracts.CreateDocument(JSON_MIME_TYPE)

    /** Picks an existing backup document. */
    val openDocumentContract: ActivityResultContracts.OpenDocument = ActivityResultContracts.OpenDocument()

    /** Launch argument for [openDocumentContract]. */
    val openMimeTypes: Array<String> = arrayOf(JSON_MIME_TYPE, TEXT_MIME_TYPE)

    /** Writes the current subscriptions and settings to [uri]. */
    @Suppress("ThrowsCount")
    suspend fun exportTo(uri: Uri) {
        val payload = transfer.exportJson()
        withContext(ioDispatcher) {
            try {
                val stream =
                    contentResolver.openOutputStream(uri, WRITE_MODE)
                        ?: throw BackupDocumentException("cannot open the backup document for writing")
                stream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            } catch (error: IOException) {
                throw BackupDocumentException("cannot write the backup document", error)
            } catch (error: SecurityException) {
                throw BackupDocumentException("cannot write the backup document", error)
            }
        }
    }

    /** Reads [uri] and imports its subscriptions and settings. */
    suspend fun importFrom(uri: Uri): ImportResult {
        val payload = withContext(ioDispatcher) { read(uri) }
        return transfer.importJson(payload)
    }

    @Suppress("ThrowsCount")
    private fun read(uri: Uri): String {
        val stream =
            try {
                contentResolver.openInputStream(uri)
                    ?: throw BackupDocumentException("cannot open the backup document")
            } catch (error: IOException) {
                throw BackupDocumentException("cannot read the backup document", error)
            } catch (error: SecurityException) {
                throw BackupDocumentException("cannot read the backup document", error)
            }
        val bytes =
            try {
                stream.use { readCapped(it) }
            } catch (error: IOException) {
                throw BackupDocumentException("cannot read the backup document", error)
            }
        return bytes.toString(Charsets.UTF_8)
    }

    private fun readCapped(stream: InputStream): ByteArray {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val output = ByteArrayOutputStream()
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            if (output.size() > MAX_BACKUP_BYTES) throw BackupDocumentException("backup document is too large")
        }
        return output.toByteArray()
    }

    companion object {
        const val JSON_MIME_TYPE: String = "application/json"

        const val TEXT_MIME_TYPE: String = "text/plain"

        /** Matches the import limit of the bot. */
        const val MAX_BACKUP_BYTES: Int = 1 shl 20

        private const val WRITE_MODE: String = "wt"

        private val FILE_DATE: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
    }
}
