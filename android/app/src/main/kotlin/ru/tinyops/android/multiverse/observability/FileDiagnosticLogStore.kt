package ru.tinyops.android.multiverse.observability

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.domain.DiagnosticLogEntry
import ru.tinyops.android.multiverse.core.domain.DiagnosticLogStore
import java.io.File
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists a bounded ring of recent errors and warnings in app-private storage.
 *
 * Each entry is stored as a single tab-separated line so it survives process death
 * and can be appended to the diagnostics export without extra serialization overhead.
 */
@Singleton
class FileDiagnosticLogStore internal constructor(
    private val logFile: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) : DiagnosticLogStore {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(File(context.filesDir, LOG_FILE_NAME))

    private val lock = Any()

    override fun record(entry: DiagnosticLogEntry) {
        synchronized(lock) {
            val entries = readLocked().toMutableList()
            entries += entry
            val trimmed =
                if (entries.size > maxEntries) {
                    entries.subList(entries.size - maxEntries, entries.size)
                } else {
                    entries
                }
            writeLocked(trimmed)
        }
    }

    override fun recentEntries(): List<DiagnosticLogEntry> = synchronized(lock) { readLocked() }

    private fun readLocked(): List<DiagnosticLogEntry> {
        if (!logFile.exists()) return emptyList()
        return logFile.readLines(Charsets.UTF_8).mapNotNull(::parseLine)
    }

    private fun writeLocked(entries: List<DiagnosticLogEntry>) {
        logFile.parentFile?.mkdirs()
        val content = entries.joinToString(separator = "\n", transform = ::formatLine)
        logFile.writeText(if (content.isEmpty()) "" else "$content\n", Charsets.UTF_8)
    }

    private fun formatLine(entry: DiagnosticLogEntry): String {
        val parts =
            listOf(
                entry.timestamp.toEpochMilli().toString(),
                sanitize(entry.level),
                sanitize(entry.tag),
                sanitize(entry.errorType.orEmpty()),
                sanitize(entry.message).take(MAX_MESSAGE_LENGTH),
            )
        return parts.joinToString("\t")
    }

    private fun parseLine(line: String): DiagnosticLogEntry? {
        if (line.isBlank()) return null
        val parts = line.split('\t', limit = 5)
        if (parts.size < 5) return null
        val epochMillis = parts[0].toLongOrNull() ?: return null
        return DiagnosticLogEntry(
            timestamp = Instant.ofEpochMilli(epochMillis),
            level = parts[1],
            tag = parts[2],
            errorType = parts[3].ifEmpty { null },
            message = parts[4],
        )
    }

    private fun sanitize(value: String): String = value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private companion object {
        const val LOG_FILE_NAME = "diagnostics-errors.log"
        const val DEFAULT_MAX_ENTRIES = 50
        const val MAX_MESSAGE_LENGTH = 500
    }
}
