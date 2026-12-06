package ru.tinyops.android.multiverse.core.domain

import java.time.Instant

/** Single error or warning entry kept for diagnostics export. */
data class DiagnosticLogEntry(
    val timestamp: Instant,
    val level: String,
    val tag: String,
    val message: String,
    val errorType: String? = null,
)

/** Stores recent non-fatal errors and warnings for the diagnostics log. */
interface DiagnosticLogStore {
    fun record(entry: DiagnosticLogEntry)

    fun recentEntries(): List<DiagnosticLogEntry>

    companion object {
        val EMPTY: DiagnosticLogStore =
            object : DiagnosticLogStore {
                override fun record(entry: DiagnosticLogEntry) = Unit

                override fun recentEntries(): List<DiagnosticLogEntry> = emptyList()
            }
    }
}
