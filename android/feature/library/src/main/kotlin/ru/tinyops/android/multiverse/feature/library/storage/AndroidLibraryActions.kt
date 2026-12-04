package ru.tinyops.android.multiverse.feature.library.storage

import android.content.Intent
import android.net.Uri
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import javax.inject.Inject
import javax.inject.Singleton

/** User initiated actions available from the library screen. */
interface LibraryActions {
    suspend fun saveToGallery(media: DownloadedMedia): ExportResult

    fun share(
        items: List<DownloadedMedia>,
        includeCaption: Boolean,
    ): Intent

    fun share(
        media: DownloadedMedia,
        includeCaption: Boolean,
    ): Intent = share(listOf(media), includeCaption)

    fun openOriginal(media: DownloadedMedia): Intent

    fun openExternally(media: DownloadedMedia): Intent
}

@Singleton
class AndroidLibraryActions
    @Inject
    constructor(
        private val exporter: MediaGalleryExporter,
        private val sharer: MediaShareIntentFactory,
        private val viewer: MediaViewIntentFactory,
    ) : LibraryActions {
        override suspend fun saveToGallery(media: DownloadedMedia): ExportResult = exporter.export(media)

        override fun share(
            items: List<DownloadedMedia>,
            includeCaption: Boolean,
        ): Intent = sharer.create(items, includeCaption)

        override fun openOriginal(media: DownloadedMedia): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(media.sourceUrl))

        override fun openExternally(media: DownloadedMedia): Intent = viewer.create(media)
    }
