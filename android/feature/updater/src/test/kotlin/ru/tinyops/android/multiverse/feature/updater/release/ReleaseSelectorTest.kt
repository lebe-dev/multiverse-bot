package ru.tinyops.android.multiverse.feature.updater.release

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.SemVer
import ru.tinyops.android.multiverse.feature.updater.androidAssets
import ru.tinyops.android.multiverse.feature.updater.asset
import ru.tinyops.android.multiverse.feature.updater.release

class ReleaseSelectorTest {
    private val arm64Device = listOf("arm64-v8a", "armeabi-v7a", "armeabi")
    private val installed = SemVer.parse("0.16.0")

    @Test
    fun `picks the highest version above the installed one`() {
        val releases = listOf(release("0.16.0"), release("0.18.0"), release("0.17.0"))

        val update = ReleaseSelector.select(releases, installed, arm64Device, includePrereleases = false)

        assertEquals(SemVer.parse("0.18.0"), update?.version)
    }

    @Test
    fun `ignores drafts`() {
        val releases = listOf(release("0.18.0", draft = true), release("0.17.0"))

        val update = ReleaseSelector.select(releases, installed, arm64Device, includePrereleases = true)

        assertEquals(SemVer.parse("0.17.0"), update?.version)
    }

    @Test
    fun `returns nothing when every release is already installed`() {
        val releases = listOf(release("0.16.0"), release("0.15.0"))

        assertNull(ReleaseSelector.select(releases, installed, arm64Device, includePrereleases = true))
    }

    @Test
    fun `stable channel ignores prerelease flags and prerelease versions`() {
        val flagged = release("0.18.0", prerelease = true)
        val taggedOnly = release("0.17.1-beta.2", prerelease = false)

        val update =
            ReleaseSelector.select(
                listOf(flagged, taggedOnly),
                installed,
                arm64Device,
                includePrereleases = false,
            )

        assertNull(update)
    }

    @Test
    fun `beta channel accepts prereleases and still prefers the newest`() {
        val releases =
            listOf(
                release("0.17.0"),
                release("0.18.0-beta.1", prerelease = true),
                release("0.18.0-rc.1", prerelease = true),
            )

        val update = ReleaseSelector.select(releases, installed, arm64Device, includePrereleases = true)

        assertEquals(SemVer.parse("0.18.0-rc.1"), update?.version)
        assertTrue(update?.isBeta == true)
    }

    @Test
    fun `prerelease ordering follows semver`() {
        val releases =
            listOf(
                release("0.17.0-beta.1", prerelease = true),
                release("0.17.0-beta.2", prerelease = true),
                release("0.17.0-rc.1", prerelease = true),
            )

        val beta2 = ReleaseSelector.select(releases, installed, arm64Device, includePrereleases = true)
        assertEquals(SemVer.parse("0.17.0-rc.1"), beta2?.version)

        val withoutRc = releases.filterNot { it.tagName.contains("rc") }
        val beta = ReleaseSelector.select(withoutRc, installed, arm64Device, includePrereleases = true)
        assertEquals(SemVer.parse("0.17.0-beta.2"), beta?.version)
    }

    @Test
    fun `stable release outranks its own prerelease`() {
        val releases = listOf(release("0.17.0-beta.2", prerelease = true), release("0.17.0"))

        val update = ReleaseSelector.select(releases, installed, arm64Device, includePrereleases = true)

        assertEquals(SemVer.parse("0.17.0"), update?.version)
    }

    @Test
    fun `skips releases without the android tag prefix`() {
        val botTagged = release("0.18.0").copy(tagName = "0.18.0")

        assertNull(ReleaseSelector.select(listOf(botTagged), installed, arm64Device, includePrereleases = false))
    }

    @Test
    fun `skips releases without an android apk`() {
        val botOnly = release("0.18.0", assets = listOf(asset("multiverse-bot-linux-amd64")))
        val android = release("0.17.0")

        val update =
            ReleaseSelector.select(
                listOf(botOnly, android),
                installed,
                arm64Device,
                includePrereleases = false,
            )

        assertEquals(SemVer.parse("0.17.0"), update?.version)
    }

    @Test
    fun `skips releases without checksums`() {
        val unverifiable = release("0.18.0", assets = androidAssets("0.18.0", withChecksums = false))
        val verifiable = release("0.17.0")

        val update =
            ReleaseSelector.select(listOf(unverifiable, verifiable), installed, arm64Device, includePrereleases = false)

        assertEquals(SemVer.parse("0.17.0"), update?.version)
    }

    @Test
    fun `skips assets that do not match the tag version`() {
        val mismatched = release("0.18.0", assets = androidAssets("0.18.0", apkVersion = "0.16.0"))

        assertNull(ReleaseSelector.select(listOf(mismatched), installed, arm64Device, includePrereleases = false))
    }

    @Test
    fun `strips the leading v from tags and asset names`() {
        val update =
            ReleaseSelector.select(
                listOf(release("v0.17.0", assets = androidAssets("0.17.0"))),
                installed,
                arm64Device,
                includePrereleases = false,
            )

        assertEquals(SemVer.parse("0.17.0"), update?.version)
        assertEquals("multiverse-android-0.17.0-arm64-v8a.apk", update?.apk?.name)
    }

    @Test
    fun `prefers the first supported abi of the device`() {
        val release = release("0.17.0")

        val update = ReleaseSelector.select(listOf(release), installed, arm64Device, includePrereleases = false)

        assertEquals("arm64-v8a", abiOf(update?.apk?.name))
    }

    @Test
    fun `falls back to armeabi-v7a when arm64 is not published`() {
        val release = release("0.17.0", assets = androidAssets("0.17.0", abis = listOf("armeabi-v7a", "universal")))

        val update =
            ReleaseSelector.select(listOf(release), installed, arm64Device, includePrereleases = false)

        assertEquals("armeabi-v7a", abiOf(update?.apk?.name))
    }

    @Test
    fun `falls back to the universal apk when no device abi is published`() {
        val release = release("0.17.0", assets = androidAssets("0.17.0", abis = listOf("universal")))

        val update = ReleaseSelector.select(listOf(release), installed, listOf("x86"), includePrereleases = false)

        assertEquals("universal", abiOf(update?.apk?.name))
    }

    @Test
    fun `rejects a published abi the device cannot run without universal fallback`() {
        val release = release("0.17.0", assets = androidAssets("0.17.0", abis = listOf("x86_64")))

        assertNull(
            ReleaseSelector.select(listOf(release), installed, listOf("armeabi-v7a"), includePrereleases = false),
        )
    }

    private fun abiOf(name: String?): String? =
        listOf("arm64-v8a", "armeabi-v7a", "x86_64", "universal").firstOrNull { abi ->
            name?.endsWith("-$abi.apk") == true
        }
}
