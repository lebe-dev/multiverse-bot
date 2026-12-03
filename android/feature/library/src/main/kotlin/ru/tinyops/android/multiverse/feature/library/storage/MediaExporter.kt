@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.library.storage

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.MediaType
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Outcome of saving a library item to the system gallery. */
sealed interface ExportResult {
    data class Exported(
        val uri: Uri,
        val displayName: String,
    ) : ExportResult

    /** API 26-28 needs WRITE_EXTERNAL_STORAGE before the export can run. */
    data object PermissionRequired : ExportResult

    data object SourceMissing : ExportResult

    data class Failed(
        val reason: String,
    ) : ExportResult
}

/** Saves library items to the public gallery. */
fun interface MediaGalleryExporter {
    suspend fun export(media: DownloadedMedia): ExportResult
}

@Singleton
class MediaExporter
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val library: MediaLibraryStore,
    ) : MediaGalleryExporter {
        private val appContext: Context = context.applicationContext

        override suspend fun export(media: DownloadedMedia): ExportResult =
            withContext(Dispatchers.IO) {
                val source = File(media.filePath)
                if (!source.exists()) return@withContext ExportResult.SourceMissing
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasLegacyWritePermission()) {
                    return@withContext ExportResult.PermissionRequired
                }
                val target = targetFor(media)
                val name = displayName(media, source, target.mimeType)
                val uri =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        insertIntoMediaStore(source, name, target)
                    } else {
                        insertIntoPublicDirectory(source, name, target)
                    }
                if (uri == null) {
                    ExportResult.Failed("could not write to the gallery")
                } else {
                    library.markExportedToGallery(media.id)
                    ExportResult.Exported(uri, name)
                }
            }

        private fun hasLegacyWritePermission(): Boolean =
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED

        @Suppress("DEPRECATION")
        private fun insertIntoPublicDirectory(
            source: File,
            name: String,
            target: ExportTarget,
        ): Uri? {
            val directory =
                File(
                    Environment.getExternalStoragePublicDirectory(target.publicDirectory),
                    MULTIVERSE_DIRECTORY,
                )
            if (!directory.exists() && !directory.mkdirs()) return null
            val destination = uniqueFile(directory, name)
            return try {
                source.copyTo(destination, overwrite = false)
                MediaScannerConnection.scanFile(
                    appContext,
                    arrayOf(destination.absolutePath),
                    arrayOf(target.mimeType),
                    null,
                )
                Uri.fromFile(destination)
            } catch (error: Exception) {
                null
            }
        }

        private fun insertIntoMediaStore(
            source: File,
            name: String,
            target: ExportTarget,
        ): Uri? {
            val resolver = appContext.contentResolver
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, target.mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, target.relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            val uri = resolver.insert(target.collection, values) ?: return null
            return try {
                val output =
                    resolver.openOutputStream(uri) ?: throw IOException("no output stream for $uri")
                output.use { stream ->
                    source.inputStream().use { input -> input.copyTo(stream) }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                uri
            } catch (error: Exception) {
                resolver.delete(uri, null, null)
                null
            }
        }

        internal fun targetFor(media: DownloadedMedia): ExportTarget {
            val mimeType = media.mimeType?.takeIf { it.isNotBlank() } ?: MediaMime.typeFor(media)
            val isPicture =
                media.mediaType == MediaType.PHOTO ||
                    (media.mediaType == MediaType.ANIMATION && mimeType.startsWith("image/"))
            return when {
                isPicture ->
                    ExportTarget(
                        collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        relativePath = "${Environment.DIRECTORY_PICTURES}/$MULTIVERSE_DIRECTORY",
                        publicDirectory = Environment.DIRECTORY_PICTURES,
                        mimeType = mimeType,
                    )
                media.mediaType == MediaType.AUDIO ->
                    ExportTarget(
                        collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        relativePath = "${Environment.DIRECTORY_MUSIC}/$MULTIVERSE_DIRECTORY",
                        publicDirectory = Environment.DIRECTORY_MUSIC,
                        mimeType = mimeType,
                    )
                else ->
                    ExportTarget(
                        collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        relativePath = "${Environment.DIRECTORY_MOVIES}/$MULTIVERSE_DIRECTORY",
                        publicDirectory = Environment.DIRECTORY_MOVIES,
                        mimeType = mimeType,
                    )
            }
        }

        private fun displayName(
            media: DownloadedMedia,
            source: File,
            mimeType: String,
        ): String {
            val extension = source.extension.ifBlank { extensionFor(mimeType) }
            val fallback = source.nameWithoutExtension
            val base =
                media.title
                    .ifBlank { fallback }
                    .replace(UNSAFE_NAME, " ")
                    .trim()
                    .removeSuffix(".$extension")
                    .take(MAX_NAME_LENGTH)
                    .ifBlank { "media" }
            return "$base.$extension"
        }

        private fun extensionFor(mimeType: String): String =
            when {
                mimeType.contains("gif") -> "gif"
                mimeType.startsWith("image/") -> "jpg"
                mimeType.startsWith("audio/") -> "m4a"
                else -> "mp4"
            }

        private fun uniqueFile(
            directory: File,
            name: String,
        ): File {
            var candidate = File(directory, name)
            val extension = name.substringAfterLast('.', missingDelimiterValue = "")
            val base = name.removeSuffix(if (extension.isEmpty()) "" else ".$extension")
            var index = 1
            while (candidate.exists()) {
                val suffix = if (extension.isEmpty()) "" else ".$extension"
                candidate = File(directory, "$base ($index)$suffix")
                index++
            }
            return candidate
        }

        internal data class ExportTarget(
            val collection: Uri,
            val relativePath: String,
            val publicDirectory: String,
            val mimeType: String,
        )

        companion object {
            private const val MULTIVERSE_DIRECTORY = "Multiverse"
            private const val MAX_NAME_LENGTH = 80
            private val UNSAFE_NAME = Regex("[^A-Za-z0-9 ._-]")
        }
    }
