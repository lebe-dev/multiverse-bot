package ru.tinyops.android.multiverse.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemVerTest {
    @Test
    fun `parses a stable version`() {
        val version = SemVer.parse("0.16.0")

        assertEquals(0, version.major)
        assertEquals(16, version.minor)
        assertEquals(0, version.patch)
        assertTrue(version.isStable)
        assertEquals("0.16.0", version.toString())
    }

    @Test
    fun `parses a version with v prefix, prerelease and build metadata`() {
        val version = SemVer.parse("v0.17.0-beta.2+42")

        assertEquals(listOf("beta", "2"), version.prerelease)
        assertFalse(version.isStable)
        assertEquals("0.17.0-beta.2", version.toString())
    }

    @Test
    fun `rejects malformed versions`() {
        assertNull(SemVer.parseOrNull("0.17"))
        assertNull(SemVer.parseOrNull(""))
        assertNull(SemVer.parseOrNull("a.b.c"))
        assertNull(SemVer.parseOrNull("-1.0.0"))
        assertNull(SemVer.parseOrNull("vV1.2.3"))
        assertNull(SemVer.parseOrNull("1.2.3-"))
        assertNull(SemVer.parseOrNull("1.2.3-..."))
        assertNull(SemVer.parseOrNull("1.2.3-beta..1"))
        assertFailsWith<IllegalArgumentException> { SemVer.parse("1.2") }
    }

    @Test
    fun `version code of a stable release keeps the top rank`() {
        assertEquals(1_600_999, SemVer.parse("0.16.0").versionCode)
        assertEquals(999, SemVer.parse("0.0.0").versionCode)
    }

    @Test
    fun `version code orders prerelease stages below stable`() {
        val dev = SemVer.parse("0.17.0-dev.1").versionCode
        val alpha = SemVer.parse("0.17.0-alpha.1").versionCode
        val beta = SemVer.parse("0.17.0-beta.1").versionCode
        val rc = SemVer.parse("0.17.0-rc.1").versionCode
        val stable = SemVer.parse("0.17.0").versionCode

        assertTrue(dev < alpha)
        assertTrue(alpha < beta)
        assertTrue(beta < rc)
        assertTrue(rc < stable)
    }

    @Test
    fun `version code increases with prerelease number`() {
        assertTrue(SemVer.parse("0.17.0-beta.1").versionCode < SemVer.parse("0.17.0-beta.2").versionCode)
        assertTrue(SemVer.parse("0.17.0-rc.1").versionCode < SemVer.parse("0.17.0-rc.2").versionCode)
    }

    @Test
    fun `version code increases with core version`() {
        assertTrue(SemVer.parse("0.16.0").versionCode < SemVer.parse("0.17.0-beta.1").versionCode)
        assertTrue(SemVer.parse("0.17.0").versionCode < SemVer.parse("0.17.1").versionCode)
        assertTrue(SemVer.parse("0.17.9").versionCode < SemVer.parse("0.18.0").versionCode)
        assertTrue(SemVer.parse("0.99.99").versionCode < SemVer.parse("1.0.0").versionCode)
    }

    @Test
    fun `comparison follows semantic version precedence`() {
        val ordered =
            listOf(
                "0.16.0",
                "0.17.0-alpha.1",
                "0.17.0-alpha.2",
                "0.17.0-beta.1",
                "0.17.0-beta.2",
                "0.17.0-rc.1",
                "0.17.0",
                "0.18.0",
            ).map(SemVer::parse)

        ordered.zipWithNext().forEach { (left, right) ->
            assertTrue(left < right, "$left should be lower than $right")
        }
    }
}
