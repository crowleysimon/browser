package com.crowleysimon.browser.ui.screens.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.MutedText
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor

/**
 * Keypad-first tab switcher: numbered 1–9 list of open tabs, `*`/Call opens a
 * new tab via the address bar, and `#` closes the focused tab.
 */
@Composable
fun TabsScreen(
    viewModel: TabsViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val controller = LocalAppController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    // Tracks whether this entry has seeded `selected` from the active tab, so
    // focus memory survives while the screen stays on the back stack but a
    // freshly pushed entry re-seeds instead of restoring a stale row.
    var seeded by rememberSaveable { mutableStateOf(false) }
    val overrideOwner = remember { Any() }

    LaunchedEffect(state.rows.size) {
        if (!seeded && state.rows.isNotEmpty()) {
            selected = state.activeIndex.coerceIn(0, state.rows.lastIndex.coerceAtLeast(0))
            seeded = true
        } else {
            selected = selected.coerceIn(0, state.rows.lastIndex.coerceAtLeast(0))
        }
    }

    val closeSelected: () -> Unit = {
        state.rows.getOrNull(selected)?.let { viewModel.closeTab(it.id) }
    }
    val openSelected: () -> Unit = {
        state.rows.getOrNull(selected)?.let { viewModel.selectTab(it.id) }
    }

    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            when (key) {
                HardwareKey.Star, HardwareKey.Call -> {
                    viewModel.newTab()
                    true
                }

                HardwareKey.Pound -> {
                    closeSelected()
                    true
                }
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    TabsContent(
        state = state,
        selected = selected,
        onSelectedChange = { selected = it },
        onSelectTab = viewModel::selectTab,
        onOpenSelected = openSelected,
        onNewTab = viewModel::newTab,
        onCloseSelected = closeSelected,
    )
}

@Composable
fun TabsContent(
    state: TabsUiState,
    selected: Int,
    onSelectedChange: (Int) -> Unit,
    onSelectTab: (String) -> Unit,
    onOpenSelected: () -> Unit,
    onNewTab: () -> Unit,
    onCloseSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.tabs_title),
            subtitle = if (state.rows.isEmpty()) {
                null
            } else {
                pluralStringResource(R.plurals.tabs_open_count, state.rows.size, state.rows.size)
            },
        )
        if (state.rows.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.tabs_empty),
                subtitle = stringResource(R.string.tabs_empty_hint),
                modifier = Modifier.weight(1f),
            )
        } else {
            val indexed = state.rows.mapIndexed { index, row -> index to row }
            DpadList(
                items = indexed,
                keyOf = { (_, row) -> row.id },
                selectedIndex = selected,
                onSelectedIndexChange = onSelectedChange,
                onConfirm = { (_, row) -> onSelectTab(row.id) },
                numberedItems = indexed.size.coerceAtMost(9),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { (index, item), focused ->
                FocusableRow(
                    focused = focused,
                    shortcutNumber = shortcutNumberFor(index),
                    hideShortcutSemantics = true,
                    onClick = { onSelectTab(item.id) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.title,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .numberedSemantics(index, item.title),
                        )
                        if (item.isActive) {
                            Text(
                                text = stringResource(R.string.tabs_current_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    MutedText(text = item.url)
                }
            }
        }
        val hints = if (state.rows.isEmpty()) {
            listOf(
                Hint(key = "*", label = stringResource(R.string.hint_new_tab), onClick = onNewTab),
            )
        } else {
            listOf(
                Hint(key = "OK", label = stringResource(R.string.hint_open), onClick = onOpenSelected),
                Hint(key = "*", label = stringResource(R.string.hint_new_tab), onClick = onNewTab),
                Hint(key = "#", label = stringResource(R.string.hint_close_tab), onClick = onCloseSelected),
            )
        }
        HintBar(hints = hints)
    }
}
