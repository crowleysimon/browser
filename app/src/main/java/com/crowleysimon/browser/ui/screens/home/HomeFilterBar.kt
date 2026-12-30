package com.crowleysimon.browser.ui.screens.home

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.family.ui.components.HomeTabs
import com.crowleysimon.family.ui.input.isInitialPress

/**
 * Recessed v2 segmented tabs (`Recents | Bookmarks`) wrapping [HomeTabs] with
 * Home's single-target D-pad focus handoff (`←`/`→`/`OK` switch tabs, `↓`
 * enters the list, `↑` is handled by the parent back to the address row).
 */
@Composable
fun HomeFilterBar(
    active: HomeFilter,
    focused: Boolean,
    onSelect: (HomeFilter) -> Unit,
    onEnterList: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        onFocused()
                        onSelect(active.other())
                        true
                    }

                    Key.DirectionCenter, Key.Enter -> {
                        if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                            return@onPreviewKeyEvent true
                        }
                        onFocused()
                        onSelect(active.other())
                        true
                    }

                    Key.DirectionDown -> {
                        onEnterList()
                        true
                    }

                    else -> false
                }
            },
    ) {
        HomeTabs(
            labels = listOf(
                stringResource(R.string.home_filter_recents),
                stringResource(R.string.home_filter_bookmarks),
            ),
            selectedIndex = if (active == HomeFilter.RECENTS) 0 else 1,
            focused = focused,
            onSelect = { index ->
                // A touch tap changes the filter without moving Compose focus.
                // Claim focus for the bar so the address row drops its focus
                // visuals (single-focus exclusivity).
                focusRequester.requestFocus()
                onFocused()
                val target = if (index == 0) HomeFilter.RECENTS else HomeFilter.BOOKMARKS
                if (target != active) onSelect(target)
            },
        )
    }
}

/** The other filter; Home has exactly two, so this is also the cycle target. */
private fun HomeFilter.other(): HomeFilter = when (this) {
    HomeFilter.RECENTS -> HomeFilter.BOOKMARKS
    HomeFilter.BOOKMARKS -> HomeFilter.RECENTS
}
