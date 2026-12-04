package ru.tinyops.android.multiverse.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import ru.tinyops.android.multiverse.core.domain.ThreadsEngine
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class SettingsSubpage(
    val titleRes: Int,
) {
    DOWNLOADS(R.string.settings_hub_downloads),
    ENGINES(R.string.settings_hub_engines),
    STORAGE(R.string.settings_hub_storage),
    SYSTEM(R.string.settings_hub_system),
}

/** Stateless Settings screen organized as a clean hub with focused category subpages. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    appVersion: String,
    gitHash: String,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    callbacks: SettingsCallbacks = SettingsCallbacks(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    resetHubKey: Int = 0,
    highlightCookie: CookieHighlightRequest? = null,
    onHighlightCookieShown: () -> Unit = {},
) {
    var activeSubpage by rememberSaveable { mutableStateOf<SettingsSubpage?>(null) }
    var pendingCookieHighlight by remember { mutableStateOf<CookieHighlightRequest?>(null) }
    var pendingRetention by remember { mutableStateOf<Long?>(null) }
    var userAgentDialog by remember { mutableStateOf(false) }
    var pasteCookiePlatform by remember { mutableStateOf<Platform?>(null) }
    var cacheQuotaDialog by remember { mutableStateOf(false) }
    var resumePlaybackDialog by remember { mutableStateOf(false) }
    var confirmClearUnpinned by remember { mutableStateOf(false) }
    var confirmInstagramWatchers by remember { mutableStateOf(false) }
    var intervalEditor by remember { mutableStateOf<IntervalEditor?>(null) }

    LaunchedEffect(resetHubKey) {
        if (resetHubKey > 0) {
            activeSubpage = null
            pendingCookieHighlight = null
            pendingRetention = null
            userAgentDialog = false
            pasteCookiePlatform = null
            cacheQuotaDialog = false
            resumePlaybackDialog = false
            confirmClearUnpinned = false
            confirmInstagramWatchers = false
            intervalEditor = null
        }
    }

    LaunchedEffect(highlightCookie?.nonce) {
        val request = highlightCookie ?: return@LaunchedEffect
        activeSubpage = SettingsSubpage.ENGINES
        pendingCookieHighlight = request
        onHighlightCookieShown()
    }

    BackHandler(enabled = activeSubpage != null) {
        activeSubpage = null
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            val subpage = activeSubpage
            if (subpage == null) {
                Box(Modifier.statusBarsPadding()) { header() }
            } else {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(
                                start = 6.dp,
                                end = 18.dp,
                                top = 8.dp,
                                bottom = 6.dp,
                            ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = { activeSubpage = null },
                        modifier = Modifier.size(38.dp).testTag(SettingsTestTags.SUBPAGE_BACK),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                    Text(
                        text = stringResource(subpage.titleRes),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            when (activeSubpage) {
                null ->
                    SettingsHub(
                        state = state,
                        appVersion = appVersion,
                        callbacks = callbacks,
                        onOpenSubpage = { activeSubpage = it },
                    )
                SettingsSubpage.DOWNLOADS ->
                    DownloadsSubpage(
                        state = state,
                        callbacks = callbacks,
                        onEditResumePlayback = { resumePlaybackDialog = true },
                    )
                SettingsSubpage.ENGINES ->
                    EnginesSubpage(
                        state = state,
                        callbacks = callbacks,
                        highlightCookie = pendingCookieHighlight,
                        onHighlightFinished = { pendingCookieHighlight = null },
                        onEditUserAgent = { userAgentDialog = true },
                        onPasteCookie = { pasteCookiePlatform = it },
                        onEnableInstagramWatchers = { confirmInstagramWatchers = true },
                    )
                SettingsSubpage.STORAGE ->
                    StorageSubpage(
                        state = state,
                        callbacks = callbacks,
                        onRequestRetention = { days ->
                            if (days != state.settings.retentionDays) pendingRetention = days
                        },
                        onEditCacheQuota = { cacheQuotaDialog = true },
                        onEditInterval = { intervalEditor = it },
                        onRequestClearUnpinned = { confirmClearUnpinned = true },
                    )
                SettingsSubpage.SYSTEM ->
                    SystemSubpage(
                        state = state,
                        appVersion = appVersion,
                        gitHash = gitHash,
                        callbacks = callbacks,
                    )
            }
        }
    }

    pendingRetention?.let { days ->
        AlertDialog(
            onDismissRequest = {
                callbacks.onRetentionChange(days, false)
                pendingRetention = null
            },
            title = { Text(stringResource(R.string.settings_retention_dialog_title)) },
            text = { Text(stringResource(R.string.settings_retention_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        callbacks.onRetentionChange(days, true)
                        pendingRetention = null
                    },
                ) { Text(stringResource(R.string.settings_retention_apply_existing)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        callbacks.onRetentionChange(days, false)
                        pendingRetention = null
                    },
                ) { Text(stringResource(R.string.settings_retention_new_only)) }
            },
        )
    }

    if (confirmInstagramWatchers) {
        AlertDialog(
            onDismissRequest = { confirmInstagramWatchers = false },
            title = { Text(stringResource(R.string.settings_instagram_watchers_warning_title)) },
            text = { Text(stringResource(R.string.settings_instagram_watchers_warning_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        callbacks.onInstagramWatchers(true)
                        confirmInstagramWatchers = false
                    },
                ) { Text(stringResource(R.string.settings_instagram_watchers_warning_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmInstagramWatchers = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }

    if (confirmClearUnpinned) {
        AlertDialog(
            onDismissRequest = { confirmClearUnpinned = false },
            title = { Text(stringResource(R.string.settings_clear_unpinned_dialog_title)) },
            text = { Text(stringResource(R.string.settings_clear_unpinned_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        callbacks.onClearUnpinned()
                        confirmClearUnpinned = false
                    },
                ) { Text(stringResource(R.string.settings_clear_unpinned_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearUnpinned = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }

    if (userAgentDialog) {
        TextFieldDialog(
            title = stringResource(R.string.settings_browser_user_agent),
            initialValue = state.settings.browserUserAgent,
            onSave = {
                callbacks.onBrowserUserAgent(it)
                userAgentDialog = false
            },
            onDismiss = { userAgentDialog = false },
        )
    }

    pasteCookiePlatform?.let { platform ->
        PasteCookieDialog(
            platform = platform,
            onSave = { text ->
                callbacks.onCookiePaste(platform, text)
                pasteCookiePlatform = null
            },
            onDismiss = { pasteCookiePlatform = null },
        )
    }

    if (cacheQuotaDialog) {
        ChoiceDialog(
            title = stringResource(R.string.settings_cache_quota),
            options = cacheQuotaBytes.map { formatBytes(it) to it },
            selected = state.settings.maxCacheBytes,
            onSelect = {
                callbacks.onMaxCacheBytes(it)
                cacheQuotaDialog = false
            },
            onDismiss = { cacheQuotaDialog = false },
        )
    }

    if (resumePlaybackDialog) {
        ChoiceDialog(
            title = stringResource(R.string.settings_resume_playback),
            options = resumePlaybackDurations.map { resumeDurationLabel(it) to it },
            selected = state.settings.resumePlaybackMinDurationMs,
            onSelect = {
                callbacks.onResumePlaybackMinDuration(it)
                resumePlaybackDialog = false
            },
            onDismiss = { resumePlaybackDialog = false },
        )
    }

    intervalEditor?.let { editor ->
        val options =
            when (editor) {
                IntervalEditor.YOUTUBE ->
                    listOf(15L, 30L, 60L, 180L, 360L).map { intervalLabel(it, minutes = true) to it }
                IntervalEditor.STORIES, IntervalEditor.POSTS ->
                    listOf(6L, 12L, 24L, 48L).map { intervalLabel(it, minutes = false) to it }
            }
        ChoiceDialog(
            title = stringResource(editor.titleRes),
            options = options,
            selected = editor.current(state.settings),
            onSelect = { value ->
                when (editor) {
                    IntervalEditor.YOUTUBE -> callbacks.onYoutubeInterval(value)
                    IntervalEditor.STORIES -> callbacks.onStoriesInterval(value)
                    IntervalEditor.POSTS -> callbacks.onPostsInterval(value)
                }
                intervalEditor = null
            },
            onDismiss = { intervalEditor = null },
        )
    }
}

@Composable
private fun SettingsHub(
    state: SettingsUiState,
    appVersion: String,
    callbacks: SettingsCallbacks,
    onOpenSubpage: (SettingsSubpage) -> Unit,
) {
    val activeCookies = state.visibleCookies.count { it.updatedAt != null && !it.expired }
    val playerLabel =
        if (state.settings.playerMode == PlayerMode.BUILT_IN) {
            stringResource(R.string.settings_player_built_in)
        } else {
            stringResource(R.string.settings_player_ask)
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(SettingsTestTags.LIST),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SectionTitle(R.string.settings_section_appearance) }
        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            Text(
                                text = stringResource(R.string.settings_appearance),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.settings_appearance_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ChipSelector(
                                options = themeOptions(),
                                selected = state.settings.themeMode.value,
                                onSelect = { value -> callbacks.onThemeMode(ThemeMode.fromValue(value)) },
                                tagFor = { value -> SettingsTestTags.theme(ThemeMode.fromValue(value)) },
                            )
                        },
                    ),
            )
        }

        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            HubCategoryRow(
                                icon = Icons.Rounded.Download,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_hub_downloads),
                                summary = "${state.settings.defaultQuality.label} · $playerLabel",
                                tag = SettingsTestTags.HUB_DOWNLOADS,
                                onClick = { onOpenSubpage(SettingsSubpage.DOWNLOADS) },
                            )
                        },
                        {
                            HubCategoryRow(
                                icon = Icons.Rounded.Build,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_hub_engines),
                                summary =
                                    "${stringResource(state.settings.youtubeEngine.labelRes())} · " +
                                        "${stringResource(state.settings.threadsEngine.labelRes())} · " +
                                        "$activeCookies cookies",
                                tag = SettingsTestTags.HUB_ENGINES,
                                onClick = { onOpenSubpage(SettingsSubpage.ENGINES) },
                            )
                        },
                        {
                            HubCategoryRow(
                                icon = Icons.Rounded.Storage,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_hub_storage),
                                summary =
                                    "${retentionLabel(state.settings.retentionDays)} · " +
                                        "${formatBytes(state.usedBytes)} / " +
                                        formatBytes(state.settings.maxCacheBytes),
                                tag = SettingsTestTags.HUB_STORAGE,
                                onClick = { onOpenSubpage(SettingsSubpage.STORAGE) },
                            )
                        },
                        {
                            HubCategoryRow(
                                icon = Icons.Rounded.Info,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_hub_system),
                                summary = "v$appVersion",
                                tag = SettingsTestTags.HUB_SYSTEM,
                                onClick = { onOpenSubpage(SettingsSubpage.SYSTEM) },
                            )
                        },
                    ),
            )
        }
    }
}

@Composable
private fun DownloadsSubpage(
    state: SettingsUiState,
    callbacks: SettingsCallbacks,
    onEditResumePlayback: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(SettingsTestTags.LIST),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            Text(
                                text = stringResource(R.string.settings_default_quality),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ChipSelector(
                                options = Quality.entries.map { it.apiValue to it.label },
                                selected = state.settings.defaultQuality.apiValue,
                                onSelect = { value -> callbacks.onDefaultQuality(Quality.fromApiValue(value)) },
                                tagFor = { value -> SettingsTestTags.quality(Quality.fromApiValue(value)) },
                            )
                        },
                        {
                            Text(
                                text = stringResource(R.string.settings_video_player),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.settings_video_player_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ChipSelector(
                                options = playerOptions(),
                                selected = state.settings.playerMode.value,
                                onSelect = { value -> callbacks.onPlayerMode(PlayerMode.fromValue(value)) },
                                tagFor = { value -> SettingsTestTags.player(PlayerMode.fromValue(value)) },
                            )
                        },
                        {
                            Text(
                                text = stringResource(R.string.settings_resume_playback),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text =
                                    stringResource(
                                        R.string.settings_resume_playback_value,
                                        resumeDurationLabel(state.settings.resumePlaybackMinDurationMs),
                                    ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .testTag(SettingsTestTags.RESUME_PLAYBACK),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = onEditResumePlayback) {
                                    Text(stringResource(R.string.settings_edit))
                                }
                            }
                        },
                        {
                            SwitchRow(
                                title = stringResource(R.string.settings_include_caption),
                                subtitle = stringResource(R.string.settings_include_caption_summary),
                                checked = state.settings.includeCaptionOnShare,
                                tag = SettingsTestTags.INCLUDE_CAPTION,
                                onChange = callbacks.onIncludeCaption,
                            )
                        },
                        {
                            SwitchRow(
                                title = stringResource(R.string.settings_wifi_only),
                                subtitle = stringResource(R.string.settings_wifi_only_summary),
                                checked = state.settings.wifiOnlyBackground,
                                tag = SettingsTestTags.WIFI_ONLY,
                                onChange = callbacks.onWifiOnly,
                            )
                        },
                    ),
            )
        }
    }
}

@Composable
private fun EnginesSubpage(
    state: SettingsUiState,
    callbacks: SettingsCallbacks,
    highlightCookie: CookieHighlightRequest?,
    onHighlightFinished: () -> Unit,
    onEditUserAgent: () -> Unit,
    onPasteCookie: (Platform) -> Unit,
    onEnableInstagramWatchers: () -> Unit,
) {
    val listState = rememberLazyListState()
    var highlightedPlatform by remember { mutableStateOf<Platform?>(null) }

    LaunchedEffect(highlightCookie?.nonce) {
        val request = highlightCookie ?: return@LaunchedEffect
        listState.animateScrollToItem(COOKIE_SECTION_ITEM)
        highlightedPlatform = request.platform
        delay(COOKIE_HIGHLIGHT_MILLIS)
        highlightedPlatform = null
        onHighlightFinished()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag(SettingsTestTags.LIST),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionTitle(R.string.settings_section_engines) }
        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            Text(
                                stringResource(R.string.settings_youtube_engine),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ChipSelector(
                                options = youtubeEngineOptions(),
                                selected = state.settings.youtubeEngine.value,
                                onSelect = { value -> callbacks.onYoutubeEngine(YouTubeEngine.fromValue(value)) },
                            )
                        },
                        {
                            Text(
                                stringResource(R.string.settings_threads_engine),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ChipSelector(
                                options = threadsEngineOptions(),
                                selected = state.settings.threadsEngine.value,
                                onSelect = { value -> callbacks.onThreadsEngine(ThreadsEngine.fromValue(value)) },
                            )
                        },
                        {
                            SwitchRow(
                                title = stringResource(R.string.settings_instagram_downloads),
                                subtitle = stringResource(R.string.settings_instagram_downloads_summary),
                                checked = state.settings.instagramDownloadsEnabled,
                                tag = SettingsTestTags.INSTAGRAM_DOWNLOADS,
                                onChange = callbacks.onInstagramDownloads,
                            )
                        },
                        {
                            SwitchRow(
                                title = stringResource(R.string.settings_instagram_watchers),
                                subtitle = stringResource(R.string.settings_instagram_watchers_summary),
                                checked = state.settings.instagramWatchersEnabled,
                                tag = SettingsTestTags.INSTAGRAM_WATCHERS,
                                onChange = { enabled ->
                                    if (enabled) {
                                        onEnableInstagramWatchers()
                                    } else {
                                        callbacks.onInstagramWatchers(false)
                                    }
                                },
                            )
                        },
                        {
                            ValueRow(
                                title = stringResource(R.string.settings_browser_user_agent),
                                value = state.settings.browserUserAgent,
                                actionLabel = stringResource(R.string.settings_edit),
                                onAction = onEditUserAgent,
                            )
                        },
                    ),
            )
        }

        item { SectionTitle(R.string.settings_section_cookies) }
        item {
            SegmentedGroup(
                items =
                    state.visibleCookies.map { status ->
                        {
                            CookieRow(
                                status = status,
                                highlighted = highlightedPlatform == status.platform,
                                onImport = { callbacks.onCookieImport(status.platform) },
                                onPaste = { onPasteCookie(status.platform) },
                                onDelete = { callbacks.onCookieDelete(status.platform) },
                            )
                        }
                    },
            )
        }
    }
}

@Composable
private fun StorageSubpage(
    state: SettingsUiState,
    callbacks: SettingsCallbacks,
    onRequestRetention: (Long) -> Unit,
    onEditCacheQuota: () -> Unit,
    onEditInterval: (IntervalEditor) -> Unit,
    onRequestClearUnpinned: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(SettingsTestTags.LIST),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionTitle(R.string.settings_section_storage) }
        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            Text(
                                stringResource(R.string.settings_retention),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ChipSelector(
                                options = retentionDays.map { it.toString() to retentionLabel(it) },
                                selected = state.settings.retentionDays.toString(),
                                onSelect = { value -> value.toLongOrNull()?.let(onRequestRetention) },
                                tagFor = { value -> SettingsTestTags.retention(value.toLong()) },
                            )
                        },
                        {
                            ValueRow(
                                title = stringResource(R.string.settings_cache_quota),
                                value =
                                    stringResource(
                                        R.string.settings_cache_usage,
                                        formatBytes(state.usedBytes),
                                        formatBytes(state.settings.maxCacheBytes),
                                    ),
                                actionLabel = stringResource(R.string.settings_edit),
                                onAction = onEditCacheQuota,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = callbacks.onCleanExpired) {
                                    Text(stringResource(R.string.settings_clean_expired))
                                }
                                TextButton(onClick = onRequestClearUnpinned) {
                                    Text(stringResource(R.string.settings_clear_unpinned))
                                }
                            }
                        },
                    ),
            )
        }

        item { SectionTitle(R.string.settings_section_watchers) }
        item {
            val watcherItems =
                buildList<@Composable () -> Unit> {
                    add {
                        SwitchRow(
                            title = stringResource(R.string.settings_watch_auto_download),
                            subtitle = stringResource(R.string.settings_watch_auto_download_summary),
                            checked = state.settings.watchAutoDownload,
                            tag = SettingsTestTags.WATCH_AUTO_DOWNLOAD,
                            onChange = callbacks.onWatchAutoDownload,
                        )
                    }
                    add {
                        ValueRow(
                            title = stringResource(R.string.settings_youtube_interval),
                            value = intervalLabel(state.settings.watchYoutubeIntervalMinutes, minutes = true),
                            actionLabel = stringResource(R.string.settings_edit),
                            onAction = { onEditInterval(IntervalEditor.YOUTUBE) },
                        )
                    }
                    if (state.settings.instagramWatchersEnabled) {
                        add {
                            ValueRow(
                                title = stringResource(R.string.settings_stories_interval),
                                value =
                                    intervalLabel(
                                        state.settings.watchInstagramStoriesIntervalHours,
                                        minutes = false,
                                    ),
                                actionLabel = stringResource(R.string.settings_edit),
                                onAction = { onEditInterval(IntervalEditor.STORIES) },
                            )
                        }
                        add {
                            ValueRow(
                                title = stringResource(R.string.settings_posts_interval),
                                value =
                                    intervalLabel(
                                        state.settings.watchInstagramPostsIntervalHours,
                                        minutes = false,
                                    ),
                                actionLabel = stringResource(R.string.settings_edit),
                                onAction = { onEditInterval(IntervalEditor.POSTS) },
                            )
                        }
                    }
                    add {
                        ValueRow(
                            title = stringResource(R.string.settings_battery),
                            value = stringResource(R.string.settings_battery_summary),
                            actionLabel = stringResource(R.string.settings_open),
                            onAction = callbacks.onBatteryOptimization,
                        )
                    }
                }
            SegmentedGroup(items = watcherItems)
        }
    }
}

@Composable
private fun SystemSubpage(
    state: SettingsUiState,
    appVersion: String,
    gitHash: String,
    callbacks: SettingsCallbacks,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(SettingsTestTags.LIST),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionTitle(R.string.settings_section_updates) }
        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            SwitchRow(
                                title = stringResource(R.string.settings_auto_update),
                                subtitle = stringResource(R.string.settings_auto_update_summary),
                                checked = state.settings.autoUpdateEnabled,
                                tag = SettingsTestTags.AUTO_UPDATE,
                                onChange = callbacks.onAutoUpdate,
                            )
                        },
                        {
                            SwitchRow(
                                title = stringResource(R.string.settings_beta_channel),
                                subtitle = stringResource(R.string.settings_beta_channel_summary),
                                checked = state.settings.betaChannelEnabled,
                                tag = SettingsTestTags.BETA_CHANNEL,
                                onChange = callbacks.onBetaChannel,
                            )
                        },
                        {
                            ValueRow(
                                title = stringResource(R.string.settings_installed_version),
                                value = stringResource(R.string.settings_version, appVersion, gitHash),
                                actionLabel = stringResource(R.string.settings_check_updates),
                                onAction = callbacks.onCheckUpdates,
                            )
                        },
                        {
                            Text(
                                stringResource(R.string.settings_ytdlp),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text =
                                    stringResource(
                                        R.string.settings_ytdlp_version,
                                        state.ytdlpVersion ?: stringResource(R.string.settings_unknown),
                                    ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.settings_ytdlp_channel),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag(SettingsTestTags.YTDLP_CHANNEL),
                            )
                            TextButton(onClick = callbacks.onUpdateYtdlp, enabled = !state.ytdlpBusy) {
                                Text(stringResource(R.string.settings_update_ytdlp))
                            }
                        },
                    ),
            )
        }

        item { SectionTitle(R.string.settings_section_backup) }
        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            Text(
                                text = stringResource(R.string.settings_backup_summary),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = callbacks.onExportBackup) {
                                    Text(stringResource(R.string.settings_export))
                                }
                                TextButton(onClick = callbacks.onImportBackup) {
                                    Text(stringResource(R.string.settings_import))
                                }
                            }
                        },
                    ),
            )
        }

        item { SectionTitle(R.string.settings_section_diagnostics) }
        item {
            SegmentedGroup(
                items =
                    listOf(
                        {
                            SwitchRow(
                                title = stringResource(R.string.settings_sentry),
                                subtitle = stringResource(R.string.settings_sentry_summary),
                                checked = state.settings.sentryEnabled,
                                tag = SettingsTestTags.SENTRY,
                                onChange = callbacks.onSentryEnabled,
                            )
                        },
                        {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = callbacks.onCopyDiagnostics) {
                                    Text(stringResource(R.string.settings_copy_log))
                                }
                                TextButton(onClick = callbacks.onShareDiagnostics) {
                                    Text(stringResource(R.string.settings_share_log))
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text(
                                text = stringResource(R.string.settings_version, appVersion, gitHash),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    ),
            )
        }
    }
}

@Composable
private fun HubCategoryRow(
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    summary: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SegmentedGroup(items: List<@Composable () -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        items.forEachIndexed { index, itemContent ->
            Surface(
                shape = settingsSegmentedShape(index, items.size),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp)) {
                    itemContent()
                }
            }
        }
    }
}

private fun settingsSegmentedShape(
    index: Int,
    count: Int,
): RoundedCornerShape {
    val outer = 24.dp
    val inner = 8.dp
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 ->
            RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

private enum class IntervalEditor(
    val titleRes: Int,
) {
    YOUTUBE(R.string.settings_youtube_interval),
    STORIES(R.string.settings_stories_interval),
    POSTS(R.string.settings_posts_interval),
    ;

    fun current(settings: AppSettings): Long =
        when (this) {
            YOUTUBE -> settings.watchYoutubeIntervalMinutes
            STORIES -> settings.watchInstagramStoriesIntervalHours
            POSTS -> settings.watchInstagramPostsIntervalHours
        }
}

@Composable
private fun SectionTitle(resourceId: Int) {
    Text(
        text = stringResource(resourceId).uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.testTag(tag).semantics { contentDescription = title },
        )
    }
}

@Composable
private fun ValueRow(
    title: String,
    value: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ChipSelector(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    tagFor: ((String) -> String)? = null,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items(options) { (value, label) ->
            val isSelected = value == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(value) },
                label = { Text(label) },
                shape = if (isSelected) CircleShape else RoundedCornerShape(12.dp),
                colors =
                    FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                border = null,
                leadingIcon =
                    if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                modifier = if (tagFor != null) Modifier.testTag(tagFor(value)) else Modifier,
            )
        }
    }
}

@Composable
private fun CookieRow(
    status: CookiePlatformStatus,
    highlighted: Boolean,
    onImport: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
) {
    val highlight by
        animateColorAsState(
            targetValue =
                if (highlighted) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    Color.Transparent
                },
            animationSpec = tween(durationMillis = COOKIE_HIGHLIGHT_FADE_MILLIS),
            label = "cookieHighlight",
        )
    Column(
        modifier = Modifier.fillMaxWidth().background(highlight, RoundedCornerShape(12.dp)),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(cookieLabel(status.platform)),
                style = MaterialTheme.typography.titleMedium,
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag(SettingsTestTags.cookie(status.platform)),
            )
            if (status.updatedAt != null) {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.settings_cookie_delete))
                }
            }
        }
        Text(
            text = cookieStatusLabel(status),
            style = MaterialTheme.typography.bodySmall,
            color =
                if (status.expired) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onImport) {
                Text(stringResource(R.string.settings_cookie_import))
            }
            TextButton(onClick = onPaste) {
                Text(stringResource(R.string.settings_cookie_paste))
            }
        }
    }
}

@Composable
private fun cookieStatusLabel(status: CookiePlatformStatus): String {
    val updatedAt = status.updatedAt
    return when {
        updatedAt == null -> stringResource(R.string.settings_cookie_not_imported)
        status.expired -> stringResource(R.string.settings_cookie_expired, COOKIE_TIME.format(updatedAt))
        else -> stringResource(R.string.settings_cookie_updated, COOKIE_TIME.format(updatedAt))
    }
}

@Composable
private fun TextFieldDialog(
    title: String,
    initialValue: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
private fun PasteCookieDialog(
    platform: Platform,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.settings_cookie_paste_title, cookieName(platform)))
        },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth().height(180.dp),
                placeholder = { Text(stringResource(R.string.settings_cookie_paste_hint)) },
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }, enabled = value.isNotBlank()) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { (label, value) ->
                    TextButton(
                        onClick = { onSelect(value) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f),
                        )
                        if (value == selected) {
                            Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
private fun playerOptions(): List<Pair<String, String>> =
    listOf(
        PlayerMode.BUILT_IN.value to stringResource(R.string.settings_player_built_in),
        PlayerMode.SYSTEM_CHOOSER.value to stringResource(R.string.settings_player_ask),
    )

@Composable
private fun themeOptions(): List<Pair<String, String>> =
    ThemeMode.entries.map { mode -> mode.value to stringResource(mode.labelRes()) }

private fun ThemeMode.labelRes(): Int =
    when (this) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    }

@Composable
private fun youtubeEngineOptions(): List<Pair<String, String>> =
    YouTubeEngine.entries.map { engine -> engine.value to stringResource(engine.labelRes()) }

@Composable
private fun threadsEngineOptions(): List<Pair<String, String>> =
    ThreadsEngine.entries.map { engine -> engine.value to stringResource(engine.labelRes()) }

private fun YouTubeEngine.labelRes(): Int =
    when (this) {
        YouTubeEngine.DEFAULT -> R.string.settings_engine_default
        YouTubeEngine.SAVEVIDS -> R.string.settings_engine_savevids
    }

private fun ThreadsEngine.labelRes(): Int =
    when (this) {
        ThreadsEngine.DEFAULT -> R.string.settings_engine_default
        ThreadsEngine.ANDROID -> R.string.settings_engine_android
        ThreadsEngine.LOVETHREADS -> R.string.settings_engine_lovethreads
    }

@Composable
private fun retentionLabel(days: Long): String =
    when (days) {
        1L -> stringResource(R.string.settings_retention_1)
        3L -> stringResource(R.string.settings_retention_3)
        7L -> stringResource(R.string.settings_retention_7)
        14L -> stringResource(R.string.settings_retention_14)
        30L -> stringResource(R.string.settings_retention_30)
        90L -> stringResource(R.string.settings_retention_90)
        else -> "${days}d"
    }

@Composable
private fun intervalLabel(
    value: Long,
    minutes: Boolean,
): String =
    if (minutes) {
        stringResource(R.string.settings_interval_minutes, value)
    } else {
        stringResource(R.string.settings_interval_hours, value)
    }

@Composable
private fun resumeDurationLabel(milliseconds: Long): String =
    if (milliseconds < 60_000) {
        stringResource(R.string.settings_resume_playback_seconds, (milliseconds / 1_000).toInt())
    } else {
        stringResource(R.string.settings_resume_playback_minutes, (milliseconds / 60_000).toInt())
    }

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    val text = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
    return "$text ${units[index]}"
}

private fun cookieLabel(platform: Platform): Int =
    when (platform) {
        Platform.YOUTUBE -> R.string.settings_cookie_youtube
        Platform.REDDIT -> R.string.settings_cookie_reddit
        Platform.THREADS -> R.string.settings_cookie_threads
        Platform.INSTAGRAM -> R.string.settings_cookie_instagram
        else -> R.string.settings_cookie_youtube
    }

@Composable
private fun cookieName(platform: Platform): String = stringResource(cookieLabel(platform))

/** Item index of the cookie section inside the Engines subpage. */
private const val COOKIE_SECTION_ITEM: Int = 2

/** How long the requested cookie row stays highlighted. */
private const val COOKIE_HIGHLIGHT_MILLIS: Long = 3_000

/** Fade duration of the cookie row highlight. */
private const val COOKIE_HIGHLIGHT_FADE_MILLIS: Int = 450

private val COOKIE_TIME: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
