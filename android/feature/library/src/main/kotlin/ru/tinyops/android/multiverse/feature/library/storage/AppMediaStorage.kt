@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.library.storage

import android.content.Context
import android.os.Environment
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.usecase.download.CommittedItem
import ru.tinyops.android.multiverse.core.usecase.download.DownloadStorage
import ru.tinyops.android.multiverse.core.usecase.download.StagedItem
import ru.tinyops.android.multiverse.core.usecase.retention.LibraryFileStore
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-private storage for downloaded media.
 *
 * Finished items live in `library/<item_id>/`; unfinished downloads use
 * `cacheDir/work/<job_id>/` and are moved into the library on commit.
 */
@Singleton
class AppMediaStorage
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : LibraryFileStore, DownloadStorage {
        private val appContext: Context = context.applicationContext

        /** Root of the temporary library. */
        val libraryRoot: File = resolveLibraryRoot()

        private val workRoot: File = File(appContext.cacheDir, WORK_DIRECTORY)

        init {
            libraryRoot.mkdirs()
            File(libraryRoot, NOMEDIA_FILE).takeIf { !it.exists() }?.createNewFile()
        }

        /** Scratch directory for a download job. */
        override fun scratchDirectory(jobId: String): File = File(workRoot, safeSegment(jobId)).apply { mkdirs() }

        /** Deletes the scratch directory of a job. */
        override fun clearScratch(jobId: String) {
            File(workRoot, safeSegment(jobId)).deleteRecursively()
        }

        /** Directory that owns a finished library item. */
        fun libraryDirectory(itemId: String): File = File(libraryRoot, safeSegment(itemId))

        fun fileFor(
            itemId: String,
            name: String,
        ): File = File(libraryDirectory(itemId), safeFileName(name))

        /**
         * Moves finished files from the job scratch directory into the item directory.
         * Every file move is atomic when the file system supports it.
         */
        fun commitItem(
            jobId: String,
            itemId: String,
            files: List<File>,
        ): List<File> {
            val target = libraryDirectory(itemId).apply { mkdirs() }
            val committed =
                files.map { source ->
                    require(source.exists()) { "missing file to commit: ${source.name}" }
                    val destination = File(target, safeFileName(source.name))
                    moveFile(source, destination)
                    destination
                }
            clearScratch(jobId)
            return committed
        }

        override fun commitItems(
            jobId: String,
            items: List<StagedItem>,
        ): List<CommittedItem> {
            val createdDirs = mutableListOf<File>()
            try {
                val committed =
                    items.map { item ->
                        val target = libraryDirectory(item.itemId).apply { mkdirs() }
                        createdDirs += target
                        item.extraFiles.forEach { moveInto(it, target) }
                        CommittedItem(
                            itemId = item.itemId,
                            mediaFile = moveInto(item.mediaFile, target),
                            thumbFile = item.thumbFile?.let { moveInto(it, target) },
                        )
                    }
                clearScratch(jobId)
                return committed
            } catch (error: Throwable) {
                createdDirs.forEach { it.deleteRecursively() }
                throw error
            }
        }

        private fun moveInto(
            source: File,
            target: File,
        ): File {
            require(source.exists()) { "missing file to commit: ${source.name}" }
            val destination = File(target, safeFileName(source.name))
            moveFile(source, destination)
            return destination
        }

        override fun exists(path: String): Boolean = File(path).exists()

        override fun deleteFiles(paths: Collection<String>): Int {
            var removed = 0
            paths.forEach { path ->
                val file = File(path)
                if (file.exists() && file.delete()) removed++
            }
            return removed
        }

        override fun deleteItemDirectory(itemId: String): Boolean = libraryDirectory(itemId).deleteRecursively()

        override fun sweepScratch(olderThan: Instant): Int {
            val cutoff = olderThan.toEpochMilli()
            val directories = workRoot.listFiles()?.filter { it.isDirectory }.orEmpty()
            var removed = 0
            directories.forEach { directory ->
                if (directory.lastModified() < cutoff && directory.deleteRecursively()) removed++
            }
            return removed
        }

        private fun resolveLibraryRoot(): File {
            val external = appContext.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            val candidates =
                listOfNotNull(
                    external?.let { File(it, LIBRARY_DIRECTORY) },
                    File(appContext.filesDir, LIBRARY_DIRECTORY),
                )
            return candidates.firstOrNull { it.exists() || it.mkdirs() }
                ?: File(appContext.filesDir, LIBRARY_DIRECTORY).apply { mkdirs() }
        }

        private fun moveFile(
            source: File,
            destination: File,
        ) {
            try {
                Files.move(
                    source.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (error: AtomicMoveNotSupportedException) {
                moveWithFallback(source, destination)
            } catch (error: IOException) {
                moveWithFallback(source, destination)
            }
        }

        private fun moveWithFallback(
            source: File,
            destination: File,
        ) {
            source.copyTo(destination, overwrite = true)
            if (!source.delete()) source.deleteOnExit()
        }

        private fun safeSegment(value: String): String {
            val safe = value.replace(UNSAFE_SEGMENT, "_")
            return when {
                safe.isBlank() -> "item"
                safe == "." || safe == ".." -> "_$safe"
                else -> safe
            }
        }

        private fun safeFileName(value: String): String {
            val name = File(value).name.replace(UNSAFE_SEGMENT, "_")
            return when {
                name.isBlank() -> "file"
                name == "." || name == ".." -> "_$name"
                else -> name
            }
        }

        companion object {
            private const val LIBRARY_DIRECTORY = "library"
            private const val WORK_DIRECTORY = "work"
            private const val NOMEDIA_FILE = ".nomedia"
            private val UNSAFE_SEGMENT = Regex("[^A-Za-z0-9._-]")
        }
    }
