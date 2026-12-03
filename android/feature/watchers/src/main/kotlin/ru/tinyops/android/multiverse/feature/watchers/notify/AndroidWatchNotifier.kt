package ru.tinyops.android.multiverse.feature.watchers.notify

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.StoryMetadataEnricher
import ru.tinyops.android.multiverse.core.usecase.watch.WatchNotifier
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherStateStore
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Delivers watched items to the recent feed and to notifications.
 *
 * With auto-download enabled the download pipeline runs in the background and reports the
 * result itself. Otherwise the notification carries an inline Download action.
 */
@Singleton
class AndroidWatchNotifier
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val state: WatcherStateStore,
        private val notifications: WatcherNotifications,
        private val enqueuer: DownloadEnqueuer,
        private val enricher: StoryMetadataEnricher,
    ) : WatchNotifier {
        override suspend fun notifyNewVideo(video: FeedVideo) {
            val event =
                WatcherEvent(
                    id = "yt:${video.videoId}",
                    kind = WatcherKind.YOUTUBE,
                    title = video.title.ifBlank { "New video" },
                    subtitle = video.channelName,
                    url = video.url,
                    detectedAt = Instant.now(),
                )
            deliver(event)
        }

        override suspend fun notifyNewStory(story: StoryItem) {
            val reshare = enrich(story)
            val subtitle =
                buildString {
                    append("@${story.username}")
                    if (reshare != null) append(" - reshared from @${reshare.username}")
                }
            val event =
                WatcherEvent(
                    id = "ig-story:${story.username}:${story.storyId}",
                    kind = WatcherKind.INSTAGRAM_STORIES,
                    title = "New story from @${story.username}",
                    subtitle = subtitle,
                    url = "https://www.instagram.com/stories/${story.username}/${story.storyId}/",
                    detectedAt = Instant.now(),
                )
            deliver(event)
        }

        override suspend fun notifyNewPost(post: PostItem) {
            val event =
                WatcherEvent(
                    id = "ig-post:${post.postId}",
                    kind = WatcherKind.INSTAGRAM_POSTS,
                    title = post.title.ifBlank { "New post from @${post.username}" },
                    subtitle = "@${post.username}",
                    url = post.url,
                    detectedAt = Instant.now(),
                )
            deliver(event)
        }

        private suspend fun deliver(event: WatcherEvent) {
            state.addEvent(event)
            if (settings.current().watchAutoDownload) {
                try {
                    enqueuer.enqueueNew(event.url)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (ignored: Exception) {
                    notifications.newItem(event.id, event.title, event.subtitle, event.url)
                }
            } else {
                notifications.newItem(event.id, event.title, event.subtitle, event.url)
            }
        }

        private suspend fun enrich(story: StoryItem) =
            try {
                withTimeoutOrNull(ENRICH_TIMEOUT_MS) { enricher.enrich(story.username, story.storyId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                null
            }

        private companion object {
            const val ENRICH_TIMEOUT_MS = 10_000L
        }
    }
