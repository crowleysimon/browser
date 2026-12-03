package com.crowleysimon.browser.ui.screens.more

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen

@Composable
private fun moreActionLabel(action: MoreAction): String = when (action) {
    MoreAction.BOOKMARKS -> stringResource(R.string.more_open_bookmarks)
    MoreAction.HISTORY -> stringResource(R.string.more_open_history)
    MoreAction.SETTINGS -> stringResource(R.string.more_open_settings)
    MoreAction.DELETE_BOOKMARK -> stringResource(R.string.more_delete_bookmark)
    MoreAction.CLEAR_HISTORY -> stringResource(R.string.more_clear_history)
}

/**
 * The pushed More menu (never an overlay): navigation shortcuts plus a
 * filter-contextual destructive action with a confirm dialog composed
 * conditionally (podcasts pattern). The list moves itself; no key handling
 * of its own.
 */
@Composable
fun MoreScreen(
    screen: Screen.More,
    navigator: Navigator,
    viewModel: MoreViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val controller = LocalAppController.current
    var selected by rememberSaveable { mutableIntStateOf(0) }

    // The modal guard is raised in the same event that asks for the dialog,
    // before it composes, so a key delivered in that window cannot fall through.
    val activate: (Int) -> Unit = { index ->
        if (viewModel.activate(index)) {
            controller.modalOpen = true
        }
    }

    LaunchedEffect(screen) {
        viewModel.openFor(screen.homeFilter, screen.focusedUrl)
    }
    LaunchedEffect(state.rows.size) {
        selected = selected.coerceIn(0, state.rows.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.more_title))
        DpadList(
            items = state.rows,
            keyOf = { it.id },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { row -> activate(state.rows.indexOf(row)) },
            numberedItems = state.rows.size.coerceAtMost(9),
            selectionVisible = !state.pendingConfirm,
            modifier = Modifier.weight(1f),
        ) { item, focused ->
            val index = state.rows.indexOf(item)
            val label = moreActionLabel(item.action)
            FocusableRow(
                focused = focused,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
                onClick = { activate(index) },
            ) {
                Text(
                    text = label,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.numberedSemantics(index, label),
                )
            }
        }
        HintBar(hints = emptyList())
    }

    if (state.pendingConfirm) {
        val isDelete = state.pendingAction == MoreAction.DELETE_BOOKMARK
        ConfirmDialog(
            title = stringResource(
                if (isDelete) R.string.delete_confirm_title else R.string.clear_history_confirm_title,
            ),
            message = if (isDelete) {
                screen.focusedUrl ?: ""
            } else {
                stringResource(R.string.clear_history_confirm_message)
            },
            confirmLabel = stringResource(
                if (isDelete) R.string.delete_confirm_button else R.string.clear_history_confirm_button,
            ),
            onConfirm = viewModel::confirmDelete,
            onDismiss = viewModel::cancelDelete,
        )
    }
}
