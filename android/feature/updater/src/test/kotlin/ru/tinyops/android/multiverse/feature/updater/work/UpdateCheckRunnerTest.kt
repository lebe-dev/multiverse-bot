package ru.tinyops.android.multiverse.feature.updater.work

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.SemVer
import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate
import ru.tinyops.android.multiverse.feature.updater.FakeSettingsRepository
import ru.tinyops.android.multiverse.feature.updater.FakeUpdaterMetadataRepository
import ru.tinyops.android.multiverse.feature.updater.UpdateDeviceInfo
import ru.tinyops.android.multiverse.feature.updater.check.UpdateChecker
import ru.tinyops.android.multiverse.feature.updater.notify.UpdateNotifier
import ru.tinyops.android.multiverse.feature.updater.release.GitHubReleaseClient
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class UpdateCheckRunnerTest {
    private val servers = mutableListOf<MockWebServer>()
    private val notifier = RecordingNotifier()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    @Test
    fun `does not touch the network while auto update is disabled`() =
        runTest {
            val server = startServer()
            val runner = runner(server, FakeSettingsRepository(AppSettings(autoUpdateEnabled = false)))

            val outcome = runner.run()

            assertEquals(UpdateCheckOutcome.Skipped, outcome)
            assertEquals(0, server.requestCount)
            assertTrue(notifier.updates.isEmpty())
        }

    @Test
    fun `notifies about an available update`() =
        runTest {
            val server = startServer()
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("ETag", "\"feed-1\"")
                    .body(FEED)
                    .build(),
            )
            val runner = runner(server, FakeSettingsRepository(AppSettings(autoUpdateEnabled = true)))

            val outcome = runner.run()

            assertEquals(SemVer.parse("0.17.0"), (outcome as UpdateCheckOutcome.UpdateAvailable).update.version)
            assertEquals(1, notifier.updates.size)
            assertEquals(SemVer.parse("0.17.0"), notifier.updates.single().version)
        }

    @Test
    fun `reports feed failures`() =
        runTest {
            val server = startServer()
            server.enqueue(MockResponse.Builder().code(500).body("").build())
            val runner = runner(server, FakeSettingsRepository(AppSettings(autoUpdateEnabled = true)))

            val outcome = runner.run()

            assertTrue(outcome is UpdateCheckOutcome.Failed)
            assertTrue(notifier.updates.isEmpty())
        }

    private fun runner(
        server: MockWebServer,
        settings: FakeSettingsRepository,
    ): UpdateCheckRunner =
        UpdateCheckRunner(
            settingsRepository = settings,
            checker =
                UpdateChecker(
                    client = GitHubReleaseClient(OkHttpClient(), server.url("/releases?per_page=20").toString()),
                    metadata = FakeUpdaterMetadataRepository(),
                    settingsRepository = settings,
                    device = UpdateDeviceInfo("0.16.0", listOf("arm64-v8a")),
                    clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC),
                ),
            notifier = notifier,
        )

    private fun startServer(): MockWebServer =
        MockWebServer().also {
            it.start()
            servers += it
        }

    private class RecordingNotifier : UpdateNotifier {
        val updates = mutableListOf<AvailableUpdate>()

        override fun notifyUpdateAvailable(update: AvailableUpdate) {
            updates += update
        }
    }

    private companion object {
        val FEED =
            """
            [
              {
                "tag_name": "android-0.17.0",
                "name": "Stable 0.17.0",
                "body": "notes",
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
                    "browser_download_url": "https://example.test/checksums.txt",
                    "size": 128
                  }
                ]
              }
            ]
            """.trimIndent()
    }
}
