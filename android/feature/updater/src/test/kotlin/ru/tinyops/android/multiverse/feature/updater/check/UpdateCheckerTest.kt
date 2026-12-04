package ru.tinyops.android.multiverse.feature.updater.check

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.datastore.UpdaterMetadata
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.SemVer
import ru.tinyops.android.multiverse.feature.updater.FakeSettingsRepository
import ru.tinyops.android.multiverse.feature.updater.FakeUpdaterMetadataRepository
import ru.tinyops.android.multiverse.feature.updater.UpdateCheckResult
import ru.tinyops.android.multiverse.feature.updater.UpdateDeviceInfo
import ru.tinyops.android.multiverse.feature.updater.UpdateError
import ru.tinyops.android.multiverse.feature.updater.release.GitHubReleaseClient
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class UpdateCheckerTest {
    private val servers = mutableListOf<MockWebServer>()
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC)

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    @Test
    fun `returns the newest stable update for the device`() =
        runTest {
            val server = startServer()
            server.enqueue(feedResponse())
            val metadata = FakeUpdaterMetadataRepository()
            val checker = checker(server, metadata)

            val result = checker.check()

            assertTrue(result is UpdateCheckResult.Available)
            val update = (result as UpdateCheckResult.Available).update
            assertEquals(SemVer.parse("0.17.0"), update.version)
            assertEquals("multiverse-android-0.17.0-arm64-v8a.apk", update.apk.name)
            assertNull(metadata.current().etag)
            assertEquals(clock.instant(), metadata.current().lastCheckedAt)
            assertEquals(clock.instant(), result.checkedAt)
        }

    @Test
    fun `beta disabled ignores prereleases present in the feed`() =
        runTest {
            val server = startServer()
            server.enqueue(feedResponse())
            val checker = checker(server, FakeUpdaterMetadataRepository())

            val result = checker.check()

            assertEquals(SemVer.parse("0.17.0"), (result as UpdateCheckResult.Available).update.version)
        }

    @Test
    fun `beta enabled accepts prereleases`() =
        runTest {
            val server = startServer()
            server.enqueue(feedResponse())
            val settings = FakeSettingsRepository(AppSettings(betaChannelEnabled = true))
            val checker = checker(server, FakeUpdaterMetadataRepository(), settings)

            val result = checker.check()

            val update = (result as UpdateCheckResult.Available).update
            assertEquals(SemVer.parse("0.18.0-beta.1"), update.version)
            assertTrue(update.isBeta)
        }

    @Test
    fun `reports up to date when no release is newer and caches etag`() =
        runTest {
            val server = startServer()
            server.enqueue(feedResponse())
            val metadata = FakeUpdaterMetadataRepository()
            val checker = checker(server, metadata, installedVersion = "0.17.0")

            val result = checker.check()

            assertTrue(result is UpdateCheckResult.UpToDate)
            assertEquals("stable;\"feed-1\"", metadata.current().etag)
        }

    @Test
    fun `repeat check after an available update does not send etag`() =
        runTest {
            val server = startServer()
            server.enqueue(feedResponse())
            server.enqueue(feedResponse())
            val metadata = FakeUpdaterMetadataRepository()
            val checker = checker(server, metadata, installedVersion = "0.16.0")

            assertTrue(checker.check() is UpdateCheckResult.Available)
            assertTrue(checker.check() is UpdateCheckResult.Available)
            assertNull(server.takeRequest().headers["If-None-Match"])
            assertNull(server.takeRequest().headers["If-None-Match"])
        }

    @Test
    fun `sends the stored etag and keeps it on 304`() =
        runTest {
            val server = startServer()
            server.enqueue(MockResponse.Builder().code(304).build())
            val metadata = FakeUpdaterMetadataRepository(UpdaterMetadata(etag = "stable;\"feed-1\""))
            val checker = checker(server, metadata, installedVersion = "0.16.0")

            val result = checker.check()

            assertTrue(result is UpdateCheckResult.UpToDate)
            assertEquals("\"feed-1\"", server.takeRequest().headers["If-None-Match"])
            assertEquals("stable;\"feed-1\"", metadata.current().etag)
            assertEquals(clock.instant(), metadata.current().lastCheckedAt)
        }

    @Test
    fun `ignores an etag recorded on the other channel`() =
        runTest {
            val server = startServer()
            server.enqueue(feedResponse())
            val metadata = FakeUpdaterMetadataRepository(UpdaterMetadata(etag = "stable;\"feed-1\""))
            val settings = FakeSettingsRepository(AppSettings(betaChannelEnabled = true))
            val checker = checker(server, metadata, settings, installedVersion = "0.18.0")

            checker.check()

            assertNull(server.takeRequest().headers["If-None-Match"])
            assertEquals("beta;\"feed-1\"", metadata.current().etag)
        }

    @Test
    fun `reports feed failures without touching the stored etag`() =
        runTest {
            val server = startServer()
            server.enqueue(MockResponse.Builder().code(500).body("").build())
            val metadata = FakeUpdaterMetadataRepository(UpdaterMetadata(etag = "stable;\"feed-1\""))
            val checker = checker(server, metadata)

            val result = checker.check()

            assertTrue(result is UpdateCheckResult.Failed)
            assertEquals(500, ((result as UpdateCheckResult.Failed).error as UpdateError.Server).statusCode)
            assertEquals("stable;\"feed-1\"", metadata.current().etag)
            assertNull(metadata.current().lastCheckedAt)
        }

    @Test
    fun `rejects an unreadable installed version`() =
        runTest {
            val server = startServer()
            val checker = checker(server, FakeUpdaterMetadataRepository(), installedVersion = "not-a-version")

            val result = checker.check()

            assertTrue(result is UpdateCheckResult.Failed)
            assertEquals(0, server.requestCount)
        }

    private fun checker(
        server: MockWebServer,
        metadata: FakeUpdaterMetadataRepository,
        settings: FakeSettingsRepository = FakeSettingsRepository(),
        installedVersion: String = "0.16.0",
    ): UpdateChecker =
        UpdateChecker(
            client = GitHubReleaseClient(OkHttpClient(), server.url("/releases?per_page=20").toString()),
            metadata = metadata,
            settingsRepository = settings,
            device = UpdateDeviceInfo(installedVersion, listOf("arm64-v8a", "armeabi-v7a")),
            clock = clock,
        )

    private fun startServer(): MockWebServer =
        MockWebServer().also {
            it.start()
            servers += it
        }

    private fun feedResponse(): MockResponse =
        MockResponse.Builder()
            .code(200)
            .addHeader("ETag", "\"feed-1\"")
            .body(FEED)
            .build()

    private companion object {
        val FEED =
            """
            [
              {
                "tag_name": "android-0.18.0-beta.1",
                "name": "Beta 0.18.0",
                "body": "beta notes",
                "draft": false,
                "prerelease": true,
                "published_at": "2026-12-02T09:00:00Z",
                "assets": [
                  {
                    "name": "multiverse-android-0.18.0-beta.1-arm64-v8a.apk",
                    "browser_download_url": "https://example.test/beta.apk",
                    "size": 4096
                  },
                  {
                    "name": "multiverse-android-0.18.0-beta.1-checksums.txt",
                    "browser_download_url": "https://example.test/beta-checksums.txt",
                    "size": 128
                  }
                ]
              },
              {
                "tag_name": "android-0.17.0",
                "name": "Stable 0.17.0",
                "body": "stable notes",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-01T09:00:00Z",
                "assets": [
                  {
                    "name": "multiverse-android-0.17.0-arm64-v8a.apk",
                    "browser_download_url": "https://example.test/stable.apk",
                    "size": 2048
                  },
                  {
                    "name": "multiverse-android-0.17.0-checksums.txt",
                    "browser_download_url": "https://example.test/stable-checksums.txt",
                    "size": 128
                  }
                ]
              },
              {
                "tag_name": "0.19.0",
                "name": "Bot 0.19.0",
                "body": "",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-11-30T09:00:00Z",
                "assets": []
              }
            ]
            """.trimIndent()
    }
}
