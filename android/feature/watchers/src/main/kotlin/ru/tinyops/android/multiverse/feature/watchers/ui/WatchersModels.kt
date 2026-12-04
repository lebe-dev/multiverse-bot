package ru.tinyops.android.multiverse.feature.watchers.ui

import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import java.time.Instant

/** Views of the Watchers screen. */
enum class WatchersMode {
    FEED,
    SOURCES,
}

/** One subscription row of the Watchers screen. */
data class WatcherSubscriptionRow(
    val kind: WatcherKind,
    val id: String,
    val title: String,
    val subtitle: String?,
    val lastChecked: Instant?,
)

/** A one-off message shown in the snackbar. */
enum class WatcherMessage {
    INVALID_INPUT,
    LIMIT_REACHED,
    ALREADY_SUBSCRIBED,
    NOT_SUBSCRIBED,
    FAILED,
    DOWNLOAD_FAILED,
}

/** State of the Watchers screen. */
data class WatchersUiState(
    val visibleKinds: List<WatcherKind> = listOf(WatcherKind.YOUTUBE),
    val selectedKind: WatcherKind = WatcherKind.YOUTUBE,
    val subscriptions: List<WatcherSubscriptionRow> = emptyList(),
    val events: List<WatcherEvent> = emptyList(),
    val refreshing: Boolean = false,
    val adding: Boolean = false,
    val message: WatcherMessage? = null,
)

/** Callbacks of the Watchers screen. */
data class WatchersCallbacks(
    val onSelectKind: (WatcherKind) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onSubscribe: (String) -> Unit = {},
    val onUnsubscribe: (WatcherSubscriptionRow) -> Unit = {},
    val onDownload: (WatcherEvent) -> Unit = {},
    val onOpen: (WatcherEvent) -> Unit = {},
)

/** The add-subscription action stays available on an empty tab, whatever view is open. */
fun showsAddSubscription(
    mode: WatchersMode,
    subscriptions: List<WatcherSubscriptionRow>,
): Boolean = mode == WatchersMode.SOURCES || subscriptions.isEmpty()

/** Tabs shown for the current Instagram watchers toggle. */
fun visibleWatcherKinds(instagramWatchersEnabled: Boolean): List<WatcherKind> =
    if (instagramWatchersEnabled) {
        listOf(WatcherKind.YOUTUBE, WatcherKind.INSTAGRAM_STORIES, WatcherKind.INSTAGRAM_POSTS)
    } else {
        listOf(WatcherKind.YOUTUBE)
    }

/** Builds the subscription rows of one tab. */
fun watcherSubscriptions(
    kind: WatcherKind,
    youtube: List<YoutubeSubscription>,
    stories: List<StorySubscription>,
    posts: List<PostSubscription>,
    lastChecked: Map<WatcherKind, Instant>,
): List<WatcherSubscriptionRow> {
    val checkedAt = lastChecked[kind]
    return when (kind) {
        WatcherKind.YOUTUBE ->
            youtube.map { subscription ->
                WatcherSubscriptionRow(
                    kind = kind,
                    id = subscription.channelId,
                    title = subscription.channelName,
                    subtitle = subscription.channelId,
                    lastChecked = checkedAt,
                )
            }
        WatcherKind.INSTAGRAM_STORIES ->
            stories.map { subscription ->
                WatcherSubscriptionRow(
                    kind = kind,
                    id = subscription.username,
                    title = "@${subscription.username}",
                    subtitle = null,
                    lastChecked = checkedAt,
                )
            }
        WatcherKind.INSTAGRAM_POSTS ->
            posts.map { subscription ->
                WatcherSubscriptionRow(
                    kind = kind,
                    id = subscription.username,
                    title = "@${subscription.username}",
                    subtitle = null,
                    lastChecked = checkedAt,
                )
            }
    }
}

/** Recent items of one tab, newest first. */
fun watcherEvents(
    kind: WatcherKind,
    events: List<WatcherEvent>,
    limit: Int = 10,
): List<WatcherEvent> = events.filter { it.kind == kind }.sortedByDescending { it.detectedAt }.take(limit)
