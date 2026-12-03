package ru.tinyops.android.multiverse.core.usecase.retention

import java.time.Instant

/**
 * File operations that retention needs from the library storage.
 *
 * The implementation lives in the Android storage layer; this interface keeps the
 * retention rules testable without a Context or a real file system.
 */
interface LibraryFileStore {
    /** True when the given absolute path exists. */
    fun exists(path: String): Boolean

    /** Deletes every existing path and returns the number of removed files. */
    fun deleteFiles(paths: Collection<String>): Int

    /** Deletes the directory that owns an item and returns true when it was removed. */
    fun deleteItemDirectory(itemId: String): Boolean

    /** Removes scratch directories older than the cutoff and returns the removed count. */
    fun sweepScratch(olderThan: Instant): Int
}
