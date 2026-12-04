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

/** Builds the send intent for one or more library items. */
interface MediaShareIntentFactory {
    fun create(
        items: List<DownloadedMedia>,
        includeCaption: Boolean,
    ): Intent

    fun create(
        media: DownloadedMedia,
        includeCaption: Boolean,
    ): Intent = create(listOf(media), includeCaption)
}

@Singleton
class MediaSharer
    @Inject
    constructor(
        private val uriProvider: MediaFileUriProvider,
    ) : MediaShareIntentFactory {
        override fun create(
            items: List<DownloadedMedia>,
            includeCaption: Boolean,
        ): Intent {
            require(items.isNotEmpty()) { "nothing to share" }
            val uris = items.map { uriProvider.uriFor(File(it.filePath)) }
            val types = items.map(MediaMime::typeFor).distinct()
            val type = types.singleOrNull() ?: "*/*"
            val caption =
                items
                    .first()
                    .title
                    .takeIf { includeCaption && it.isNotBlank() }
            val clip =
                ClipData.newRawUri(items.first().title, uris.first()).apply {
                    uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
            val intent =
                if (uris.size == 1) {
                    Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris.single()) }
                } else {
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                    }
                }
            return intent.apply {
                this.type = type
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                caption?.let { putExtra(Intent.EXTRA_TEXT, it) }
            }
        }
    }
