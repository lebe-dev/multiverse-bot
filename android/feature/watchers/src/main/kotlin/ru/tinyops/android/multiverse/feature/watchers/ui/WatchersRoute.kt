@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.watchers.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.feature.watchers.R

/** Watchers screen entry point with navigation and link handling. */
@Composable
fun WatchersRoute(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WatchersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val message = state.message?.let { context.getString(messageRes(it)) }

    LaunchedEffect(state.message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            viewModel.dismissMessage()
        }
    }

    WatchersScreen(
        state = state,
        modifier = modifier,
        snackbarHostState = snackbar,
        header = header,
        callbacks =
            WatchersCallbacks(
                onSelectKind = viewModel::selectKind,
                onRefresh = viewModel::refresh,
                onSubscribe = viewModel::subscribe,
                onUnsubscribe = viewModel::unsubscribe,
                onDownload = viewModel::download,
                onOpen = { event -> openOriginal(context, event, scope, snackbar) },
            ),
    )
}

private fun openOriginal(
    context: Context,
    event: WatcherEvent,
    scope: kotlinx.coroutines.CoroutineScope,
    snackbar: SnackbarHostState,
) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(event.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (missing: ActivityNotFoundException) {
        scope.launch { snackbar.showSnackbar(context.getString(R.string.watchers_error_open)) }
    }
}

internal fun messageRes(message: WatcherMessage): Int =
    when (message) {
        WatcherMessage.INVALID_INPUT -> R.string.watchers_error_invalid
        WatcherMessage.LIMIT_REACHED -> R.string.watchers_error_limit
        WatcherMessage.ALREADY_SUBSCRIBED -> R.string.watchers_error_already
        WatcherMessage.NOT_SUBSCRIBED -> R.string.watchers_error_not_subscribed
        WatcherMessage.FAILED -> R.string.watchers_error_failed
        WatcherMessage.DOWNLOAD_FAILED -> R.string.watchers_error_download
    }
