package ru.tinyops.android.multiverse.feature.updater

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import ru.tinyops.android.multiverse.core.datastore.UpdaterMetadata
import ru.tinyops.android.multiverse.core.datastore.UpdaterMetadataRepository
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.SemVer
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.feature.updater.release.GitHubRelease
import ru.tinyops.android.multiverse.feature.updater.release.ReleaseSelector
import java.time.Instant

/** In-memory ETag storage. */
class FakeUpdaterMetadataRepository(
    initial: UpdaterMetadata = UpdaterMetadata(),
) : UpdaterMetadataRepository {
    private val state = MutableStateFlow(initial)

    override val metadata: Flow<UpdaterMetadata> = state

    override suspend fun current(): UpdaterMetadata = state.value

    override suspend fun update(
        etag: String?,
        lastCheckedAt: Instant?,
    ) {
        state.value = UpdaterMetadata(etag, lastCheckedAt)
    }
}

/** In-memory settings storage. */
class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<AppSettings> = state

    override suspend fun current(): AppSettings = state.value

    override suspend fun update(settings: AppSettings) {
        state.value = settings
    }
}

fun release(
    tag: String,
    draft: Boolean = false,
    prerelease: Boolean = false,
    assets: List<ReleaseAsset> = androidAssets(tag),
    body: String = "notes for $tag",
    title: String = "Release $tag",
): GitHubRelease =
    GitHubRelease(
        tagName = ReleaseSelector.TAG_PREFIX + tag,
        title = title,
        body = body,
        draft = draft,
        prerelease = prerelease,
        publishedAt = Instant.parse("2026-11-01T10:00:00Z"),
        assets = assets,
    )

fun androidAssets(
    tag: String,
    abis: List<String> = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "universal"),
    withChecksums: Boolean = true,
    apkVersion: String = tag,
): List<ReleaseAsset> {
    val version = apkVersion.removePrefix("v")
    val apks =
        abis.map { abi ->
            asset(
                name = "multiverse-android-$version-$abi.apk",
                url = "https://example.test/download/$version-$abi.apk",
            )
        }
    val checksums =
        if (withChecksums) {
            listOf(
                asset(
                    "multiverse-android-$version-checksums.txt",
                    "https://example.test/download/$version-checksums.txt",
                ),
            )
        } else {
            emptyList()
        }
    return apks + checksums
}

fun asset(
    name: String,
    url: String = "https://example.test/download/$name",
    size: Long = 1024,
): ReleaseAsset = ReleaseAsset(name = name, url = url, sizeBytes = size)

fun updateOf(
    version: String = "0.17.0",
    apkName: String = "multiverse-android-$version-arm64-v8a.apk",
): AvailableUpdate =
    AvailableUpdate(
        version = SemVer.parse(version),
        title = "Release $version",
        releaseNotes = "notes for $version",
        prerelease = !SemVer.parse(version).isStable,
        apk = asset(apkName),
        checksums = asset("multiverse-android-$version-checksums.txt"),
        publishedAt = Instant.parse("2026-11-01T10:00:00Z"),
    )
