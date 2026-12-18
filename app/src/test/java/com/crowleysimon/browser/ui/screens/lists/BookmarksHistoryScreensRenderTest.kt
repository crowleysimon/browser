package com.crowleysimon.browser.ui.screens.lists

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.testing.assertHintBarPinned
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * BookmarksScreen and HistoryScreen had no render test — only ListContent and
 * the two ViewModels were covered. The gap is the part that differs between
 * them: which title/empty copy each shows, and that `*` opens a confirm
 * dialog naming the destructive action (delete one bookmark vs clear all).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BookmarksHistoryScreensRenderTest {
    @get:Rule
    val compose = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()
    private lateinit var controller: AppController

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        controller = AppController(navigator)
        history.rows.value = listOf(
            HistoryEntity("h1", "https://p1.org", "Page 1", 1),
            HistoryEntity("h2", "https://p2.org", "Page 2", 2),
        )
        bookmarks.rows.value = listOf(
            BookmarkEntity("b1", "https://bm1.org", "Mark 1", 1, 1),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun showBookmarks() {
        val viewModel = BookmarksViewModel(bookmarks, navigator)
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                BookmarksScreen(viewModel = viewModel)
            }
        }
        compose.waitForIdle()
    }

    private fun showHistory() {
        val viewModel = HistoryViewModel(history, navigator)
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                HistoryScreen(viewModel = viewModel)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun bookmarksScreen_rendersItsOwnTitleAndNumberedRows() {
        showBookmarks()

        // The title and empty copy are per-screen; borrowing the history ones
        // would leave the user unsure which list they are looking at.
        compose.onNodeWithText(str(R.string.bookmarks_title)).assertIsDisplayed()
        compose.onNodeWithText("1 Mark 1").assertIsDisplayed()
        compose.onNodeWithText("https://bm1.org").assertIsDisplayed()
        compose.onNodeWithText(str(R.string.delete_confirm_button)).assertIsDisplayed()
        compose.assertHintBarPinned(str(R.string.delete_confirm_button))
    }

    @Test
    fun bookmarksScreen_moreHint_namesTheDestructiveAction() {
        showBookmarks()

        // `*` deletes the selected bookmark. Labelling it "More" hides the
        // destructive action the key actually performs.
        compose.onNodeWithText(str(R.string.delete_confirm_button)).assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
    }

    @Test
    fun bookmarksScreen_emptyDatabase_showsTheBookmarksEmptyCopy() {
        bookmarks.rows.value = emptyList()
        showBookmarks()

        compose.onNodeWithText(str(R.string.bookmarks_empty)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_empty_bookmarks_hint)).assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.history_empty)).assertCountEquals(0)
    }

    @Test
    fun emptyLists_showNextStepHintsForBookmarksAndHistory() {
        bookmarks.rows.value = emptyList()
        history.rows.value = emptyList()
        val showHistoryScreen = mutableStateOf(false)
        val bookmarksViewModel = BookmarksViewModel(bookmarks, navigator)
        val historyViewModel = HistoryViewModel(history, navigator)
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                if (showHistoryScreen.value) {
                    HistoryScreen(viewModel = historyViewModel)
                } else {
                    BookmarksScreen(viewModel = bookmarksViewModel)
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.home_empty_bookmarks_hint)).assertIsDisplayed()

        showHistoryScreen.value = true
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.home_empty_recents_hint)).assertIsDisplayed()
    }

    @Test
    fun bookmarksScreen_emptyDatabase_showsNoDeleteHint() {
        bookmarks.rows.value = emptyList()
        showBookmarks()

        // With no row selected `*` does nothing, so the bar must not advertise
        // a key that cannot act.
        compose.onNodeWithTag("hint-*").assertDoesNotExist()
        compose.onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
    }

    @Test
    fun historyScreen_moreHint_namesTheDestructiveAction() {
        showHistory()

        // `*` asks to clear everything; the bar should name that, not "More".
        compose.onNodeWithText(str(R.string.more_clear_history)).assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
    }

    @Test
    fun historyScreen_rendersItsOwnTitleAndNumberedRows() {
        showHistory()

        compose.onNodeWithText(str(R.string.history_title)).assertIsDisplayed()
        compose.onNodeWithText("1 Page 1").assertIsDisplayed()
        compose.onNodeWithText("2 Page 2").assertIsDisplayed()
    }

    @Test
    fun historyScreen_emptyDatabase_showsTheHistoryEmptyCopy() {
        history.rows.value = emptyList()
        showHistory()

        compose.onNodeWithText(str(R.string.history_empty)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_empty_recents_hint)).assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.bookmarks_empty)).assertCountEquals(0)
    }

    @Test
    fun bookmarksScreen_moreHint_confirmsTheDeleteNamingTheBookmark() {
        showBookmarks()

        compose.onNodeWithText(str(R.string.delete_confirm_button)).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.delete_confirm_title)).assertIsDisplayed()
        // The message is the URL being destroyed, so the same string now
        // appears twice: once in the row behind the dialog, once in it.
        // Without the second, the user cannot tell which of several
        // bookmarks is about to go.
        compose.onAllNodesWithText("https://bm1.org").assertCountEquals(2)
    }

    @Test
    fun bookmarksScreen_confirmingDelete_removesTheRowFromTheList() {
        showBookmarks()

        compose.onNodeWithText(str(R.string.delete_confirm_button)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.delete_confirm_button)).performClick()
        compose.waitForIdle()

        compose.onAllNodesWithText("1 Mark 1").assertCountEquals(0)
        compose.onAllNodesWithText(str(R.string.delete_confirm_title)).assertCountEquals(0)
        assertEquals(1, bookmarks.deleted.size)
    }

    @Test
    fun historyScreen_starKey_confirmsClearingEverything() {
        showHistory()

        // History's `*` is destructive across the whole table, so it must ask
        // with its own copy — not the per-bookmark delete prompt.
        assertEquals(true, controller.handleKey(HardwareKey.Star))
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.clear_history_confirm_title)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.clear_history_confirm_message)).assertIsDisplayed()
    }

    @Test
    fun historyScreen_confirmingClear_wipesTheSource() {
        showHistory()

        compose.onNodeWithText(str(R.string.more_clear_history)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.clear_history_confirm_button)).performClick()
        compose.waitForIdle()

        compose.onAllNodesWithText(str(R.string.clear_history_confirm_title))
            .assertCountEquals(0)
        assertEquals(1, history.cleared)
        compose.onNodeWithText(str(R.string.history_empty)).assertIsDisplayed()
    }

    @Test
    fun bookmarksScreen_rowTapOpensThatBookmark() {
        showBookmarks()

        compose.onNodeWithText("1 Mark 1").performClick()
        compose.waitForIdle()

        assertEquals(Screen.Browse("https://bm1.org"), navigator.top)
    }
}
