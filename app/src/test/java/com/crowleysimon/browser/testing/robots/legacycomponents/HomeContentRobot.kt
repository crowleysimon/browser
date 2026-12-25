package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.screens.home.HomeContent
import com.crowleysimon.browser.ui.screens.home.HomeState

class HomeContentRobot : LegacyScreenTestHarness() {
    private var narrowFilter: MutableState<HomeFilter>? = null
    private var narrowFilterFocus: FocusRequester? = null

    fun show(state: HomeState) {
        setContent {
            HomeContent(
                state = state,
                selected = 0,
                addressRowFocused = false,
                filterFocused = false,
                onSelectedChange = {},
                onAddressRowFocusedChange = {},
                onFilterFocusedChange = {},
                onActivateRow = {},
                onOpenAddress = {},
                onCycleFilter = {},
                onMore = {},
            )
        }
    }

    fun assertContent() = withCompose {
        onNodeWithText("Address · Search").assertIsDisplayed()
        onNodeWithText("Recents").assertIsDisplayed()
        onNodeWithText("Bookmarks").assertIsDisplayed().assertIsSelected()
        onNodeWithText("1 Wiki").assertIsDisplayed()
        onNodeWithText("2 Mail").assertIsDisplayed()
        onNodeWithText("More").assertExists()
    }

    fun showTwoHundredDpWidth() {
        val filter = mutableStateOf(HomeFilter.RECENTS)
        val filterFocus = FocusRequester()
        narrowFilter = filter
        narrowFilterFocus = filterFocus
        setContent {
            Box(Modifier.size(width = 200.dp, height = 400.dp)) {
                HomeContent(
                    state = HomeState(filter = filter.value),
                    selected = 0,
                    addressRowFocused = false,
                    filterFocused = true,
                    onSelectedChange = {},
                    onAddressRowFocusedChange = {},
                    onFilterFocusedChange = {},
                    onActivateRow = {},
                    onOpenAddress = {},
                    onCycleFilter = {
                        filter.value = if (filter.value == HomeFilter.RECENTS) {
                            HomeFilter.BOOKMARKS
                        } else {
                            HomeFilter.RECENTS
                        }
                    },
                    onMore = {},
                    filterFocus = filterFocus,
                )
            }
        }
    }

    fun assertNarrowFilterContent() = withCompose {
        onNodeWithText("Recents").assertIsDisplayed().assertIsSelected()
        onNodeWithText("Bookmarks").assertIsDisplayed()
        onNodeWithText("Filter").assertIsDisplayed()
    }

    fun focusNarrowFilter() = runOnIdle {
        checkNotNull(narrowFilterFocus).requestFocus()
    }

    fun pressLeftOnRoot() = withCompose {
        onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
    }

    fun selectedNarrowFilter(): HomeFilter = checkNotNull(narrowFilter).value

    fun assertBookmarksSelected() = withCompose {
        onNodeWithText("Bookmarks").assertIsSelected()
    }
}
