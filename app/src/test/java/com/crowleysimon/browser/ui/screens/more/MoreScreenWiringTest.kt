package com.crowleysimon.browser.ui.screens.more

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Guards the C3 regression: Screen.More must flow into MoreScreen so the
 * menu is populated in production (rows were previously empty forever).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MoreScreenWiringTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun moreScreen_populatesRowsFromTheScreenEntry() {
        val navigator = Navigator()
        val viewModel = MoreViewModel(FakeHistorySource(), FakeBookmarkSource(), navigator)
        val controller = AppController(navigator)
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                MoreScreen(
                    screen = Screen.More(HomeFilter.BOOKMARKS, focusedUrl = "https://bm1.org"),
                    navigator = navigator,
                    viewModel = viewModel,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("1 Bookmarks").assertExists()
        compose.onNodeWithText("2 History").assertExists()
        compose.onNodeWithText("3 Settings").assertExists()
        compose.onNodeWithText("4 Delete bookmark").assertExists()
    }

    @Test
    fun moreScreen_withoutFocusedRow_omitsDelete() {
        val navigator = Navigator()
        val viewModel = MoreViewModel(FakeHistorySource(), FakeBookmarkSource(), navigator)
        val controller = AppController(navigator)
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                MoreScreen(
                    screen = Screen.More(HomeFilter.BOOKMARKS, focusedUrl = null),
                    navigator = navigator,
                    viewModel = viewModel,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("4 Delete bookmark").assertDoesNotExist()
        compose.onNodeWithText("3 Settings").assertExists()
    }
}
