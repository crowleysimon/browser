package com.crowleysimon.browser.ui.screens.lists

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.components.ConfirmDialog
import com.crowleysimon.browser.ui.nav.HardwareKey

/**
 * Bookmarks screen: numbered self-moving list, `*` deletes the focused
 * bookmark after a confirm dialog (composed conditionally, podcasts pattern).
 */
@Composable
fun BookmarksScreen(
    viewModel: BookmarksViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val controller = LocalAppController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var pendingDeleteUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val overrideOwner = remember { Any() }

    androidx.compose.runtime.LaunchedEffect(state.rows.size) {
        selected = selected.coerceIn(0, state.rows.lastIndex.coerceAtLeast(0))
    }

    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            when (key) {
                HardwareKey.Star -> {
                    state.rows.getOrNull(selected)?.let {
                        controller.modalOpen = true
                        pendingDeleteUrl = it.url
                    }
                    true
                }

                else -> false
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    ListContent(
        title = stringResource(R.string.bookmarks_title),
        emptyTitle = stringResource(R.string.bookmarks_empty),
        emptyHint = stringResource(R.string.home_empty_bookmarks_hint),
        rows = state.rows,
        selected = selected,
        onSelectedChange = { selected = it },
        onActivate = viewModel::activate,
        onMore = {
            state.rows.getOrNull(selected)?.let {
                controller.modalOpen = true
                pendingDeleteUrl = it.url
            }
        },
        moreLabel = stringResource(R.string.delete_confirm_button),
        // `*` only acts on a selected row, and the confirm owns the screen
        // while open; don't advertise a key that cannot fire.
        showMoreHint = state.rows.isNotEmpty() && pendingDeleteUrl == null,
        selectionVisible = pendingDeleteUrl == null,
    )

    val url = pendingDeleteUrl
    if (url != null) {
        ConfirmDialog(
            title = stringResource(R.string.delete_confirm_title),
            message = url,
            confirmLabel = stringResource(R.string.delete_confirm_button),
            onConfirm = {
                viewModel.delete(url)
                pendingDeleteUrl = null
            },
            onDismiss = { pendingDeleteUrl = null },
        )
    }
}

/**
 * History screen: numbered self-moving list, `*` clears all history after a
 * confirm.
 */
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val controller = LocalAppController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var pendingClear by rememberSaveable { mutableStateOf(false) }
    val overrideOwner = remember { Any() }

    androidx.compose.runtime.LaunchedEffect(state.rows.size) {
        selected = selected.coerceIn(0, state.rows.lastIndex.coerceAtLeast(0))
    }

    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            when (key) {
                HardwareKey.Star -> {
                    controller.modalOpen = true
                    pendingClear = true
                    true
                }

                else -> false
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    ListContent(
        title = stringResource(R.string.history_title),
        emptyTitle = stringResource(R.string.history_empty),
        emptyHint = stringResource(R.string.home_empty_recents_hint),
        rows = state.rows,
        selected = selected,
        onSelectedChange = { selected = it },
        onActivate = viewModel::activate,
        onMore = {
            controller.modalOpen = true
            pendingClear = true
        },
        moreLabel = stringResource(R.string.more_clear_history),
        selectionVisible = !pendingClear,
    )

    if (pendingClear) {
        ConfirmDialog(
            title = stringResource(R.string.clear_history_confirm_title),
            message = stringResource(R.string.clear_history_confirm_message),
            confirmLabel = stringResource(R.string.clear_history_confirm_button),
            onConfirm = {
                viewModel.clearAll()
                pendingClear = false
            },
            onDismiss = { pendingClear = false },
        )
    }
}
