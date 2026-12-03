package ru.tinyops.android.multiverse.feature.library.storage

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Creates a content URI for a library file. */
fun interface MediaFileUriProvider {
    fun uriFor(file: File): Uri
}

@Singleton
class FileProviderUriProvider
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : MediaFileUriProvider {
        private val appContext: Context = context.applicationContext
        private val authority = "${appContext.packageName}.fileprovider"

        override fun uriFor(file: File): Uri = FileProvider.getUriForFile(appContext, authority, file)
    }

/** Builds the ACTION_SEND intent for a library item. */
fun interface MediaShareIntentFactory {
    fun create(
        media: DownloadedMedia,
        includeCaption: Boolean,
    ): Intent
}

@Singleton
class MediaSharer
    @Inject
    constructor(
        private val uriProvider: MediaFileUriProvider,
    ) : MediaShareIntentFactory {
        override fun create(
            media: DownloadedMedia,
            includeCaption: Boolean,
        ): Intent {
            val uri = uriProvider.uriFor(File(media.filePath))
            return Intent(Intent.ACTION_SEND).apply {
                type = MediaMime.typeFor(media)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(media.title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (includeCaption && media.title.isNotBlank()) {
                    putExtra(Intent.EXTRA_TEXT, media.title)
                }
            }
        }
    }
