@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.core.usecase.transfer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.CURRENT_EXPORT_VERSION
import ru.tinyops.android.multiverse.core.domain.ExportCodec
import ru.tinyops.android.multiverse.core.domain.ExportData
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.ImportResult
import ru.tinyops.android.multiverse.core.domain.InstagramSubExport
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsExport
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.domain.UnsupportedExportVersionException
import ru.tinyops.android.multiverse.core.domain.YoutubeSubExport
import ru.tinyops.android.multiverse.core.usecase.watch.YoutubeFeedFetcher
import java.time.Clock
import java.time.format.DateTimeFormatter

/**
 * Exports and imports subscriptions and settings in the shared v1 backup format.
 *
 * Import seeds the current feed, stories, and posts as seen so a migration does not announce
 * the existing backlog. A failure for one entry never aborts the rest of the import.
 */
class TransferService(
    private val subscriptions: SubscriptionStore,
    private val stories: StorySubscriptionStore,
    private val posts: PostSubscriptionStore,
    private val settings: SettingsRepository,
    private val youtubeFeed: YoutubeFeedFetcher,
    private val storyFetcher: StoryFetcher,
    private val postFetcher: PostFetcher,
    private val clock: Clock = Clock.systemUTC(),
) {
    /** Snapshot of all subscriptions and the current exportable settings. */
    suspend fun exportData(): ExportData {
        val current = settings.current()
        return ExportData(
            version = CURRENT_EXPORT_VERSION,
            exportedAt = EXPORTED_AT.format(clock.instant()),
            youtubeSubscriptions =
                subscriptions.subscriptions().map { YoutubeSubExport(it.channelId, it.channelName) },
            instagramStorySubscriptions = stories.subscriptions().map { InstagramSubExport(it.username) },
            instagramPostSubscriptions = posts.subscriptions().map { InstagramSubExport(it.username) },
            settings =
                SettingsExport(
                    quality = current.defaultQuality.apiValue,
                    caption = current.includeCaptionOnShare,
                ),
        )
    }

    /** Pretty printed JSON document of [exportData]. */
    suspend fun exportJson(): String = ExportCodec.encode(exportData())

    /** Imports a document produced by [exportJson] or by the bot. */
    suspend fun importJson(raw: String): ImportResult = importData(decode(raw))

    /** Imports already decoded data. */
    @Suppress("ThrowsCount")
    suspend fun importData(data: ExportData): ImportResult {
        if (data.version != CURRENT_EXPORT_VERSION) throw UnsupportedExportVersionException(data.version)

        val settingsApplied = data.settings?.let { applySettings(it) } ?: false
        val instagramWatchersEnabled = settings.current().instagramWatchersEnabled

        var youtubeAdded = 0
        var youtubeSkipped = 0
        var youtubeFailed = 0
        for (sub in data.youtubeSubscriptions) {
            try {
                subscriptions.addSubscription(sub.channelId, sub.channelName)
                youtubeAdded++
                seedYoutube(sub.channelId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (duplicate: AlreadySubscribedException) {
                youtubeSkipped++
            } catch (ignored: Exception) {
                youtubeFailed++
            }
        }

        var storiesAdded = 0
        var storiesSkipped = 0
        var storiesFailed = 0
        for (sub in data.instagramStorySubscriptions) {
            try {
                stories.addSubscription(sub.username)
                storiesAdded++
                if (instagramWatchersEnabled) seedStories(sub.username)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (duplicate: AlreadySubscribedException) {
                storiesSkipped++
            } catch (ignored: Exception) {
                storiesFailed++
            }
        }

        var postsAdded = 0
        var postsSkipped = 0
        var postsFailed = 0
        for (sub in data.instagramPostSubscriptions) {
            try {
                posts.addSubscription(sub.username)
                postsAdded++
                if (instagramWatchersEnabled) seedPosts(sub.username)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (duplicate: AlreadySubscribedException) {
                postsSkipped++
            } catch (ignored: Exception) {
                postsFailed++
            }
        }

        return ImportResult(
            youtubeAdded = youtubeAdded,
            youtubeSkipped = youtubeSkipped,
            youtubeFailed = youtubeFailed,
            storiesAdded = storiesAdded,
            storiesSkipped = storiesSkipped,
            storiesFailed = storiesFailed,
            postsAdded = postsAdded,
            postsSkipped = postsSkipped,
            postsFailed = postsFailed,
            settingsApplied = settingsApplied,
        )
    }

    private suspend fun applySettings(export: SettingsExport): Boolean {
        settings.update { current ->
            current.copy(
                defaultQuality = Quality.fromApiValue(export.quality),
                includeCaptionOnShare = export.caption,
            )
        }
        return true
    }

    private suspend fun seedYoutube(channelId: String) {
        val videos = fetchYoutube(channelId) ?: return
        for (video in videos) {
            try {
                subscriptions.markVideoSeen(channelId, video.videoId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                // Seeding is best effort; a missed marker only risks one extra notification.
            }
        }
    }

    private suspend fun seedStories(username: String) {
        val items =
            try {
                withTimeout(INSTAGRAM_TIMEOUT_MS) { storyFetcher.fetchStoryIds(username) }
            } catch (timeout: TimeoutCancellationException) {
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                return
            }
        for (story in items) {
            try {
                stories.markStorySeen(username, story.storyId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                // Seeding is best effort.
            }
        }
    }

    private suspend fun seedPosts(username: String) {
        val items =
            try {
                withTimeout(INSTAGRAM_TIMEOUT_MS) { postFetcher.fetchPosts(username) }
            } catch (timeout: TimeoutCancellationException) {
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                return
            }
        for (post in items) {
            try {
                posts.markPostSeen(username, post.postId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                // Seeding is best effort.
            }
        }
    }

    private suspend fun fetchYoutube(channelId: String): List<FeedVideo>? =
        try {
            withTimeout(YOUTUBE_TIMEOUT_MS) { youtubeFeed.fetchFeed(channelId) }
        } catch (timeout: TimeoutCancellationException) {
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            null
        }

    @Suppress("ThrowsCount")
    private fun decode(raw: String): ExportData {
        val root =
            try {
                ExportCodec.json.parseToJsonElement(raw).jsonObject
            } catch (error: SerializationException) {
                throw InvalidBackupException("backup is not valid JSON", error)
            } catch (error: IllegalArgumentException) {
                throw InvalidBackupException("backup is not a JSON object", error)
            }

        val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: 0
        if (version != CURRENT_EXPORT_VERSION) throw UnsupportedExportVersionException(version)

        return try {
            ExportCodec.decode(raw)
        } catch (error: SerializationException) {
            throw InvalidBackupException("backup does not match the export schema", error)
        } catch (error: IllegalArgumentException) {
            throw InvalidBackupException("backup does not match the export schema", error)
        }
    }

    companion object {
        private val EXPORTED_AT: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

        private const val YOUTUBE_TIMEOUT_MS = 15_000L
        private const val INSTAGRAM_TIMEOUT_MS = 30_000L
    }
}

/** Thrown when a backup document cannot be parsed as a v1 export. */
class InvalidBackupException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
