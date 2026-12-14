package com.crowleysimon.browser

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The address bar as a destination rather than a route: what the typed text
 * turns into, and how the bar behaves while it has focus.
 *
 * `HomeNavigationFlowTest` covers autocomplete ranking and the default-engine
 * search. These are the cases around them — normalisation, reuse of the open
 * page, the IME gate, and the list screens' activation, which the routing
 * suites asserted only as a pushed `Screen.Browse`.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class AddressFlowTest : FlowTestBase() {

    @Inject
    lateinit var settings: SettingsStore

    private fun openAddress() {
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
    }

    /**
     * Types into the field and lets the screen settle.
     *
     * The settle is not optional. `AddressViewModel.state` is a `combine` of the
     * text and the suggestion query, and the screen's `activate` closure reads
     * the *recomposed* suggestion list. Dispatching OK in the same instant as the
     * input leaves that list describing the previous (empty) query, and an
     * empty query matches every row in the tables — so OK would open row 1
     * rather than what was typed. `HomeNavigationFlowTest` synchronises the same
     * way by awaiting the suggestion it expects to see.
     */
    private fun type(text: String) {
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
        composeRule.waitForIdle()
    }

    private fun storeEngine() = runBlocking { settings.searchEngine.first() }

    /**
     * Sends a key down the path the platform uses BEFORE the IME: ViewRootImpl
     * hands the event to the focused view's `dispatchKeyEventPreIme`, and only
     * then does Traditional T9 see it. Normal `Activity.dispatchKeyEvent` is
     * the post-IME path, so it cannot model an IME that consumes Down.
     */
    private fun dispatchBeforeIme(keyCode: Int) {
        composeRule.runOnUiThread {
            val decor = composeRule.activity.window.decorView
            val composeView = findView(decor, "androidx.compose.ui.platform.AndroidComposeView")
                ?: error("Compose view not found")
            composeView.requestFocus()
        }
        // Let any focus invalidation from taking Android focus settle before
        // asking Compose's focus owner to intercept the key.
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val decor = composeRule.activity.window.decorView
            val composeView = findView(decor, "androidx.compose.ui.platform.AndroidComposeView")
                ?: error("Compose view not found")
            composeView.dispatchKeyEventPreIme(
                KeyEvent(KeyEvent.ACTION_DOWN, keyCode),
            )
        }
        composeRule.waitForIdle()
    }

    private fun findView(root: View, className: String): View? {
        if (root.javaClass.name == className) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findView(root.getChildAt(index), className)?.let { return it }
            }
        }
        return null
    }

    /**
     * `MainActivity`'s pound handler reads the current value and writes the
     * opposite from `lifecycleScope`, so the store settles a frame or two after
     * the key. Poll from the TEST thread, pumping the looper between reads: a
     * `composeRule.waitUntil` would run the condition on the UI thread, and this
     * read is a `runBlocking` on a DataStore flow — blocking the very coroutine
     * that has to do the write.
     */
    private fun nightIsOn(): Boolean = runBlocking { settings.nightMode.first() }

    private fun awaitNight(expected: Boolean) {
        repeat(100) {
            composeRule.waitForIdle()
            if (nightIsOn() == expected) return
            Thread.sleep(20)
        }
        assertEquals("night mode never reached $expected", expected, nightIsOn())
    }

    // ------------------------------------------------------------ url shapes

    @Test
    fun aBareDomainIsOpenedOverHttps() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("example.com")

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // `UrlRules.normalize` prefixes https:// rather than letting a bare host
        // be loaded insecurely, which the app's HTTPS-only policy forbids.
        assertTop(Screen.Browse("https://example.com"))
    }

    @Test
    fun aBareDomainBeatsAStaleSearchRowFromHistory() {
        // Probe regression: an earlier search for http://example.com left this
        // DuckDuckGo results URL in history, and typing the bare domain now
        // matches it. From Home, CALL opens the bar; OK on the field must load
        // the typed destination, not replay the stale search.
        history(
            "https://html.duckduckgo.com/html/?q=http%3A%2F%2Fexample.com",
            "example.com at DuckDuckGo",
            1_000L,
        )
        awaitText(str(R.string.app_name))
        openAddress()
        type("example.com")
        // Wait for the synthesized typed-URL row; without it OK could read the
        // previous (empty) suggestion list and pass the assertion vacuously.
        awaitText("https://example.com")

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://example.com"))
    }

    @Test
    fun aTypedHttpUrlIsRefusedInsteadOfSearched() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("http://example.com")

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // Probe 0026: this used to become a DuckDuckGo search, so the HTTPS-only
        // refusal never ran. It must stay the typed URL and show the refusal.
        assertTop(Screen.Browse("http://example.com"))
        awaitText(str(R.string.browse_error_https))
    }

    @Test
    fun aTypedUrlKeepsItsPathAndQuery() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("https://news.example/story?id=7")

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://news.example/story?id=7"))
    }

    @Test
    fun aLocalhostAddressIsTreatedAsAUrlNotASearch() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("localhost:8080")

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // `UrlRules` has a localhost rule; without it this would become a search.
        assertTop(Screen.Browse("https://localhost:8080"))
    }

    @Test
    fun aDecimalNumberIsSearchedNotLoaded() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("1.5")

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // A bare version number looks like a domain to a naive matcher, and
        // `isLikelyUrl` exists to refuse it.
        assertTop(Screen.Browse("https://html.duckduckgo.com/html/?q=1.5"))
    }

    @Test
    fun anEmptyFieldGoesNowhere() {
        awaitText(str(R.string.app_name))
        openAddress()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // OK with nothing typed must not push a blank page.
        assertTop(Screen.Address)
        assertEquals(2, stackSize())
    }

    // ------------------------------------------------------------- the engine

    @Test
    fun theEngineChosenInSettingsIsTheOneThatSearches() {
        // The whole point of the setting: a user who picks Bing must get Bing.
        runBlocking {
            settings.setSearchEngine(com.crowleysimon.browser.web.SearchEngine.BING)
        }
        assertEquals("BING", storeEngine().name)
        awaitText(str(R.string.app_name))
        openAddress()
        type("hello there")

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://www.bing.com/search?q=hello+there"))
    }

    // ------------------------------------------------- reusing the open page

    @Test
    fun openingFromTheBarReusesTheOpenPageInsteadOfStacking() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://one.example/"))
        assertEquals(2, stackSize())

        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.hint_go))
        type("two.example")
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // `AddressViewModel.navigateTo` replaces the existing Browse entry and
        // pops the bar, so the stack is Home + one Browse — not Home + Browse +
        // Address + Browse. A stack of stale entries would also mean a Back
        // from the new page returning to the old one.
        assertEquals("the bar must reuse the open page, not stack another", 2, stackSize())
        assertTop(Screen.Browse("https://two.example"))
    }

    @Test
    fun theReusedPageHasNoUnwindThroughTheOldOne() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.hint_go))
        type("two.example")
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(2, stackSize())

        // One Back from the reused page is Home, not the page it replaced.
        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        assertEquals(1, stackSize())
    }

    @Test
    fun theBarReopensEmptyAndDropsItsSpentEntry() {
        awaitText(str(R.string.app_name))

        // First open from Home: Go replaces the bar with the page. The bar's
        // own entry is spent and must be gone, or Back from the page lands on
        // the dead bar instead of Home.
        openAddress()
        type("one.example")
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://one.example"))
        assertEquals("the spent bar must not stay under the page", 2, stackSize())

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        assertEquals(1, stackSize())

        // The bar reopens on an empty field: the activity-scoped ViewModel
        // must not leak the previous query back in.
        openAddress()
        composeRule.onNode(hasSetTextAction()).assertTextEquals("")

        // A fresh query is exactly what was typed. With the stale text still
        // in the field and the caret at position 0, the input would splice
        // into it and fuse the hosts.
        type("two.example")
        composeRule.onNode(hasSetTextAction()).assertTextEquals("two.example")

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://two.example"))
        assertEquals(2, stackSize())

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        assertEquals(1, stackSize())
    }

    @Test
    fun theTypedQuerySurvivesActivityRecreationAndAFreshEntryStartsEmpty() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("example.com")
        awaitText("https://example.com")

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        // A uiMode/configuration recreation rebuilds the composition but keeps
        // the activity-scoped ViewModel; the typed query and its primary row
        // must still be there, with the field focused again for typing.
        composeRule.onNode(hasSetTextAction()).assertTextEquals("example.com")
        awaitText("https://example.com")
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        // Reopening after leaving is still a fresh entry, not a restoration.
        // The first Back dismisses the IME and releases the field; the second
        // leaves Address.
        key(KeyEvent.KEYCODE_BACK)
        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))
        openAddress()
        composeRule.onNode(hasSetTextAction()).assertTextEquals("")
    }

    @Test
    fun theSuggestionSelectionStartsFreshAfterAPop() {
        // Two history rows so the empty field lists them (newest first) and a
        // selection of row 2 exists to go stale.
        history("https://news.example/one", "Latest news one", 3_000L)
        history("https://news.example/two", "Latest news two", 2_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        awaitText("Latest news one")

        // First visit: Down enters the list on row 1, the next Down puts the
        // selection on row 2, so the pop carries index 1.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNodeWithText("Latest news two").assertIsSelected()

        // Focus is on the list, so this Back is BrowserRoot's and pops.
        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))
        assertTop(Screen.Home)

        openAddress()
        awaitText("Latest news one")
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        // The bar is a transient entry screen (guidelines §1): a fresh push
        // re-seeds to row 1, so the first ▼ cannot land on the row the
        // previous visit left focused — the stale-index case.
        composeRule.onNodeWithText("Latest news one").assertIsSelected()
        composeRule.onNodeWithText("Latest news two").assertIsNotSelected()
    }

    // ------------------------------------------------------------- the IME gate

    // `#` is the shortcut that carries a real effect while the bar is open, so
    // it is what the gate is tested with. `*` and the digits would be tautologies
    // here: on the Address screen neither reaches a handler even with the gate
    // open, so no assertion about them could fail.

    @Test
    fun theHardwareShortcutsAreSuppressedWhileTheFieldHasFocus() {
        awaitText(str(R.string.app_name))
        openAddress()
        assertFalse("the field must start with the shortcuts off", nightIsOn())

        // The field takes focus on entry and clears `hardwareShortcutsEnabled`
        // while it does, so a "#" typed into the search field is text, not the
        // app-wide night-mode toggle.
        key(KeyEvent.KEYCODE_POUND)

        // Pump the looper so any write the key *should* have caused would have
        // happened, then assert it did not.
        composeRule.waitForIdle()
        Thread.sleep(200)
        composeRule.waitForIdle()

        assertFalse(
            "a # typed into the bar must not toggle night mode",
            nightIsOn(),
        )
        assertTop(Screen.Address)
    }

    @Test
    fun theShortcutsComeBackWhenTheImeHides() {
        awaitText(str(R.string.app_name))
        openAddress()
        assertFalse(nightIsOn())

        // The first Back belongs to the IME: it hides the keyboard and releases
        // the field but leaves Address up. The gate must reopen with focus gone.
        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Address)
        key(KeyEvent.KEYCODE_POUND)

        // The control for the test above: the gate is scoped to the field, so
        // the same key toggles night mode once the field is dismissed. Without
        // it, the first test would also pass against a build where `#" never
        // worked at all.
        awaitNight(true)

        // The next Back now reaches BrowserRoot and leaves Address.
        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))
    }

    @Test
    fun theFirstBackReleasesTheFieldAndTheNextBackLeavesAddress() {
        awaitText(str(R.string.app_name))
        openAddress()

        // Focus starts in the field. With no suggestions there is nothing for
        // the D-pad to move to, so the bar offers the app-owned Hide keyboard
        // action rather than advertising Back as the keyboard key.
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        composeRule.onNodeWithText("Hide keyboard").assertIsDisplayed()
        composeRule.onAllNodesWithText("Suggestions").assertCountEquals(0)
        composeRule.onAllNodesWithText("Back").assertCountEquals(0)

        // On device the IME may consume this Back and hide; when the key reaches
        // the screen directly (as here) its handler mirrors that. Either way the
        // field must release focus rather than keep owning the key.
        key(KeyEvent.KEYCODE_BACK)

        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onAllNodesWithText("Hide keyboard").assertCountEquals(0)
        composeRule.onAllNodesWithText("Suggestions").assertCountEquals(0)

        // With the field released, the next Back is BrowserRoot's.
        key(KeyEvent.KEYCODE_BACK)

        assertTop(Screen.Home)
    }

    @Test
    fun backOnTheFieldWithSuggestionsFocusesTheListAndShowsListHints() {
        history("https://news.example/story", "Example news story", 1_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        type("news")
        awaitText("Search for news")
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        key(KeyEvent.KEYCODE_BACK)

        // The first Back still only dismisses the keyboard and stays on
        // Address, but it must not strand the user: the list owns focus, so
        // its selected row is the visible D-pad target.
        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNodeWithText("Search for news").assertIsSelected()

        // And the bar describes that state instead of going blank.
        composeRule.onNodeWithTag("hint-OK").assertIsDisplayed()
        composeRule.onNodeWithText("Open").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-▲").assertIsDisplayed()
        // Literal on purpose: this test is the proof for the change.
        composeRule.onNodeWithText("Field").assertIsDisplayed()
        composeRule.onNodeWithTag("hint-Back").assertIsDisplayed()
        composeRule.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test
    fun emptyFieldDownChipHidesTheKeyboardAndBackLandsOnHomeWithoutRewritingTheQuery() {
        awaitText(str(R.string.app_name))
        openAddress()

        // No history or bookmarks: the empty field has no suggestion rows for
        // ▼ to move to, so the chip is the app-owned way out and must say so.
        // Back must not be advertised while the field still owns the keyboard.
        composeRule.onNodeWithTag("hint-▼").assertIsDisplayed()
        composeRule.onNodeWithText("Hide keyboard").assertIsDisplayed()
        composeRule.onAllNodesWithText("Back").assertCountEquals(0)

        composeRule.onNodeWithTag("hint-▼").performClick()
        composeRule.waitForIdle()

        // Hiding the keyboard is not an edit: the empty query is still the
        // query, and the field has released Back to the screen.
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNode(hasSetTextAction()).assertTextEquals("")

        key(KeyEvent.KEYCODE_BACK)

        assertTop(Screen.Home)
        awaitText(str(R.string.app_name))
    }

    @Test
    fun downOnTheEmptyFieldHidesTheKeyboard() {
        awaitText(str(R.string.app_name))
        openAddress()

        // No history or bookmarks: the empty field has no suggestion rows for
        // ▼ to move to, so the bar advertises the app-owned Hide keyboard
        // action instead.
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        composeRule.onNodeWithText("Hide keyboard").assertIsDisplayed()

        // The keycap is a D-pad key. Down on the empty field must perform the
        // action the bar names, not fall through to the IME and leave the
        // field focused.
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onAllNodesWithText("Hide keyboard").assertCountEquals(0)
    }

    @Test
    fun downOnTheEmptyFieldHandsFocusToTheResultsSurface() {
        awaitText(str(R.string.app_name))
        openAddress()
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        composeRule.onNodeWithText("Hide keyboard").assertIsDisplayed()

        key(KeyEvent.KEYCODE_DPAD_DOWN)

        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onAllNodesWithText("Hide keyboard").assertCountEquals(0)

        // The release must move focus to the results surface, not clear the
        // focus owner. A cleared owner lets Android's root focus restore
        // re-enter Compose and pick the text field again on a real device,
        // which leaves the IME up and this advertised exit dead.
        composeRule.onNodeWithTag("address-results").assertIsFocused()
    }

    @Test
    fun downOnTheEmptyFieldHidesTheKeyboardBeforeTheImeSeesIt() {
        awaitText(str(R.string.app_name))
        openAddress()
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        composeRule.onNodeWithText("Hide keyboard").assertIsDisplayed()

        // Traditional T9 consumes Down for its candidate strip in the IME
        // stage, so on the reference handset the field only sees it on the
        // pre-IME path. The empty field must release focus there too, or the
        // only advertised keyboard exit is dead on a no-touch device.
        dispatchBeforeIme(KeyEvent.KEYCODE_DPAD_DOWN)

        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onAllNodesWithText("Hide keyboard").assertCountEquals(0)
        composeRule.onNodeWithTag("address-results").assertIsFocused()
    }

    // -------------------------------------------------- field-focused actions

    @Test
    fun theDeleteKeysRemoveCharactersWhetherOrNotTheImeMovedTheCaret() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("123")

        // Probe 0049: the T9 IME's Delete moved the caret to the start and
        // left "123" in the field. Model that state, then press Delete; the
        // key must erase a character rather than be left to the IME.
        composeRule.onNode(hasSetTextAction()).performTextInputSelection(TextRange(0))
        composeRule.waitForIdle()
        repeat(3) { key(KeyEvent.KEYCODE_DEL) }
        composeRule.onNode(hasSetTextAction()).assertTextEquals("")

        // Forward Delete at the end is the same key family, and the field's
        // own handler is a no-op there; the screen must erase it itself.
        type("456")
        repeat(3) { key(KeyEvent.KEYCODE_FORWARD_DEL) }
        composeRule.onNode(hasSetTextAction()).assertTextEquals("")
    }

    @Test
    fun okOnTheFieldSearchesTheTypedQueryAheadOfTheMatchingHistoryRow() {
        history("https://news.example/story", "Example news story", 1_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        type("news")
        awaitText("Search for news")

        // Focus never left the field; OK must act on the typed text — the
        // search — not the matching history row below it.
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://html.duckduckgo.com/html/?q=news"))
    }

    @Test
    fun okOnTheFieldWithNoTextDoesNotOpenAnUnhighlightedHistoryRow() {
        // Probe 0020: the empty field still lists history and keeps the focus
        // ring, so no row is highlighted. OK has no typed target and must leave
        // the user on Address rather than silently opening row zero.
        history("https://html.duckduckgo.com/html/?q=I", "I at DuckDuckGo", 1_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        awaitText("I at DuckDuckGo")

        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Address)
        assertEquals(2, stackSize())
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun okOnTheFieldSearchesTypedEmdenAheadOfAMatchingHistoryRow() {
        // The same hidden-target problem for typed text: the list selection can
        // stay on a history row after the field regains focus. OK on the field
        // must search the typed "emden", not open the row it happens to point
        // at, even though that row matches.
        history("https://emden.example/", "Emden travel", 1_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        type("emden")
        awaitText("Search for emden")
        awaitText("Emden travel")

        // Down moves into the list and onto the typed row; a second Down puts
        // the selection on the matching history row. Tapping the field back
        // returns focus without resetting that selection.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://html.duckduckgo.com/html/?q=emden"))
    }

    @Test
    fun theFirstOkOnTheFieldSearchesBeforeTheImeCommitsTheComposingWord() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("Hell")
        awaitText("Search for Hell")

        // Probes 0014/0015: Traditional T9 consumes OK as a commit of its
        // composing word ("Hell "), so the screen stays on Address and only a
        // second OK reaches KeyboardActions.onGo. Dispatch OK on the pre-IME
        // path the platform uses before the IME sees it: one press must submit
        // the typed query and reach Browse, not leave the bar up.
        dispatchBeforeIme(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://html.duckduckgo.com/html/?q=Hell"))
        assertEquals("the spent bar must not stay under the page", 2, stackSize())
    }

    @Test
    fun downOnTheFieldSelectsTheFirstSuggestionBeforeTheImeSeesIt() {
        history("https://news.example/story", "Example news story", 1_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        type("news")
        awaitText("Search for news")
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        // Probe 0019/0031: Traditional T9 consumes Down for its candidate
        // strip in the IME stage, so the field's normal onPreviewKeyEvent never
        // runs. Dispatch on the pre-IME path the platform actually uses and
        // require the same move into row 1 that the hint bar promises.
        dispatchBeforeIme(KeyEvent.KEYCODE_DPAD_DOWN)

        composeRule.onNodeWithText("Search for news").assertIsSelected()
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
    }

    @Test
    fun upOnTheFirstSuggestionReturnsFocusToTheField() {
        history("https://news.example/story", "Example news story", 1_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        type("news")
        awaitText("Example news story")

        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_UP)

        // Focus is the outcome the row claims: the IME's field is the owner
        // again, so the gate closes with it.
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        // The gate is the observable consequence: a `#` now belongs to the
        // field, not the app-wide night toggle.
        key(KeyEvent.KEYCODE_POUND)
        composeRule.waitForIdle()
        Thread.sleep(200)
        composeRule.waitForIdle()
        assertFalse("a # after Up must be text again, not night mode", nightIsOn())
    }

    @Test
    fun upStepsBackThroughTheSuggestionsBeforeReturningToTheField() {
        history("https://news.example/one", "Latest news one", 3_000L)
        history("https://news.example/two", "Latest news two", 2_000L)
        history("https://news.example/three", "Latest news three", 1_000L)
        awaitText(str(R.string.app_name))
        openAddress()
        type("news")
        awaitText("Search for news")

        // Down from the field lands on row 1, the typed search. Once the list
        // has more rows below, its bar must not keep promising Field for Up.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithTag("hint-▲").assertDoesNotExist()

        key(KeyEvent.KEYCODE_DPAD_UP)

        // Up steps back to row 1 instead of abandoning the list for the field,
        // even though three history rows matched below it.
        composeRule.onNodeWithText("Search for news").assertIsSelected()
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNodeWithTag("hint-▲").assertIsDisplayed()
    }

    @Test
    fun theImeGoActionOpensTheTypedAddressTheSameWayOkDoes() {
        awaitText(str(R.string.app_name))
        openAddress()
        type("example.com")

        // The system IME's Go button (T9 action key on hardware) must reach
        // the same activate() closure as OK: `KeyboardActions(onGo = ...)`.
        composeRule.onNode(hasSetTextAction()).performImeAction()

        assertTop(Screen.Browse("https://example.com"))
    }

    // ------------------------------------------------------- the list screens

    @Test
    fun okOnABookmarkOpensThatPage() {
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitText(str(R.string.app_name))
        openBookmarks()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://saved.example/"))
    }

    @Test
    fun aDigitOnTheBookmarksListOpensThatRow() {
        bookmark("https://one.example/", "Alpha", 1_000L)
        bookmark("https://two.example/", "Bravo", 2_000L)
        awaitText(str(R.string.app_name))
        openBookmarks()

        // Newest first, so 2 is the older save.
        key(KeyEvent.KEYCODE_2)

        assertTop(Screen.Browse("https://one.example/"))
    }

    @Test
    fun okOnAHistoryRowOpensThatPage() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        awaitText(str(R.string.app_name))
        openHistory()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://two.example/"))
    }

    @Test
    fun aDigitOnTheHistoryListOpensThatRow() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        history("https://three.example/", "Charlie", 3_000L)
        awaitText(str(R.string.app_name))
        openHistory()

        key(KeyEvent.KEYCODE_2)

        assertTop(Screen.Browse("https://two.example/"))
    }

    @Test
    fun aHeldOkOnABookmarkOpensOnePageNotOnePerRepeat() {
        bookmark("https://one.example/", "Alpha", 1_000L)
        awaitText(str(R.string.app_name))
        openBookmarks()

        // Re-opening a bookmark is an action; four pushes would leave the stack
        // at seven. This is the list screens' own DpadList guard, distinct from
        // Home's, because each screen builds its own list.
        held(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)

        assertEquals(4, stackSize())
        assertTop(Screen.Browse("https://one.example/"))
    }

    @Test
    fun aHeldOkOnAHistoryRowOpensOnePageNotOnePerRepeat() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitText(str(R.string.app_name))
        openHistory()

        held(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)

        assertEquals(4, stackSize())
    }

    @Test
    fun theBookmarksListScrollsWithAHeldDown() {
        bookmark("https://one.example/", "Alpha", 1_000L)
        bookmark("https://two.example/", "Bravo", 2_000L)
        bookmark("https://three.example/", "Charlie", 3_000L)
        awaitText(str(R.string.app_name))
        openBookmarks()

        // Directions are deliberately unguarded: holding Down must keep moving.
        held(KeyEvent.KEYCODE_DPAD_DOWN, repeats = 2)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // Newest first, three downs from row 1 wraps back to row 1.
        assertTop(Screen.Browse("https://three.example/"))
    }

    @Test
    fun aPageOpenedFromAListCanGoBackToTheList() {
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitText(str(R.string.app_name))
        openBookmarks()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://saved.example/"))

        key(KeyEvent.KEYCODE_BACK)

        // Back from a page opened off a list returns to that list, not Home.
        awaitText(str(R.string.bookmarks_title))
        composeRule.onNodeWithText("1 Saved page").assertIsDisplayed()
    }

    private fun openBookmarks() {
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.bookmarks_title))
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("1 ", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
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
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("1 ", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
