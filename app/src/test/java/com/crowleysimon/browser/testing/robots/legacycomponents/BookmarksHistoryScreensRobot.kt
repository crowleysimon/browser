package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.screens.lists.BookmarksScreen
import com.crowleysimon.browser.ui.screens.lists.BookmarksViewModel
import com.crowleysimon.browser.ui.screens.lists.HistoryScreen
import com.crowleysimon.browser.ui.screens.lists.HistoryViewModel

class BookmarksHistoryScreensRobot : LegacyScreenTestHarness() {
    private var showHistoryScreen: MutableState<Boolean>? = null

    fun showBookmarks(viewModel: BookmarksViewModel, controller: AppController) {
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                BookmarksScreen(viewModel = viewModel)
            }
        }
        waitForIdle()
    }

    fun showHistory(viewModel: HistoryViewModel, controller: AppController) {
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                HistoryScreen(viewModel = viewModel)
            }
        }
        waitForIdle()
    }

    fun showEmptyListsSwitch(
        bookmarksViewModel: BookmarksViewModel,
        historyViewModel: HistoryViewModel,
        controller: AppController,
    ) {
        val showHistory = mutableStateOf(false)
        showHistoryScreen = showHistory
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                if (showHistory.value) {
                    HistoryScreen(viewModel = historyViewModel)
                } else {
                    BookmarksScreen(viewModel = bookmarksViewModel)
                }
            }
        }
        waitForIdle()
    }

    fun assertBookmarksTitleRowsAndDeleteHint() {
        withCompose {
            onNodeWithText(str(R.string.bookmarks_title)).assertIsDisplayed()
            onNodeWithText("1 Mark 1").assertIsDisplayed()
            onNodeWithText("https://bm1.org").assertIsDisplayed()
            onNodeWithText(str(R.string.delete_confirm_button)).assertIsDisplayed()
        }
        assertHintBarPinned(str(R.string.delete_confirm_button))
    }

    fun assertDeleteHintNamesDestructiveAction() = withCompose {
        onNodeWithText(str(R.string.delete_confirm_button)).assertIsDisplayed()
        onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
    }

    fun assertBookmarksEmptyCopy() = withCompose {
        onNodeWithText(str(R.string.bookmarks_empty)).assertIsDisplayed()
        onNodeWithText(str(R.string.home_empty_bookmarks_hint)).assertIsDisplayed()
        onAllNodesWithText(str(R.string.history_empty)).assertCountEquals(0)
    }

    fun assertBookmarksNextStepHint() = withCompose {
        onNodeWithText(str(R.string.home_empty_bookmarks_hint)).assertIsDisplayed()
    }

    fun switchToHistory() {
        checkNotNull(showHistoryScreen).value = true
    }

    fun assertHistoryNextStepHint() = withCompose {
        onNodeWithText(str(R.string.home_empty_recents_hint)).assertIsDisplayed()
    }

    fun assertNoDeleteHint() = withCompose {
        onNodeWithTag("hint-*").assertDoesNotExist()
        onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
    }

    fun assertClearHistoryHint() = withCompose {
        onNodeWithText(str(R.string.more_clear_history)).assertIsDisplayed()
        onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
    }

    fun assertHistoryTitleAndRows() = withCompose {
        onNodeWithText(str(R.string.history_title)).assertIsDisplayed()
        onNodeWithText("1 Page 1").assertIsDisplayed()
        onNodeWithText("2 Page 2").assertIsDisplayed()
    }

    fun assertHistoryEmptyCopy() = withCompose {
        onNodeWithText(str(R.string.history_empty)).assertIsDisplayed()
        onNodeWithText(str(R.string.home_empty_recents_hint)).assertIsDisplayed()
        onAllNodesWithText(str(R.string.bookmarks_empty)).assertCountEquals(0)
    }

    fun clickDeleteHint() = withCompose {
        onNodeWithText(str(R.string.delete_confirm_button)).performClick()
    }

    fun assertDeleteConfirmation(url: String) = withCompose {
        onNodeWithText(str(R.string.delete_confirm_title)).assertIsDisplayed()
        onAllNodesWithText(url).assertCountEquals(2)
    }

    fun assertDeleteConfirmationDismissedAndRowRemoved() = withCompose {
        onAllNodesWithText("1 Mark 1").assertCountEquals(0)
        onAllNodesWithText(str(R.string.delete_confirm_title)).assertCountEquals(0)
    }

    fun assertClearHistoryConfirmation() = withCompose {
        onNodeWithText(str(R.string.clear_history_confirm_title)).assertIsDisplayed()
        onNodeWithText(str(R.string.clear_history_confirm_message)).assertIsDisplayed()
    }

    fun clickClearHistoryHint() = withCompose {
        onNodeWithText(str(R.string.more_clear_history)).performClick()
    }

    fun clickClearHistoryConfirmButton() = withCompose {
        onNodeWithText(str(R.string.clear_history_confirm_button)).performClick()
    }

    fun assertClearHistoryConfirmationDismissed() = withCompose {
        onAllNodesWithText(str(R.string.clear_history_confirm_title)).assertCountEquals(0)
    }

    fun assertHistoryEmptyTitleDisplayed() = withCompose {
        onNodeWithText(str(R.string.history_empty)).assertIsDisplayed()
    }

    fun clickFirstBookmarkRow() = withCompose {
        onNodeWithText("1 Mark 1").performClick()
    }
}
