package ru.tinyops.android.multiverse.feature.downloader.detector

import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.platformGate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Detects platforms with the current settings, so a disabled Instagram toggle also hides
 * shared Instagram links from the quick actions.
 */
@Singleton
class SharedLinkDetector
    @Inject
    constructor(
        private val settings: SettingsRepository,
    ) {
        suspend fun current(): PlatformDetector = RegexPlatformDetector(platformGate(settings.current()))

        suspend fun detect(url: String): Platform = current().detect(url)

        /** First URL in [text] that belongs to an enabled platform, or null. */
        suspend fun firstSupportedUrl(text: String): String? = SharedTextUrlExtractor.firstSupportedUrl(text, current())
    }
