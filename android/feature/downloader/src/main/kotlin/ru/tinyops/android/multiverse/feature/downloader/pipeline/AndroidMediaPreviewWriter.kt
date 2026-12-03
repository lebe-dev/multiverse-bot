package ru.tinyops.android.multiverse.feature.downloader.pipeline

import ru.tinyops.android.multiverse.core.usecase.download.MediaPreviewWriter
import ru.tinyops.android.multiverse.feature.downloader.probe.AndroidMediaProber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Writes the library thumbnail with the same retriever the probe uses. */
@Singleton
class AndroidMediaPreviewWriter
    @Inject
    constructor(
        private val prober: AndroidMediaProber,
    ) : MediaPreviewWriter {
        override suspend fun writeThumbnail(
            videoPath: String,
            directory: File,
        ): File? = prober.writeThumbnail(videoPath, directory)
    }
