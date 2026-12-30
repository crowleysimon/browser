package com.crowleysimon.browser.ui.screens.more

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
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
 * MoreScreen has only obvious list actions (numbered rows + Back), so its
 * HintBar passes an empty list and hides the dock completely.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MoreScreenHintBarLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun moreScreen_hidesHintBarWhenOnlyObviousActionsExist() {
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

        compose.onNodeWithText("1 Bookmarks").assertIsDisplayed()
        compose.onNodeWithText("Back").assertDoesNotExist()
        compose.onNodeWithText("OK").assertDoesNotExist()
    }
}
