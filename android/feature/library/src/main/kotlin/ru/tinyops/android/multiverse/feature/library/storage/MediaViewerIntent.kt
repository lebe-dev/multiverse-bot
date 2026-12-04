package ru.tinyops.android.multiverse.feature.library.storage

import android.content.ClipData
import android.content.Intent
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Builds the ACTION_VIEW intent that hands a library item to a system player. */
fun interface MediaViewIntentFactory {
    fun create(media: DownloadedMedia): Intent
}

@Singleton
class ExternalMediaViewer
    @Inject
    constructor(
        private val uriProvider: MediaFileUriProvider,
    ) : MediaViewIntentFactory {
        override fun create(media: DownloadedMedia): Intent {
            val uri = uriProvider.uriFor(File(media.filePath))
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, MediaMime.typeFor(media))
                clipData = ClipData.newRawUri(media.title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
