package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.screens.more.MoreScreen
import com.crowleysimon.browser.ui.screens.more.MoreViewModel

class MoreScreenRobot : LegacyScreenTestHarness() {
    fun show(focusedUrl: String?) {
        val navigator = Navigator()
        val viewModel = MoreViewModel(FakeHistorySource(), FakeBookmarkSource(), navigator)
        val controller = AppController(navigator)
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                MoreScreen(
                    screen = Screen.More(HomeFilter.BOOKMARKS, focusedUrl = focusedUrl),
                    navigator = navigator,
                    viewModel = viewModel,
                )
            }
        }
        waitForIdle()
    }

    fun assertOnlyObviousActions() = withCompose {
        onNodeWithText("1 Bookmarks").assertIsDisplayed()
        onNodeWithText("Back").assertDoesNotExist()
        onNodeWithText("OK").assertDoesNotExist()
    }

    fun assertRowsFromFocusedBookmark() = withCompose {
        onNodeWithText("1 Bookmarks").assertExists()
        onNodeWithText("2 History").assertExists()
        onNodeWithText("3 Settings").assertExists()
        onNodeWithText("4 Delete bookmark").assertExists()
    }

    fun assertDeleteOmitted() = withCompose {
        onNodeWithText("4 Delete bookmark").assertDoesNotExist()
        onNodeWithText("3 Settings").assertExists()
    }
}
