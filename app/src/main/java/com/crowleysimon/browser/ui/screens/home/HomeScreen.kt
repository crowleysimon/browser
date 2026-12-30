package com.crowleysimon.browser.ui.screens.home

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.crowleysimon.family.ui.input.isInitialPress
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.MutedText
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.Softkey
import com.crowleysimon.family.ui.components.SoftkeyBar
import com.crowleysimon.family.ui.icons.FamilyIcons
import com.crowleysimon.family.ui.input.numberShortcut
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.nav.HomeFilter
import kotlinx.coroutines.launch

private enum class HomeFocusRegion { Address, Filter, List }

/**
 * The Home screen: address row, filter chips and list, chained with the kit's
 * focus flow (up from the list reaches the address row directly; Down from the
 * address row reaches the filter). `*` opens the More menu via the
 * AppController override.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val controller = LocalAppController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var focusRegion by rememberSaveable { mutableStateOf(HomeFocusRegion.Address) }
    var addressRowFocused by remember { mutableStateOf(true) }
    var filterFocused by remember { mutableStateOf(false) }
    val addressRowFocus = remember { FocusRequester() }
    val filterFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }
    val overrideOwner = remember { Any() }

    LaunchedEffect(state.current.size) {
        selected = selected.coerceIn(0, state.current.lastIndex.coerceAtLeast(0))
    }

    // Claim real focus on entry. `addressRowFocused` is only a drawing flag
    // seeded to true, and the list below has autoFocus = false because focus is
    // meant to land on the address row -- so without this nothing holds focus
    // and every D-pad key is dead. Compose focus is not part of saved state, so
    // returning here after a Back must re-request the region that held it last,
    // not always the address row: a remembered list row is only actionable if
    // the list still owns focus.
    LaunchedEffect(Unit) {
        when (focusRegion) {
            HomeFocusRegion.Address -> addressRowFocus.requestFocus()
            HomeFocusRegion.Filter -> filterFocus.requestFocus()
            HomeFocusRegion.List -> {
                if (state.current.isNotEmpty()) {
                    listFocus.requestFocus()
                } else {
                    addressRowFocus.requestFocus()
                }
            }
        }
    }

    // Re-registered on every recomposition so the closure reads fresh state.
    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            when (key) {
                HardwareKey.Star -> {
                    viewModel.pushMore(state.current.getOrNull(selected)?.url)
                    true
                }

                else -> false
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    HomeContent(
        state = state,
        selected = selected,
        addressRowFocused = addressRowFocused,
        filterFocused = filterFocused,
        onSelectedChange = { selected = it },
        onAddressRowFocusedChange = {
            addressRowFocused = it
            if (it) {
                filterFocused = false
                focusRegion = HomeFocusRegion.Address
            }
        },
        onFilterFocusedChange = {
            filterFocused = it
            if (it) {
                addressRowFocused = false
                focusRegion = HomeFocusRegion.Filter
            }
        },
        onListFocusedChange = { focusRegion = HomeFocusRegion.List },
        onActivateRow = viewModel::activate,
        onOpenAddress = viewModel::openAddress,
        onOpenTabs = viewModel::openTabs,
        onCycleFilter = { viewModel.selectFilter(left = false) },
        onMore = { controller.handleKey(HardwareKey.Star) },
        addressRowFocus = addressRowFocus,
        filterFocus = filterFocus,
        listFocus = listFocus,
        // The numbered badges are drawn whatever region owns focus, so 1-9 must
        // open the Nth row from the address row and filter too -- not only from
        // the list, whose DpadList handles the digits while it has focus.
        // 0 opens the tab switcher from any region whenever tabs are open.
        modifier = Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (event.key == Key.Zero && state.tabCount > 0) {
                if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                    return@onPreviewKeyEvent true
                }
                viewModel.openTabs()
                return@onPreviewKeyEvent true
            }
            if (focusRegion == HomeFocusRegion.List || state.filter != HomeFilter.BOOKMARKS) {
                return@onPreviewKeyEvent false
            }
            val number = event.key.numberShortcut() ?: return@onPreviewKeyEvent false
            if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                return@onPreviewKeyEvent true
            }
            val row = state.current.getOrNull(number - 1)
                ?: return@onPreviewKeyEvent false
            selected = number - 1
            viewModel.activate(row.url)
            true
        },
    )
}

/**
 * Rendering-only Home (testable without VM/controller). Strings come from
 * resources; tests pin the literal copy.
 */
@Composable
fun HomeContent(
    state: HomeState,
    selected: Int,
    addressRowFocused: Boolean,
    filterFocused: Boolean,
    onSelectedChange: (Int) -> Unit,
    onAddressRowFocusedChange: (Boolean) -> Unit,
    onFilterFocusedChange: (Boolean) -> Unit,
    onActivateRow: (url: String) -> Unit,
    onOpenAddress: () -> Unit,
    onCycleFilter: () -> Unit,
    onMore: () -> Unit,
    onOpenTabs: () -> Unit = {},
    onListFocusedChange: () -> Unit = {},
    modifier: Modifier = Modifier,
    addressRowFocus: FocusRequester = remember { FocusRequester() },
    filterFocus: FocusRequester = remember { FocusRequester() },
    listFocus: FocusRequester = remember { FocusRequester() },
) {
    val focusScope = rememberCoroutineScope()
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.app_name),
            subtitle = if (state.filter == HomeFilter.BOOKMARKS) {
                stringResource(R.string.home_subtitle_bookmarks)
            } else {
                stringResource(R.string.home_subtitle_recents)
            },
        )
        FocusableRow(
            focused = addressRowFocused,
            onClick = onOpenAddress,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .focusRequester(addressRowFocus)
                .onFocusChanged { onAddressRowFocusedChange(it.isFocused) }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionCenter, Key.Enter -> {
                            // Opening the address bar is an action, so a held OK
                            // must not push it over and over.
                            if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                                return@onPreviewKeyEvent true
                            }
                            onOpenAddress()
                            true
                        }

                        Key.DirectionDown -> {
                            filterFocus.requestFocus()
                            true
                        }

                        else -> false
                    }
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.home_address),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    imageVector = FamilyIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        // Up from the filter returns to the address row before the filter bar
        // sees the key (parent preview handlers run first).
        Box(
            modifier = Modifier
                .onFocusChanged { onFilterFocusedChange(it.hasFocus) }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                        addressRowFocus.requestFocus()
                        true
                    } else {
                        false
                    }
                },
        ) {
            HomeFilterBar(
                active = state.filter,
                focused = filterFocused,
                // Only two filters, so choosing the other one is the existing
                // cycle; the bar itself calls this only for an inactive chip.
                onSelect = { onCycleFilter() },
                onEnterList = {
                    // Request focus after the key frame: moving it while the
                    // filter is still dispatching the key can leave focus on the
                    // chip, and then a one-row list can never be opened from the
                    // keypad. With no rows to land on, fall back to the address
                    // row rather than leaving Down as a dead key.
                    focusScope.launch {
                        withFrameNanos { }
                        if (state.current.isEmpty()) {
                            addressRowFocus.requestFocus()
                        } else {
                            listFocus.requestFocus()
                        }
                    }
                },
                onFocused = { onFilterFocusedChange(true) },
                focusRequester = filterFocus,
            )
        }
        if (state.current.isEmpty()) {
            val emptyText = if (state.filter == HomeFilter.BOOKMARKS) {
                stringResource(R.string.home_empty_bookmarks)
            } else {
                stringResource(R.string.home_empty_recents)
            }
            val emptyHint = if (state.filter == HomeFilter.BOOKMARKS) {
                stringResource(R.string.home_empty_bookmarks_hint)
            } else {
                stringResource(R.string.home_empty_recents_hint)
            }
            EmptyState(
                title = emptyText,
                subtitle = emptyHint,
                modifier = Modifier.weight(1f),
            )
        } else {
            key(state.filter) {
                val numbered = state.filter == HomeFilter.BOOKMARKS
                val indexed = state.current.mapIndexed { index, row -> index to row }
                DpadList(
                    items = indexed,
                    keyOf = { (_, row) -> "${state.filter.name}:${row.id}" },
                    selectedIndex = selected,
                    onSelectedIndexChange = onSelectedChange,
                    onConfirm = { (_, row) -> onActivateRow(row.url) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onFocusChanged { if (it.isFocused) onListFocusedChange() },
                    focusRequester = listFocus,
                    autoFocus = false,
                    numberedItems = if (numbered) indexed.size.coerceAtMost(9) else 0,
                    onVerticalMove = { index, down ->
                        if (!down && index == 0) {
                            onAddressRowFocusedChange(true)
                            addressRowFocus.requestFocus()
                            true
                        } else {
                            false
                        }
                    },
                    onHorizontal = { _ ->
                        onCycleFilter()
                        true
                    },
                ) { (index, item), focused ->
                    FocusableRow(
                        focused = focused,
                        shortcutNumber = if (numbered) shortcutNumberFor(index) else null,
                        hideShortcutSemantics = numbered,
                        onClick = { onActivateRow(item.url) },
                    ) {
                        Text(
                            text = item.title,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = if (numbered) Modifier.numberedSemantics(index, item.title) else Modifier,
                        )
                        MutedText(text = item.url)
                    }
                }
            }
        }
        SoftkeyBar(
            left = Softkey(key = "Call", label = stringResource(R.string.hint_address), onClick = onOpenAddress),
            center = Softkey(key = "*", label = stringResource(R.string.hint_more), onClick = onMore),
            right = if (state.tabCount > 0) {
                Softkey(
                    key = "0",
                    label = stringResource(R.string.home_hint_tabs, state.tabCount),
                    onClick = onOpenTabs,
                )
            } else {
                null
            },
        )
    }
}
