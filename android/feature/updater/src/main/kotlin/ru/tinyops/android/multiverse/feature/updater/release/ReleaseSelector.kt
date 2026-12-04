package ru.tinyops.android.multiverse.feature.updater.release

import ru.tinyops.android.multiverse.core.domain.SemVer
import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate
import ru.tinyops.android.multiverse.feature.updater.ReleaseAsset

/**
 * Picks the newest installable release from the shared release feed.
 *
 * Android releases are tagged `android-<version>` so they never collide with bot tags.
 * Asset names follow `multiverse-android-<version>-<abi>.apk` and
 * `multiverse-android-<version>-checksums.txt`. A release without a checksum file is
 * skipped because its APK cannot be verified.
 */
object ReleaseSelector {
    /** ABIs the release pipeline publishes, in fallback order. */
    val PUBLISHED_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

    const val UNIVERSAL_ABI = "universal"

    /** Tags of releases published by the Android workflow. */
    const val TAG_PREFIX = "android-"

    private const val ASSET_PREFIX = "multiverse-android-"

    private const val CHECKSUMS_SUFFIX = "-checksums.txt"

    private val apkPattern =
        Regex(
            "^" + Regex.escape(ASSET_PREFIX) +
                "(?<version>.+)-(?<abi>" + PUBLISHED_ABIS.joinToString("|") + "|" +
                UNIVERSAL_ABI + ")\\.apk$",
        )

    /** Returns the highest eligible release that is newer than [installedVersion]. */
    fun select(
        releases: List<GitHubRelease>,
        installedVersion: SemVer,
        deviceAbis: List<String>,
        includePrereleases: Boolean,
    ): AvailableUpdate? =
        releases
            .mapNotNull { candidate(it, deviceAbis, includePrereleases) }
            .filter { it.version > installedVersion }
            .maxByOrNull { it.version }

    /** Converts one release into an installable update, or null when it does not qualify. */
    fun candidate(
        release: GitHubRelease,
        deviceAbis: List<String>,
        includePrereleases: Boolean,
    ): AvailableUpdate? {
        if (release.draft) {
            return null
        }
        if (!includePrereleases && release.prerelease) {
            return null
        }
        if (!release.tagName.startsWith(TAG_PREFIX)) {
            return null
        }
        val version = SemVer.parseOrNull(release.tagName.removePrefix(TAG_PREFIX)) ?: return null
        if (!includePrereleases && !version.isStable) {
            return null
        }
        val apkAssets = release.assets.mapNotNull { it.toApkCandidate(version) }
        val apk = chooseAsset(apkAssets, deviceAbis) ?: return null
        val checksums = release.assets.firstOrNull { it.isChecksumsFor(version) } ?: return null
        return AvailableUpdate(
            version = version,
            title = release.title,
            releaseNotes = release.body,
            prerelease = release.prerelease,
            apk = apk,
            checksums = checksums,
            publishedAt = release.publishedAt,
        )
    }

    private fun chooseAsset(
        candidates: List<Pair<String, ReleaseAsset>>,
        deviceAbis: List<String>,
    ): ReleaseAsset? {
        for (abi in deviceAbis) {
            candidates.firstOrNull { it.first == abi }?.let { return it.second }
        }
        return candidates.firstOrNull { it.first == UNIVERSAL_ABI }?.second
    }

    private fun ReleaseAsset.toApkCandidate(version: SemVer): Pair<String, ReleaseAsset>? {
        val match = apkPattern.matchEntire(name) ?: return null
        val assetVersion = SemVer.parseOrNull(match.groupValues[VERSION_GROUP]) ?: return null
        if (assetVersion != version) {
            return null
        }
        return match.groupValues[ABI_GROUP] to this
    }

    private fun ReleaseAsset.isChecksumsFor(version: SemVer): Boolean {
        if (!name.startsWith(ASSET_PREFIX) || !name.endsWith(CHECKSUMS_SUFFIX)) {
            return false
        }
        val rawVersion = name.removePrefix(ASSET_PREFIX).removeSuffix(CHECKSUMS_SUFFIX)
        return SemVer.parseOrNull(rawVersion) == version
    }

    private const val VERSION_GROUP = 1
    private const val ABI_GROUP = 2
}
