package com.crowleysimon.browser

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.dispatchKey
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The destructive paths — `*` on Bookmarks, `*` on History, Clear history from
 * the More menu and from Settings — each of which puts a real `ConfirmDialog`
 * over a real table.
 *
 * For each one, two things are pinned: the dialog appears before anything is
 * deleted, and the table is only emptied once the confirm action actually runs.
 * The confirm button is reached by tapping it, which is how the family drives
 * dialogs (see rss's `ConfirmDialogFlowTest`); Material's `AlertDialog` puts its
 * buttons in a separate window, so under Robolectric neither button takes
 * Compose focus and the D-pad cannot address them. That is a harness limit, not
 * an app claim, so no assertion here depends on the dialog's key route. The one
 * key assertion sends the real global Call through
 * `MainActivity.dispatchKeyEvent`, including across a recreation, because that
 * is where the modal guard lives.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ConfirmDialogFlowTest : FlowTestBase() {

    private fun historyCount() = runBlocking { database.historyDao().count() }
    private fun bookmarkCount() = runBlocking { database.bookmarkDao().observeAll().first().size }

    private fun openBookmarks() {
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.bookmarks_title))
    }

    private fun openHistory() {
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.history_title))
    }

    private fun openSettings() {
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.settings_title))
    }

    /** Home → More → row 4, the recents filter's Clear history. */
    private fun openClearHistoryFromMore() {
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.clear_history_confirm_title))
    }

    private fun twoHistoryRows() {
        history("https://one.example/", "First visit", 1_000L)
        history("https://two.example/", "Second visit", 2_000L)
    }

    // ------------------------------------------------------- More → Clear

    @Test
    fun moreOffersClearHistoryAndNotDeleteOnTheRecentsFilter() {
        history("https://one.example/", "Visited page", 1_000L)
        awaitText(str(R.string.app_name))

        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")

        // The menu's destructive row is chosen by the filter, so a Recents
        // filter must offer Clear and must NOT offer Delete bookmark.
        composeRule.onNodeWithText("4 ${str(R.string.more_clear_history)}").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.more_delete_bookmark)).assertDoesNotExist()
    }

    @Test
    fun clearHistoryFromMoreAsksBeforeDeletingAndCancelsSafely() {
        twoHistoryRows()
        awaitText(str(R.string.app_name))
        awaitText("1 Second visit")
        openClearHistoryFromMore()

        // The dialog says what it will do, and nothing is gone yet.
        composeRule.onNodeWithText(str(R.string.clear_history_confirm_message))
            .assertIsDisplayed()
        assertEquals(2, historyCount())

        composeRule.onNodeWithText(str(R.string.confirm_cancel)).performClick()

        awaitGone(str(R.string.clear_history_confirm_title))
        assertEquals("cancelling must not delete anything", 2, historyCount())
        // The menu is still underneath, not popped anywhere.
        assertTop(Screen.More(HomeFilter.RECENTS, "https://two.example/"))
    }

    @Test
    fun callInTheSameFrameAsTheDialogRequestStaysOnMore() {
        twoHistoryRows()
        awaitText(str(R.string.app_name))
        awaitText("1 Second visit")
        key(KeyEvent.KEYCODE_STAR)
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_DOWN) }

        // Request the dialog and deliver Call before Compose can run the
        // dialog's late DisposableEffect: the guard must already be up.
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER)
            composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL)
        }
        composeRule.waitForIdle()

        assertTop(Screen.More(HomeFilter.RECENTS, "https://two.example/"))
        composeRule.onNodeWithText(str(R.string.clear_history_confirm_title)).assertIsDisplayed()
    }

    @Test
    fun callWithClearHistoryDialogOpenStaysOnMoreAfterActivityRecreation() {
        twoHistoryRows()
        awaitText(str(R.string.app_name))
        awaitText("1 Second visit")
        openClearHistoryFromMore()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        // The pending confirmation is saved state, so the dialog comes back
        // with the recreated Activity rather than being dropped by openFor().
        awaitText(str(R.string.clear_history_confirm_title))

        key(KeyEvent.KEYCODE_CALL)
        composeRule.waitForIdle()

        assertTop(Screen.More(HomeFilter.RECENTS, "https://two.example/"))
        composeRule.onNodeWithText(str(R.string.clear_history_confirm_title)).assertIsDisplayed()
    }

    @Test
    fun confirmingClearHistoryFromMoreEmptiesTheRealTable() {
        twoHistoryRows()
        awaitText(str(R.string.app_name))
        awaitText("1 Second visit")
        openClearHistoryFromMore()

        composeRule.onNodeWithText(str(R.string.clear_history_confirm_button))
            .performClick()

        awaitGone(str(R.string.clear_history_confirm_title))
        assertEquals(0, historyCount())
        // Home shows the empty state, which is the user-visible proof the rows
        // really left the database rather than just the list.
        awaitText(str(R.string.home_empty_recents))
    }

    // ------------------------------------------------------ Bookmarks → `*`

    @Test
    fun starOnBookmarksAsksBeforeDeletingAndCancelsSafely() {
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitText(str(R.string.app_name))
        openBookmarks()
        awaitText("1 Saved page")
        composeRule.onNodeWithText("1 Saved page").assertIsDisplayed()

        key(KeyEvent.KEYCODE_STAR)
        awaitText(str(R.string.delete_confirm_title))
        // The dialog names the exact row it is about to remove. Two nodes
        // carry the url (the list row and the dialog message), so count them
        // rather than asserting on one.
        assertEquals(
            "the dialog names the row it is about to delete",
            2,
            composeRule.onAllNodesWithText("https://saved.example/", substring = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(1, bookmarkCount())

        composeRule.onNodeWithText(str(R.string.confirm_cancel)).performClick()

        awaitGone(str(R.string.delete_confirm_title))
        assertEquals("cancelling must not delete the bookmark", 1, bookmarkCount())
        composeRule.onNodeWithText("1 Saved page").assertIsDisplayed()
    }

    @Test
    fun confirmingDeleteFromBookmarksRemovesTheRealRow() {
        bookmark("https://saved.example/", "Saved page", 1_000L)
        bookmark("https://other.example/", "Other saved", 2_000L)
        awaitText(str(R.string.app_name))
        openBookmarks()
        awaitText("1 Other saved")
        // Newest first, so row 1 is Other saved; Down selects the other row.
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        key(KeyEvent.KEYCODE_STAR)
        awaitText(str(R.string.delete_confirm_title))
        // Row 2 is the older save, so the dialog must name that url and not the
        // other one — otherwise the wrong bookmark is about to be removed.
        assertEquals(
            2,
            composeRule.onAllNodesWithText("https://saved.example/", substring = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            composeRule.onAllNodesWithText("https://other.example/", substring = true)
                .fetchSemanticsNodes().size,
        )

        composeRule.onNodeWithText(str(R.string.delete_confirm_button)).performClick()

        awaitGone(str(R.string.delete_confirm_title))
        composeRule.waitUntil(5_000) { bookmarkCount() == 1 }
        assertEquals(1, bookmarkCount())
        // The survivor is the newer save, renumbered to row 1.
        composeRule.onNodeWithText("1 Other saved").assertIsDisplayed()
        composeRule.onNodeWithText("Saved page").assertDoesNotExist()
    }

    @Test
    fun starOnAnEmptyBookmarksListShowsNoDialog() {
        awaitText(str(R.string.app_name))
        openBookmarks()
        composeRule.onNodeWithText(str(R.string.bookmarks_empty)).assertIsDisplayed()

        key(KeyEvent.KEYCODE_STAR)

        // No row means no row to delete, so there is nothing to confirm.
        composeRule.onNodeWithText(str(R.string.delete_confirm_title)).assertDoesNotExist()
        assertEquals(0, bookmarkCount())
    }

    // -------------------------------------------------------- History → `*`

    @Test
    fun starOnHistoryAsksBeforeClearingAndCancelsSafely() {
        twoHistoryRows()
        awaitText(str(R.string.app_name))
        openHistory()
        awaitText("1 Second visit")
        composeRule.onNodeWithText("1 Second visit").assertIsDisplayed()

        key(KeyEvent.KEYCODE_STAR)
        awaitText(str(R.string.clear_history_confirm_title))
        assertEquals(2, historyCount())

        composeRule.onNodeWithText(str(R.string.confirm_cancel)).performClick()

        awaitGone(str(R.string.clear_history_confirm_title))
        assertEquals(2, historyCount())
        composeRule.onNodeWithText("1 Second visit").assertIsDisplayed()
    }

    @Test
    fun confirmingClearFromHistoryEmptiesTheTable() {
        twoHistoryRows()
        awaitText(str(R.string.app_name))
        openHistory()
        awaitText("1 Second visit")

        key(KeyEvent.KEYCODE_STAR)
        awaitText(str(R.string.clear_history_confirm_title))

        composeRule.onNodeWithText(str(R.string.clear_history_confirm_button))
            .performClick()

        awaitGone(str(R.string.clear_history_confirm_title))
        assertEquals(0, historyCount())
        composeRule.onNodeWithText(str(R.string.history_empty)).assertIsDisplayed()
    }

    // ------------------------------------------------------------ Settings

    @Test
    fun settingsClearHistoryAsksFirstAndCancelsSafely() {
        history("https://one.example/", "Visited page", 1_000L)
        awaitText(str(R.string.app_name))
        openSettings()
        repeat(6) { key(KeyEvent.KEYCODE_DPAD_DOWN) }

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.clear_history_confirm_title))
        assertEquals(1, historyCount())

        composeRule.onNodeWithText(str(R.string.confirm_cancel)).performClick()

        awaitGone(str(R.string.clear_history_confirm_title))
        assertEquals(1, historyCount())
    }

    @Test
    fun confirmingSettingsClearHistoryEmptiesTheTable() {
        twoHistoryRows()
        awaitText(str(R.string.app_name))
        openSettings()
        repeat(6) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.clear_history_confirm_title))

        composeRule.onNodeWithText(str(R.string.clear_history_confirm_button))
            .performClick()

        awaitGone(str(R.string.clear_history_confirm_title))
        assertEquals(0, historyCount())
    }

    // ----------------------------------------------------- the touch routes

    @Test
    fun theHistoryHintBarRowReachesTheSameDestructiveAction() {
        history("https://one.example/", "Visited page", 1_000L)
        awaitText(str(R.string.app_name))
        openHistory()
        awaitText("1 Visited page")

        // The `*` hint is the touch equivalent of the key, and must reach the
        // same guarded action rather than clearing straight away.
        composeRule.onNodeWithText(str(R.string.more_clear_history)).performClick()

        awaitText(str(R.string.clear_history_confirm_title))
        assertEquals(1, historyCount())
    }
}
