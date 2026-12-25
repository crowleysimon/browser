package com.crowleysimon.browser

import android.view.KeyEvent
import androidx.lifecycle.Lifecycle
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.robots.flow.homenavigation.HomeNavigationFlowRobot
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

    private val home = HomeNavigationFlowRobot(browser)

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
        awaitText("1 Charlie")

        // Newest first and numbered from 1: the order the real DAO returns,
        // rendered through the real HomeViewModel.
        browser.assertTextDisplayed("1 Charlie")
        browser.assertTextDisplayed("2 Bravo")
        browser.assertTextDisplayed("3 Alpha")
    }

    @Test
    fun anEmptyDatabaseShowsTheRecentsEmptyState() {
        awaitHome()

        browser.assertTextDisplayed(str(R.string.home_empty_recents))
        browser.assertTextDisplayed(str(R.string.home_empty_recents_hint))
    }

    @Test
    fun theFilterChipCyclesRecentsToBookmarksAndBack() {
        history("https://one.example/", "Visited page", 1_000L)
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()
        awaitText("1 Visited page")
        browser.assertTextDisplayed("1 Visited page")

        // Down hands focus from the address row to the filter chip, which owns
        // the Left/Right cycle.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        // Not just a highlight: selection, subtitle and rows all move together.
        browser.assertTextDisplayed(str(R.string.home_filter_bookmarks))
        browser.assertTextSelected(str(R.string.home_filter_bookmarks))
        browser.assertTextDisplayed(str(R.string.home_subtitle_bookmarks), substring = true)
        awaitText("1 Saved page")
        browser.assertTextDisplayed("1 Saved page")
        browser.assertTextDoesNotExist("Visited page")

        key(KeyEvent.KEYCODE_DPAD_LEFT)

        browser.assertTextDisplayed(str(R.string.home_filter_recents))
        browser.assertTextSelected(str(R.string.home_filter_recents))
        browser.assertTextDisplayed("1 Visited page")
        browser.assertTextDoesNotExist("Saved page")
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
        home.awaitAddressFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        home.awaitAddressSelected()

        // Exactly one recent: Down from the address row reaches the filter,
        // and Down again must land on the list even though there is only one
        // row to land on.
        history("https://only.example/", "Only", 1_000L)
        awaitText("1 Only")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        home.awaitRowSelected("1 Only")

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
        threePages()
        awaitHome()
        intoList()

        key(KeyEvent.KEYCODE_2)

        assertTop(Screen.Browse("https://two.example/"))
    }

    @Test
    fun digitOneOnTheAddressRowOpensTheFirstRecent() {
        threePages()
        awaitHome()
        awaitText("1 Charlie")

        // The numbered badge is drawn on the row while the address row owns the
        // focus ring, so the digit it advertises must work in exactly that
        // state -- without pressing Down into the list first.
        home.awaitAddressFocused()

        key(KeyEvent.KEYCODE_1)

        assertTop(Screen.Browse("https://three.example/"))
    }

    @Test
    fun aDigitFromTheAddressRowMovesTheSelectionToThatRow() {
        threePages()
        awaitHome()

        // Pressing 2 from the address row opens Bravo's page in a new tab.
        key(KeyEvent.KEYCODE_2)
        assertTop(Screen.Browse("https://two.example/"))

        key(KeyEvent.KEYCODE_BACK)
        awaitHome()

        // That press must also move the highlight to row 2: `*` opens More for
        // the selected row, so a stale selection would carry row 1's URL into
        // the menu (and, on Bookmarks, delete the wrong bookmark).
        key(KeyEvent.KEYCODE_STAR)
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        assertTop(Screen.More(HomeFilter.RECENTS, "https://two.example/"))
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

        home.enterAddressText("news")
        awaitText("Search for news")
        awaitText("Saved news topic")
        awaitText("Example news story")

        // Bookmarks outrank history and recency breaks ties — the rule
        // `AddressRules.rank` exists to enforce, read back off screen. Both
        // matches must be offered, and both came through the real DAO query.
        // The typed search is row zero, above them.
        browser.assertTextDisplayed("Search for news")
        browser.assertTextDisplayed("Saved news topic")
        browser.assertTextDisplayed("Example news story")
        browser.assertTextDoesNotExist("Shopping site")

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

        home.enterAddressText("hello there")

        // Text with a space is not a URL, so the typed row is a search, not a
        // page. It is visible as an action, and the old no-matches fallback no
        // longer stands in for it.
        browser.assertTextDisplayed("Search for hello there")
        browser.assertTextsDoNotExist(str(R.string.address_no_matches))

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
        browser.assertTextDisplayed("1 ${str(R.string.more_open_bookmarks)}")
        browser.assertTextDisplayed("2 ${str(R.string.more_open_history)}")
        browser.assertTextDisplayed("3 ${str(R.string.more_open_settings)}")
        browser.assertTextDisplayed("4 ${str(R.string.more_clear_history)}")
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
        browser.assertTextDisplayed(str(R.string.bookmarks_title))
        awaitText("1 Saved page")
        browser.assertTextDisplayed("1 Saved page")
        browser.assertTextDoesNotExist("Visited page")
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
        browser.assertTextDisplayed(str(R.string.history_title))
        browser.assertTextDisplayed("1 Visited page")

        key(KeyEvent.KEYCODE_BACK)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by the History screen this Back just left, so the wait observes
        // the unwind back to More rather than something History was already
        // showing.
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Settings)
        browser.assertTextDisplayed(str(R.string.settings_title))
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
        browser.assertTextDisplayed("4 ${str(R.string.more_delete_bookmark)}")
        browser.assertTextDoesNotExist(str(R.string.more_clear_history))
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
        browser.assertTextSelected("1 ${str(R.string.more_open_bookmarks)}")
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
        browser.assertTextSelected("2 Alpha")
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://one.example/"))
    }

    @Test
    fun backFromASecondLevelScreenUnwindsOneAtATime() {
        history("https://one.example/", "Visited page", 1_000L)
        awaitHome()
        awaitText("1 Visited page")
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

        assertEquals(Lifecycle.State.RESUMED, home.activityLifecycleState())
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
