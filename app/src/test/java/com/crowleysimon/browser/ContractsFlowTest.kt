package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import com.crowleysimon.browser.data.Licenses
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.assertConsumed
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.flow.contracts.ContractsRobot
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The cross-screen contracts the routing suites walked past: focus memory on
 * the screens that are not Home, the focus-ring ownership rule, the pinned
 * hint bar, the nine-row number cap, and the list rows' touch path — each
 * driven through the real activity and the real graph.
 *
 * `FocusableRow` now exposes its highlight as `Selected` semantics (the same
 * line Settings and Weather carry), which is what lets these tests say *which*
 * row is selected at tier 4.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ContractsFlowTest : FlowTestBase() {

    private val contracts = ContractsRobot(browser)

    private val page = "https://one.example/"

    private fun awaitHome() = awaitText(str(R.string.app_name))

    /** Down from the address row to the filter chip, Down again into the list. */
    private fun intoList() {
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    private fun awaitMore() = awaitText("1 ${str(R.string.more_open_bookmarks)}")

    private fun openMore() {
        key(KeyEvent.KEYCODE_STAR)
        awaitMore()
    }

    private fun openBookmarks() {
        openMore()
        key(KeyEvent.KEYCODE_1)
        awaitText(str(R.string.bookmarks_title))
    }

    private fun openHistory() {
        openMore()
        key(KeyEvent.KEYCODE_2)
        awaitText(str(R.string.history_title))
    }

    private fun openSettings() {
        openMore()
        key(KeyEvent.KEYCODE_3)
        awaitText(str(R.string.settings_title))
    }

    private fun openLicences() {
        openSettings()
        key(KeyEvent.KEYCODE_9)
        awaitText(str(R.string.licences_title))
    }

    private fun openPage(): WebView {
        history(page, "Alpha", 1_000L)
        awaitHome()
        awaitText("1 Alpha")
        intoList()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(page))
        val webView = browser.activity.liveWebView()
        browser.assertTextDisplayed(page)
        return webView
    }

    // ------------------------------------------- CTR-02 focus-ring ownership

    @Test
    fun listSelectionAppearsOnlyWhileTheListOwnsFocus() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        awaitHome()
        awaitText("1 Bravo")

        // The active filter chip also reports Selected — it is the chosen
        // filter, a tab-like state — whether or not it draws a ring. Count the
        // focus-ring rule on the address row and the list rows instead.
        // The address row owns arrival focus, so its ring must be visible.
        browser.assertTextSelected(str(R.string.home_address))
        contracts.assertSelectedFocusRingCount(1, str(R.string.home_address), "1 Bravo", "2 Alpha")

        key(KeyEvent.KEYCODE_DPAD_DOWN)
        contracts.assertSelectedFocusRingCount(0, str(R.string.home_address), "1 Bravo", "2 Alpha")

        // The list owns focus: exactly the anchored row is selected.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.assertTextSelected("1 Bravo")
        contracts.assertSelectedFocusRingCount(1, str(R.string.home_address), "1 Bravo", "2 Alpha")

        // Up leaves the list for the address row directly: the row's ring must
        // go and the address row's must appear in the same press.
        key(KeyEvent.KEYCODE_DPAD_UP)
        browser.assertTextSelected(str(R.string.home_address))
        contracts.assertSelectedFocusRingCount(1, str(R.string.home_address), "1 Bravo", "2 Alpha")

        // The chip is still reachable by Down from the address row (no ring),
        // and Down again returns to the list's remembered row.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        contracts.assertSelectedFocusRingCount(0, str(R.string.home_address), "1 Bravo", "2 Alpha")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.assertTextSelected("1 Bravo")
    }

    @Test
    fun suggestionSelectionAppearsOnlyWhileTheListOwnsFocus() {
        history("https://news.example/one", "News one", 1_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
        browser.enterTextIntoField("news")
        awaitText("News one")

        // The field owns focus while the suggestions are visible.
        contracts.assertNoSelectedNodes()

        // The first row is the typed search, now above the matching history.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.assertTextSelected("Search for news")

        key(KeyEvent.KEYCODE_DPAD_UP)
        contracts.assertNoSelectedNodes()
    }

    // ------------------------------------------------ CTR-01 focus memory

    @Test
    fun moreStartsOnItsFirstRowAfterAPop() {
        history(page, "Alpha", 1_000L)
        awaitHome()
        openMore()
        // The 0048 case: the previous visit left the Settings row (row 3)
        // focused, which must not survive the pop.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.assertTextSelected("3 ${str(R.string.more_open_settings)}")

        key(KeyEvent.KEYCODE_BACK)
        awaitHome()
        openMore()

        // More is player-like: a fresh push re-seeds to row 1, so the first
        // key press cannot act on the row the previous visit left focused.
        browser.assertTextSelected("1 ${str(R.string.more_open_bookmarks)}")
        browser.assertTextNotSelected("3 ${str(R.string.more_open_settings)}")
    }

    @Test
    fun settingsRemembersItsSelectedRowAcrossAPop() {
        awaitHome()
        openSettings()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.assertTextSelected("2 ${str(R.string.settings_text_zoom)}: 100%")

        key(KeyEvent.KEYCODE_BACK)
        awaitMore()
        key(KeyEvent.KEYCODE_BACK)
        awaitHome()
        openSettings()

        browser.assertTextSelected("2 ${str(R.string.settings_text_zoom)}: 100%")
    }

    @Test
    fun addressStartsFreshAcrossAPop() {
        history("https://news.example/one", "News one", 1_000L)
        history("https://news.example/two", "News two", 2_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
        browser.enterTextIntoField("news")
        awaitText("News two")

        // The IME owns the first Back; the second leaves Address.
        key(KeyEvent.KEYCODE_BACK)
        key(KeyEvent.KEYCODE_BACK)
        awaitHome()

        // The bar starts fresh on return: the activity-scoped ViewModel's
        // previous query must not survive the pop, or the next query would
        // splice into it at the caret.
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
        browser.assertFieldText("")
    }

    @Test
    fun licencesRemembersItsSelectedEntryAcrossAPop() {
        awaitHome()
        openLicences()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val second = Licenses.entries[1]
        browser.assertTextSelected(second.name)

        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.settings_title))
        key(KeyEvent.KEYCODE_9)
        awaitText(str(R.string.licences_title))

        browser.assertTextSelected(second.name)
    }

    @Test
    fun browseStillHandlesDpadAfterAnAddressRoundTrip() {
        openPage()
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.hint_go))

        // The IME owns the first Back; the second returns to the page.
        key(KeyEvent.KEYCODE_BACK)
        key(KeyEvent.KEYCODE_BACK)
        // Destination-unique: the page's URL is rendered by the Browse strip,
        // which neither Home nor Address shows.
        awaitText(page)
        assertTop(Screen.Browse(page))

        // The screen's dpad handler left composition with the screen; it must
        // be registered again on return or the keypad is dead on the page.
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_DOWN), "Down after the round trip")
        assertTop(Screen.Browse(page))
    }

    // ----------------------------------------------- CTR-04 pinned hint bar

    @Test
    fun theHintBarIsPinnedToTheBottomOnEveryRealScreen() {
        history(page, "Alpha", 1_000L)
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()
        hints.assertPinned(str(R.string.hint_more)) // Home

        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
        hints.assertPinned(str(R.string.hint_suggestions)) // Address

        // The IME owns the first Back; the second leaves Address.
        key(KeyEvent.KEYCODE_BACK)
        key(KeyEvent.KEYCODE_BACK)
        awaitHome()
        openMore()

        key(KeyEvent.KEYCODE_1)
        awaitText(str(R.string.bookmarks_title))
        awaitText("1 Saved page")
        hints.assertPinned(str(R.string.delete_confirm_button)) // Bookmarks

        key(KeyEvent.KEYCODE_BACK)
        awaitMore()
        key(KeyEvent.KEYCODE_2)
        awaitText(str(R.string.history_title))
        hints.assertPinned(str(R.string.more_clear_history)) // History

        key(KeyEvent.KEYCODE_BACK)
        awaitMore()
        key(KeyEvent.KEYCODE_3)
        awaitText(str(R.string.settings_title))
        hints.assertPinned(str(R.string.hint_adjust)) // Settings

        key(KeyEvent.KEYCODE_BACK)
        awaitMore()
        key(KeyEvent.KEYCODE_BACK)
        awaitHome()
        awaitText("1 Alpha")

        intoList()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(page))
        browser.assertTextDisplayed(page)
        // Browse's bar is three rows deep, so its LAST row is what must sit at
        // the bottom (the render test's rule for taller bars).
        hints.assertPinned("Address") // Browse
    }

    // ----------------------------------------------------- CTR-05 nine cap

    @Test
    fun elevenRowsKeepNineNumberedLabelsAndDigitNineStillWorks() {
        // Oldest first, so row 1 reads "1 Page 10" and row 9 "9 Page 2".
        repeat(11) { index ->
            history("https://h$index.example/", "Page $index", (index + 1) * 1_000L)
        }
        awaitHome()
        awaitText("1 Page 10")
        intoList()

        repeat(8) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        browser.assertTextSelected("9 Page 2")

        // Row 10 carries no number: the list is capped at nine entries, and a
        // "10 " prefix would be exactly the unnumbered-row contract violation.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.assertTextSelected("Page 1")
        browser.assertTextDoesNotExist("10 Page 1")
        browser.assertTextDoesNotExist("10 Page 2")

        // Nine is still a working shortcut; ten would not be.
        key(KeyEvent.KEYCODE_9)
        assertTop(Screen.Browse("https://h2.example/"))
    }

    // ---------------------------------------------------- CTR-06 row taps

    @Test
    fun tappingAHomeRowOpensItLikeOk() {
        history(page, "Alpha", 1_000L)
        awaitHome()
        awaitText("1 Alpha")

        // The touch path on the list row itself (not the hint bar). The row is
        // the merged clickable node carrying the numbered title.
        browser.clickText("1 Alpha")

        assertTop(Screen.Browse(page))
    }

    @Test
    fun tappingABookmarksRowOpensItLikeOk() {
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()
        openBookmarks()
        awaitText("1 Saved page")

        browser.clickText("1 Saved page")

        assertTop(Screen.Browse("https://saved.example/"))
    }

    @Test
    fun tappingAHistoryRowOpensItLikeOk() {
        history(page, "Alpha", 1_000L)
        awaitHome()
        openHistory()
        awaitText("1 Alpha")

        browser.clickText("1 Alpha")

        assertTop(Screen.Browse(page))
    }
}
