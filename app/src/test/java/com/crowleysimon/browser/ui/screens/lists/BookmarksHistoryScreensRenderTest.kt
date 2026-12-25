package com.crowleysimon.browser.ui.screens.lists

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.testing.robots.legacycomponents.BookmarksHistoryScreensRobot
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
    val screens = BookmarksHistoryScreensRobot()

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
        screens.showBookmarks(viewModel, controller)
    }

    private fun showHistory() {
        val viewModel = HistoryViewModel(history, navigator)
        screens.showHistory(viewModel, controller)
    }

    @Test
    fun bookmarksScreen_rendersItsOwnTitleAndNumberedRows() {
        showBookmarks()

        // The title and empty copy are per-screen; borrowing the history ones
        // would leave the user unsure which list they are looking at.
        screens.assertBookmarksTitleRowsAndDeleteHint()
    }

    @Test
    fun bookmarksScreen_moreHint_namesTheDestructiveAction() {
        showBookmarks()

        // `*` deletes the selected bookmark. Labelling it "More" hides the
        // destructive action the key actually performs.
        screens.assertDeleteHintNamesDestructiveAction()
    }

    @Test
    fun bookmarksScreen_emptyDatabase_showsTheBookmarksEmptyCopy() {
        bookmarks.rows.value = emptyList()
        showBookmarks()

        screens.assertBookmarksEmptyCopy()
    }

    @Test
    fun emptyLists_showNextStepHintsForBookmarksAndHistory() {
        bookmarks.rows.value = emptyList()
        history.rows.value = emptyList()
        val bookmarksViewModel = BookmarksViewModel(bookmarks, navigator)
        val historyViewModel = HistoryViewModel(history, navigator)
        screens.showEmptyListsSwitch(bookmarksViewModel, historyViewModel, controller)

        screens.assertBookmarksNextStepHint()

        screens.switchToHistory()
        screens.waitForIdle()

        screens.assertHistoryNextStepHint()
    }

    @Test
    fun bookmarksScreen_emptyDatabase_showsNoDeleteHint() {
        bookmarks.rows.value = emptyList()
        showBookmarks()

        // With no row selected `*` does nothing, so the bar must not advertise
        // a key that cannot act.
        screens.assertNoDeleteHint()
    }

    @Test
    fun historyScreen_moreHint_namesTheDestructiveAction() {
        showHistory()

        // `*` asks to clear everything; the bar should name that, not "More".
        screens.assertClearHistoryHint()
    }

    @Test
    fun historyScreen_rendersItsOwnTitleAndNumberedRows() {
        showHistory()

        screens.assertHistoryTitleAndRows()
    }

    @Test
    fun historyScreen_emptyDatabase_showsTheHistoryEmptyCopy() {
        history.rows.value = emptyList()
        showHistory()

        screens.assertHistoryEmptyCopy()
    }

    @Test
    fun bookmarksScreen_moreHint_confirmsTheDeleteNamingTheBookmark() {
        showBookmarks()

        screens.clickDeleteHint()
        screens.waitForIdle()

        screens.assertDeleteConfirmation("https://bm1.org")
    }

    @Test
    fun bookmarksScreen_confirmingDelete_removesTheRowFromTheList() {
        showBookmarks()

        screens.clickDeleteHint()
        screens.waitForIdle()
        screens.clickDeleteHint()
        screens.waitForIdle()

        screens.assertDeleteConfirmationDismissedAndRowRemoved()
        assertEquals(1, bookmarks.deleted.size)
    }

    @Test
    fun historyScreen_starKey_confirmsClearingEverything() {
        showHistory()

        // History's `*` is destructive across the whole table, so it must ask
        // with its own copy — not the per-bookmark delete prompt.
        assertEquals(true, controller.handleKey(HardwareKey.Star))
        screens.waitForIdle()

        screens.assertClearHistoryConfirmation()
    }

    @Test
    fun historyScreen_confirmingClear_wipesTheSource() {
        showHistory()

        screens.clickClearHistoryHint()
        screens.waitForIdle()
        screens.clickClearHistoryConfirmButton()
        screens.waitForIdle()

        screens.assertClearHistoryConfirmationDismissed()
        assertEquals(1, history.cleared)
        screens.assertHistoryEmptyTitleDisplayed()
    }

    @Test
    fun bookmarksScreen_rowTapOpensThatBookmark() {
        showBookmarks()

        screens.clickFirstBookmarkRow()
        screens.waitForIdle()

        assertEquals(Screen.Browse("https://bm1.org"), navigator.top)
    }
}
