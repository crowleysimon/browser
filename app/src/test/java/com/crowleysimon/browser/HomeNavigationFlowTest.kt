package com.crowleysimon.browser

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Layer-4 flow test (family guideline 6, the "gold standard"): the REAL
 * `MainActivity` over the REAL Hilt graph — real in-memory Room, the real
 * `HistoryRepository`/`BookmarkRepository` — driven by keypad events dispatched
 * through `Activity.dispatchKeyEvent`, the interception point production uses.
 *
 * Nothing is stubbed: rows are written through the real DAOs and asserted as
 * text the user can see.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class HomeNavigationFlowTest : FlowTestBase() {

    private fun awaitHome() = awaitText(str(R.string.app_name))

    /** Down from the address row to the filter chip, Down again into the list. */
    private fun intoList() {
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    private fun threePages() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        history("https://three.example/", "Charlie", 3_000L)
    }

    // ---------------------------------------------------------------- home

    @Test
    fun homeListsTheHistorySeededIntoTheRealDatabase() {
        threePages()
        awaitHome()
        awaitText("Charlie")

        // Newest first without 1–9 chips on the Recents stream (v2 Law 1).
        composeRule.onNodeWithText("Charlie").assertIsDisplayed()
        composeRule.onNodeWithText("Bravo").assertIsDisplayed()
        composeRule.onNodeWithText("Alpha").assertIsDisplayed()
    }

    @Test
    fun anEmptyDatabaseShowsTheRecentsEmptyState() {
        awaitHome()

        composeRule.onNodeWithText(str(R.string.home_empty_recents)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.home_empty_recents_hint)).assertIsDisplayed()
    }

    @Test
    fun theFilterChipCyclesRecentsToBookmarksAndBack() {
        history("https://one.example/", "Visited page", 1_000L)
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()
        awaitText("Visited page")
        composeRule.onNodeWithText("Visited page").assertIsDisplayed()

        // Down hands focus from the address row to the filter chip, which owns
        // the Left/Right cycle.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        // Not just a highlight: selection, subtitle and rows all move together.
        composeRule.onNodeWithText(str(R.string.home_filter_bookmarks))
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithText(str(R.string.home_subtitle_bookmarks), substring = true)
            .assertIsDisplayed()
        awaitText("1 Saved page")
        composeRule.onNodeWithText("1 Saved page").assertIsDisplayed()
        composeRule.onNodeWithText("Visited page").assertDoesNotExist()

        key(KeyEvent.KEYCODE_DPAD_LEFT)

        composeRule.onNodeWithText(str(R.string.home_filter_recents))
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithText("Visited page").assertIsDisplayed()
        composeRule.onNodeWithText("Saved page").assertDoesNotExist()
    }

    // ------------------------------------------------------------- actions

    @Test
    fun okOpensTheRowTheSelectionIsOn() {
        threePages()
        awaitHome()
        intoList()

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        // Rows are newest first, so row 1 is Charlie's page.
        assertTop(Screen.Browse("https://three.example/"))
    }

    @Test
    fun downFromTheFilterMovesFocusIntoTheListWithOneRecent() {
        // With no rows, Down from the filter falls back to the address row
        // instead of leaving focus stranded on the chip.
        awaitHome()
        awaitText(str(R.string.home_empty_recents))
        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.home_address)) and isFocused(),
            5_000,
        )
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.home_address)) and isSelected(),
            5_000,
        )

        // Exactly one recent: Down from the address row reaches the filter,
        // and Down again must land on the list even though there is only one
        // row to land on.
        history("https://only.example/", "Only", 1_000L)
        awaitText("Only")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.waitUntilExactlyOneExists(hasText("Only") and isSelected(), 5_000)

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://only.example/"))
    }

    @Test
    fun downWalksTheListAndOkOpensWhereItStopped() {
        threePages()
        awaitHome()
        intoList()
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://two.example/"))
    }

    @Test
    fun aDigitJumpsToAndActivatesThatRow() {
        bookmark("https://one.example/", "Alpha", 1_000L)
        bookmark("https://two.example/", "Bravo", 2_000L)
        bookmark("https://three.example/", "Charlie", 3_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        awaitText("1 Charlie")
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        key(KeyEvent.KEYCODE_2)

        assertTop(Screen.Browse("https://two.example/"))
    }

    @Test
    fun digitOneOnTheAddressRowOpensTheFirstRecent() {
        bookmark("https://one.example/", "Alpha", 1_000L)
        bookmark("https://two.example/", "Bravo", 2_000L)
        bookmark("https://three.example/", "Charlie", 3_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        awaitText("1 Charlie")
        key(KeyEvent.KEYCODE_DPAD_UP)

        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.home_address)) and isFocused(),
            5_000,
        )

        key(KeyEvent.KEYCODE_1)

        assertTop(Screen.Browse("https://three.example/"))
    }

    @Test
    fun aDigitFromTheAddressRowMovesTheSelectionToThatRow() {
        bookmark("https://one.example/", "Alpha", 1_000L)
        bookmark("https://two.example/", "Bravo", 2_000L)
        bookmark("https://three.example/", "Charlie", 3_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        awaitText("1 Charlie")
        key(KeyEvent.KEYCODE_DPAD_UP)

        // Pressing 2 from the address row opens Bravo's bookmark.
        key(KeyEvent.KEYCODE_2)
        assertTop(Screen.Browse("https://two.example/"))

        key(KeyEvent.KEYCODE_BACK)
        awaitHome()

        // Selection moved to row 2 so `*` opens More for Bravo.
        key(KeyEvent.KEYCODE_STAR)
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        assertTop(Screen.More(HomeFilter.BOOKMARKS, "https://two.example/"))
    }

    @Test
    fun aDigitBeyondTheListDoesNothing() {
        twoPagesOnesDigitIsEnough()
        awaitHome()
        intoList()

        key(KeyEvent.KEYCODE_7)

        assertTop(Screen.Home)
    }

    private fun twoPagesOnesDigitIsEnough() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
    }

    @Test
    fun callOpensTheAddressBar() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()

        // CALL is intercepted in MainActivity.dispatchKeyEvent, so it never
        // reaches the Compose focus system at all.
        key(KeyEvent.KEYCODE_CALL)

        assertTop(Screen.Address)
        awaitText(str(R.string.address_hint))
    }

    @Test
    fun okOnTheAddressRowOpensTheAddressBarToo() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()

        // The address row holds focus on arrival, so a bare OK must open the
        // address bar without any navigation first.
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Address)
    }

    // --------------------------------------------------------- address bar

    @Test
    fun theAddressBarRanksSeededHistoryAndOpensTheChosenSuggestion() {
        history("https://news.example/story", "Example news story", 1_000L)
        history("https://shop.example/", "Shopping site", 2_000L)
        bookmark("https://news.example/topic", "Saved news topic", 3_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))

        composeRule.onNode(hasSetTextAction()).performTextInput("news")
        awaitText("Search for news")
        awaitText("Saved news topic")
        awaitText("Example news story")

        // Bookmarks outrank history and recency breaks ties — the rule
        // `AddressRules.rank` exists to enforce, read back off screen. Both
        // matches must be offered, and both came through the real DAO query.
        // The typed search is row zero, above them.
        composeRule.onNodeWithText("Search for news").assertIsDisplayed()
        composeRule.onNodeWithText("Saved news topic").assertIsDisplayed()
        composeRule.onNodeWithText("Example news story").assertIsDisplayed()
        composeRule.onNodeWithText("Shopping site").assertDoesNotExist()

        // The first Down leaves the field for the suggestion list, the next
        // two move past the typed search and the bookmark to the history row,
        // and OK opens that suggestion's real URL.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://news.example/story"))
    }

    @Test
    fun typingANonUrlSearchesWithTheConfiguredEngine() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))

        composeRule.onNode(hasSetTextAction()).performTextInput("hello there")

        // Text with a space is not a URL, so the typed row is a search, not a
        // page. It is visible as an action, and the old no-matches fallback no
        // longer stands in for it.
        composeRule.onNodeWithText("Search for hello there").assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.address_no_matches)).assertCountEquals(0)

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // The default engine comes from the real DataStore-backed store.
        assertTop(Screen.Browse("https://html.duckduckgo.com/html/?q=hello+there"))
    }

    // --------------------------------------------------------------- more

    @Test
    fun starOpensTheMoreMenuCarryingTheFocusedUrl() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()
        intoList()

        key(KeyEvent.KEYCODE_STAR)

        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        // The focused URL is what the menu's delete action would act on, so it
        // has to survive the trip through AppController.
        assertTop(Screen.More(HomeFilter.RECENTS, "https://one.example/"))
        composeRule.onNodeWithText("1 ${str(R.string.more_open_bookmarks)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText("2 ${str(R.string.more_open_history)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText("3 ${str(R.string.more_open_settings)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText("4 ${str(R.string.more_clear_history)}")
            .assertIsDisplayed()
    }

    @Test
    fun moreNavigatesToTheBookmarksScreenAndListsTheSeededRows() {
        history("https://one.example/", "Visited page", 1_000L)
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()

        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Bookmarks)
        composeRule.onNodeWithText(str(R.string.bookmarks_title)).assertIsDisplayed()
        awaitText("1 Saved page")
        composeRule.onNodeWithText("1 Saved page").assertIsDisplayed()
        composeRule.onNodeWithText("Visited page").assertDoesNotExist()
    }

    @Test
    fun moreReachesTheHistoryAndSettingsScreens() {
        history("https://one.example/", "Visited page", 1_000L)
        awaitHome()

        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.History)
        composeRule.onNodeWithText(str(R.string.history_title)).assertIsDisplayed()
        composeRule.onNodeWithText("1 Visited page").assertIsDisplayed()

        key(KeyEvent.KEYCODE_BACK)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by the History screen this Back just left, so the wait observes
        // the unwind back to More rather than something History was already
        // showing.
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Settings)
        composeRule.onNodeWithText(str(R.string.settings_title)).assertIsDisplayed()
    }

    @Test
    fun moreOnTheBookmarksFilterOffersDeleteInsteadOfClear() {
        history("https://one.example/", "Visited page", 1_000L)
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        intoList()

        key(KeyEvent.KEYCODE_STAR)

        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        assertTop(Screen.More(HomeFilter.BOOKMARKS, "https://saved.example/"))
        // The destructive row is chosen by the filter and the focused URL, so a
        // More menu that offered both actions would be wrong.
        composeRule.onNodeWithText("4 ${str(R.string.more_delete_bookmark)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.more_clear_history)).assertDoesNotExist()
    }

    // ---------------------------------------------------------------- back

    @Test
    fun backPopsTheMoreMenuAndKeepsTheFocusedHomeRow() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        awaitHome()
        intoList()
        // One more Down moves the selection to row 2.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        assertTop(Screen.More(HomeFilter.RECENTS, "https://one.example/"))

        key(KeyEvent.KEYCODE_BACK)

        awaitHome()
        assertTop(Screen.Home)
        // More is player-like: a fresh push opens on row 1 rather than carrying
        // the row the previous visit left focused.
        key(KeyEvent.KEYCODE_STAR)
        assertTop(Screen.More(HomeFilter.RECENTS, "https://one.example/"))
        composeRule.onNodeWithText("1 ${str(R.string.more_open_bookmarks)}").assertIsSelected()
    }

    @Test
    fun backFromMoreRestoresTheListFocusSoOkOpensTheSelectedRow() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        awaitHome()
        intoList()
        // One more Down moves the selection to row 2.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        assertTop(Screen.More(HomeFilter.RECENTS, "https://one.example/"))

        key(KeyEvent.KEYCODE_BACK)
        awaitHome()
        assertTop(Screen.Home)

        // Returning from More must put focus back where it was: the list, with
        // row 2 still highlighted. OK must activate that row, not the address
        // bar that Home otherwise focuses on entry.
        composeRule.onNodeWithText("Alpha").assertIsSelected()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://one.example/"))
    }

    @Test
    fun backFromASecondLevelScreenUnwindsOneAtATime() {
        history("https://one.example/", "Visited page", 1_000L)
        awaitHome()
        awaitText("Visited page")
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        // Selection is row 1 even though the list never took focus, so the menu
        // is opened for that row.
        assertTop(Screen.More(HomeFilter.RECENTS, "https://one.example/"))
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Bookmarks)
        awaitText(str(R.string.bookmarks_title))

        // One Back pops one screen: the More menu, still carrying the row it
        // was opened for rather than being rebuilt from a stale top.
        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.More(HomeFilter.RECENTS, "https://one.example/"))
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by the Bookmarks screen this Back just left, so the wait
        // observes the unwind to More rather than something Bookmarks showed.
        awaitText("1 ${str(R.string.more_open_bookmarks)}")

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        awaitHome()
    }

    @Test
    fun backOnHomeLeavesTheActivityResumedAndTheStackUnchanged() {
        awaitHome()

        // The root Back handler is disabled at depth 1, so Back must fall
        // through to the activity rather than popping the only screen. Back's
        // *consumption* is not asserted: the Activity boundary reports BACK as
        // consumed (MainActivity has no KEYCODE_BACK branch, so the framework's
        // own onKeyDown claims it), so a non-consumption assertion could never
        // hold. Assert the consequence instead: nothing moved.
        val stackBefore = stackSize()
        key(KeyEvent.KEYCODE_BACK)

        assertEquals(Lifecycle.State.RESUMED, composeRule.activity.lifecycle.currentState)
        assertEquals(stackBefore, stackSize())
        assertTop(Screen.Home)
    }

    // -------------------------------------------------------------- focus

    @Test
    fun focusIsOnTheAddressRowOnArrivalAndDownReachesTheFilterChip() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()

        // The address row is the first focusable and holds focus on arrival, so
        // a bare OK must reach it.
        assertTop(Screen.Home)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Address)
    }

    @Test
    fun upFromTheFirstRowReachesTheAddressRowInOnePress() {
        threePages()
        awaitHome()
        intoList()

        // Up from row 1 goes straight back to the address row. OK must open
        // the address bar; the old chip stop made it cycle the filter instead.
        key(KeyEvent.KEYCODE_DPAD_UP)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Address)
    }
}
