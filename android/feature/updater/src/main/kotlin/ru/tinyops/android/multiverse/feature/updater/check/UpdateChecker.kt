package ru.tinyops.android.multiverse.feature.updater.check

import ru.tinyops.android.multiverse.core.datastore.UpdaterMetadataRepository
import ru.tinyops.android.multiverse.core.domain.SemVer
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.feature.updater.UpdateCheckResult
import ru.tinyops.android.multiverse.feature.updater.UpdateDeviceInfo
import ru.tinyops.android.multiverse.feature.updater.UpdateError
import ru.tinyops.android.multiverse.feature.updater.release.GitHubReleaseClient
import ru.tinyops.android.multiverse.feature.updater.release.ReleaseSelector
import java.time.Clock
import javax.inject.Inject

/** Release channels of the updater. */
enum class UpdateChannel(
    val key: String,
) {
    STABLE("stable"),
    BETA("beta"),
}

/** Performs a release check. */
fun interface UpdateCheck {
    suspend fun check(): UpdateCheckResult
}

/**
 * Checks the shared release feed and resolves the newest update for this device.
 *
 * The persisted ETag is scoped to the channel it was recorded on, so switching the beta
 * channel forces a fresh request instead of hiding releases behind a 304 answer.
 */
class UpdateChecker(
    private val client: GitHubReleaseClient,
    private val metadata: UpdaterMetadataRepository,
    private val settingsRepository: SettingsRepository,
    private val device: UpdateDeviceInfo,
    private val clock: Clock = Clock.systemUTC(),
) : UpdateCheck {
    @Inject
    constructor(
        client: GitHubReleaseClient,
        metadata: UpdaterMetadataRepository,
        settingsRepository: SettingsRepository,
        device: UpdateDeviceInfo,
    ) : this(client, metadata, settingsRepository, device, Clock.systemUTC())

    override suspend fun check(): UpdateCheckResult {
        val settings = settingsRepository.current()
        val checkedAt = clock.instant()
        val installed =
            SemVer.parseOrNull(device.installedVersion)
                ?: return UpdateCheckResult.Failed(
                    UpdateError.InvalidResponse("invalid installed version ${device.installedVersion}"),
                    checkedAt,
                )
        val channel = if (settings.betaChannelEnabled) UpdateChannel.BETA else UpdateChannel.STABLE
        val cached = metadata.current()
        val etag = FeedEtag.etagFor(cached.etag, channel)
        return try {
            val feed = client.fetch(etag)
            val now = clock.instant()
            if (feed.notModified) {
                metadata.update(cached.etag, now)
                return UpdateCheckResult.UpToDate(now)
            }
            val update =
                ReleaseSelector.select(
                    releases = feed.releases,
                    installedVersion = installed,
                    deviceAbis = device.supportedAbis,
                    includePrereleases = settings.betaChannelEnabled,
                )
            if (update != null) {
                // Do not cache the ETag while an update is pending; otherwise a 304 on a
                // follow-up check (such as tapping the update notification) would report UpToDate.
                metadata.update(null, now)
                UpdateCheckResult.Available(update, now)
            } else {
                metadata.update(FeedEtag.encode(channel, feed.etag), now)
                UpdateCheckResult.UpToDate(now)
            }
        } catch (error: UpdateError) {
            UpdateCheckResult.Failed(error, clock.instant())
        }
    }
}

/** Stores the feed ETag together with the channel it belongs to. */
internal object FeedEtag {
    private const val SEPARATOR = ';'

    fun encode(
        channel: UpdateChannel,
        etag: String?,
    ): String? = etag?.let { "${channel.key}$SEPARATOR$it" }

    fun etagFor(
        stored: String?,
        channel: UpdateChannel,
    ): String? {
        val prefix = "${channel.key}$SEPARATOR"
        return stored?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotEmpty() }
    }
}
