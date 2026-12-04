package ru.tinyops.android.multiverse.feature.watchers.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import ru.tinyops.android.multiverse.core.usecase.watch.PostWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.StoryWatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatchError
import ru.tinyops.android.multiverse.core.usecase.watch.WatchService
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherStateStore
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import ru.tinyops.android.multiverse.feature.watchers.schedule.WatcherScheduler
import java.time.Instant
import javax.inject.Inject

/** State holder of the Watchers screen. */
@HiltViewModel
class WatchersViewModel
    @Inject
    constructor(
        private val youtube: WatchService,
        private val stories: StoryWatchService,
        private val posts: PostWatchService,
        private val settings: SettingsRepository,
        private val stateStore: WatcherStateStore,
        private val scheduler: WatcherScheduler,
        private val enqueuer: DownloadEnqueuer,
        private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
    ) : ViewModel() {
        private val selected = MutableStateFlow<WatcherKind?>(null)
        private val refreshing = MutableStateFlow(false)
        private val adding = MutableStateFlow(false)
        private val message = MutableStateFlow<WatcherMessage?>(null)

        val uiState: StateFlow<WatchersUiState> =
            combine(
                combine(
                    settings.settings,
                    youtube.subscriptions(),
                    stories.subscriptions(),
                    posts.subscriptions(),
                    stateStore.lastChecked,
                ) { appSettings, youtubeSubscriptions, storySubscriptions, postSubscriptions, lastChecked ->
                    BaseState(
                        settings = appSettings,
                        youtube = youtubeSubscriptions,
                        stories = storySubscriptions,
                        posts = postSubscriptions,
                        lastChecked = lastChecked,
                    )
                },
                stateStore.events,
                selected,
                combine(refreshing, adding, message) { refreshing, adding, message ->
                    Flags(refreshing, adding, message)
                },
            ) { base, events, requested, flags ->
                val kinds = visibleWatcherKinds(base.settings.instagramWatchersEnabled)
                val kind = requested?.takeIf { it in kinds } ?: kinds.first()
                WatchersUiState(
                    visibleKinds = kinds,
                    selectedKind = kind,
                    subscriptions =
                        watcherSubscriptions(
                            kind = kind,
                            youtube = base.youtube,
                            stories = base.stories,
                            posts = base.posts,
                            lastChecked = base.lastChecked,
                        ),
                    events = watcherEvents(kind, events),
                    refreshing = flags.refreshing,
                    adding = flags.adding,
                    message = flags.message,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = WatchersUiState(),
            )

        init {
            viewModelScope.launch {
                try {
                    scheduler.syncCurrent()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportWarning(TAG, "failed to sync watcher schedule", error)
                }
            }
        }

        fun selectKind(kind: WatcherKind) {
            selected.value = kind
        }

        fun refresh() {
            val kind = uiState.value.selectedKind
            if (refreshing.value) return
            viewModelScope.launch {
                refreshing.value = true
                try {
                    when (kind) {
                        WatcherKind.YOUTUBE -> youtube.poll()
                        WatcherKind.INSTAGRAM_STORIES -> stories.poll()
                        WatcherKind.INSTAGRAM_POSTS -> posts.poll()
                    }
                    stateStore.markChecked(kind, Instant.now())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to refresh $kind watcher", error)
                    message.value = WatcherMessage.FAILED
                } finally {
                    refreshing.value = false
                }
            }
        }

        fun subscribe(input: String) {
            if (adding.value) return
            val kind = uiState.value.selectedKind
            if (input.isBlank()) {
                message.value = WatcherMessage.INVALID_INPUT
                return
            }
            viewModelScope.launch {
                adding.value = true
                try {
                    when (kind) {
                        WatcherKind.YOUTUBE -> youtube.subscribe(input)
                        WatcherKind.INSTAGRAM_STORIES -> stories.subscribe(input)
                        WatcherKind.INSTAGRAM_POSTS -> posts.subscribe(input)
                    }
                    scheduler.syncCurrent()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val mapped = subscribeError(error)
                    if (mapped == WatcherMessage.FAILED) {
                        errorReporter.reportError(TAG, "failed to subscribe to $kind", error)
                    } else {
                        errorReporter.reportWarning(TAG, "subscribe rejected for $kind", error)
                    }
                    message.value = mapped
                } finally {
                    adding.value = false
                }
            }
        }

        fun unsubscribe(row: WatcherSubscriptionRow) {
            viewModelScope.launch {
                try {
                    when (row.kind) {
                        WatcherKind.YOUTUBE -> youtube.unsubscribe(row.id)
                        WatcherKind.INSTAGRAM_STORIES -> stories.unsubscribe(row.id)
                        WatcherKind.INSTAGRAM_POSTS -> posts.unsubscribe(row.id)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: NotSubscribedException) {
                    errorReporter.reportWarning(TAG, "subscription ${row.id} already removed", error)
                    message.value = WatcherMessage.NOT_SUBSCRIBED
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to unsubscribe from ${row.kind}", error)
                    message.value = WatcherMessage.FAILED
                }
            }
        }

        fun download(event: WatcherEvent) {
            viewModelScope.launch {
                try {
                    enqueuer.enqueueNew(event.url)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to enqueue watcher event", error)
                    message.value = WatcherMessage.DOWNLOAD_FAILED
                }
            }
        }

        fun dismissMessage() {
            message.value = null
        }

        private fun subscribeError(error: Exception): WatcherMessage =
            when (error) {
                is WatchError.ChannelNotFound, is WatchError.UsernameNotFound -> WatcherMessage.INVALID_INPUT
                is WatchError.MaxSubscriptions, is WatchError.MaxChannels -> WatcherMessage.LIMIT_REACHED
                is AlreadySubscribedException -> WatcherMessage.ALREADY_SUBSCRIBED
                else -> WatcherMessage.FAILED
            }

        private data class BaseState(
            val settings: AppSettings,
            val youtube: List<YoutubeSubscription>,
            val stories: List<StorySubscription>,
            val posts: List<PostSubscription>,
            val lastChecked: Map<WatcherKind, Instant>,
        )

        private data class Flags(
            val refreshing: Boolean,
            val adding: Boolean,
            val message: WatcherMessage?,
        )

        private companion object {
            const val TAG = "WatchersViewModel"
        }
    }
