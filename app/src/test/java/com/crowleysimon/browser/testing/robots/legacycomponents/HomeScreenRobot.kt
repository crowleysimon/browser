package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.screens.home.HomeScreen
import com.crowleysimon.browser.ui.screens.home.HomeViewModel

class HomeScreenRobot : LegacyScreenTestHarness() {
    fun show(viewModel: HomeViewModel, controller: AppController) {
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                HomeScreen(viewModel = viewModel)
            }
        }
        waitForIdle()
    }

    fun assertRecentsContent() {
        withCompose {
            onNodeWithText(str(R.string.app_name)).assertIsDisplayed()
            onNodeWithText(str(R.string.home_subtitle_recents), substring = true)
                .assertIsDisplayed()
            onNodeWithText(str(R.string.home_address)).assertIsDisplayed()
            onNodeWithText(str(R.string.home_filter_recents))
                .assertIsDisplayed()
                .assertIsSelected()
            onNodeWithText(str(R.string.home_filter_bookmarks))
                .assertIsDisplayed()
                .assertIsNotSelected()
            onNodeWithText("1 Alpha").assertIsDisplayed()
            onNodeWithText("2 Beta").assertIsDisplayed()
            onNodeWithText(str(R.string.hint_more)).assertIsDisplayed()
        }
        assertHintBarPinned(str(R.string.hint_more))
    }

    fun assertRecentsEmptyState() = withCompose {
        onNodeWithText(str(R.string.home_empty_recents)).assertIsDisplayed()
        onNodeWithText(str(R.string.home_empty_recents_hint)).assertIsDisplayed()
    }

    fun clickMoreHint() = withCompose {
        onNodeWithText(str(R.string.hint_more)).performClick()
    }

    fun clickAddressRow() = withCompose {
        onNodeWithText(str(R.string.home_address)).performClick()
    }

    fun clickBookmarksFilter() = withCompose {
        onNodeWithText(str(R.string.home_filter_bookmarks)).performClick()
    }

    fun assertBookmarksContent() = withCompose {
        onNodeWithText(str(R.string.home_filter_bookmarks)).assertIsSelected()
        onNodeWithText(str(R.string.home_subtitle_bookmarks), substring = true)
            .assertIsDisplayed()
        onNodeWithText("1 Wiki").assertIsDisplayed()
    }
}
