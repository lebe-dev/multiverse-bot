package ru.tinyops.android.multiverse.observability

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DiagnosticLogEntry
import java.nio.file.Files
import java.time.Instant

class FileDiagnosticLogStoreTest {
    @Test
    fun `keeps only the most recent entries up to maxEntries`() {
        val dir = Files.createTempDirectory("diag-log-test").toFile()
        val file = dir.resolve("diagnostics.log")
        val store = FileDiagnosticLogStore(logFile = file, maxEntries = 2)

        store.record(DiagnosticLogEntry(Instant.ofEpochMilli(1000), "WARN", "TagA", "first", null))
        store.record(DiagnosticLogEntry(Instant.ofEpochMilli(2000), "ERROR", "TagB", "second\nline", "IOException"))
        store.record(DiagnosticLogEntry(Instant.ofEpochMilli(3000), "ERROR", "TagC", "third", "RateLimited"))

        val entries = store.recentEntries()
        assertEquals(2, entries.size)
        assertEquals("TagB", entries[0].tag)
        assertEquals("second line", entries[0].message)
        assertEquals("IOException", entries[0].errorType)
        assertEquals("TagC", entries[1].tag)
        assertEquals("RateLimited", entries[1].errorType)
    }
}
