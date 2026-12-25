package com.crowleysimon.browser.ui.screens.address

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.v2screens.AddressScreenRenderRobot
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
 * AddressScreen had no test that rendered it — only the ViewModel was
 * covered. The screen is the whole IME-gated suggestion flow, so this pins
 * what a user actually sees: the prompt, the ranked rows, the "no matches"
 * line, and the focus rule that keeps hardware keys out while the IME is up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AddressScreenRenderTest {
    @get:Rule
    val address = AddressScreenRenderRobot()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher + SupervisorJob())
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null

    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()
    private lateinit var controller: AppController

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-addr-", ".preferences_pb")
        file.delete()
        tempFile = file
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        settings = SettingsStore(dataStore)
        controller = AppController(navigator)
        history.rows.value = listOf(
            HistoryEntity("h1", "https://news.example.com", "News", 5),
            HistoryEntity("h2", "https://shop.example.com", "Shop", 4),
        )
    }

    @After
    fun tearDown() {
        tempFile?.delete()
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun show(text: String = "") {
        address.show(history, bookmarks, settings, navigator, controller, text)
    }

    @Test
    fun addressScreen_rendersThePromptAndItsImeHints() {
        navigator.push(Screen.Address)
        show()

        address.assertTextDisplayed(str(R.string.address_hint))
        address.assertTextDisplayed(str(R.string.hint_go))
        address.assertTextDisplayed("Suggestions")
        // Suggestions exist, so ▼ belongs to them; the app no longer offers
        // Back as the keyboard key while the field is focused, and the IME's
        // `#` mode switch has no tappable app action to advertise.
        address.assertTextCount("Hide keyboard", 0)
        address.assertTagDoesNotExist("hint-#")
        address.assertHintBarPinnedToBottom(str(R.string.hint_suggestions))
    }

    @Test
    fun addressScreen_fieldHintsAreAllTappable() {
        navigator.push(Screen.Address)
        show()

        // Every displayed hint is wired to the same action as its key, so
        // touch users have a working fallback for OK and ▼ Suggestions.
        address.assertTagDisplayedAndEnabled("hint-OK")
        address.assertTagDisplayedAndEnabled("hint-▼")
        address.assertTagDoesNotExist("hint-#")
    }

    @Test
    fun addressScreen_hintIsAPlaceholder_visibleOnlyWhileTheBarIsEmpty() {
        navigator.push(Screen.Address)
        show()

        // Empty bar: the prompt is on screen, which is what the flow suites
        // await on entry.
        address.assertTextDisplayed(str(R.string.address_hint))

        address.enterText("example.com")
        address.waitForIdle()

        // Typed: the prompt is a placeholder, not a permanent sibling label
        // that the query glues itself onto ("Search or type URLexample.com").
        // It must be gone, and the field's text must be exactly the query.
        address.assertTextCount(str(R.string.address_hint), 0)
        address.assertFieldText("example.com")
    }

    @Test
    fun addressScreen_typedQuery_showsSearchRowAboveMatchingHistory() {
        navigator.push(Screen.Address)
        show("news")

        // Probe 0018: the typed intent is a visible row of its own, above the
        // history row that happens to match it.
        address.assertTextDisplayed("Search for news")
        address.assertTextDisplayed("News")
    }

    @Test
    fun addressScreen_typedUrl_showsTheFullUrlOnceAndKeepsTheRowToTwoLines() {
        navigator.push(Screen.Address)
        val url = "https://html.duckduckgo.com/html/?q=Fyr"
        show(url)

        address.assertTypedUrlRowAndGeometry(url)
    }

    @Test
    fun addressScreen_typedQuery_showsMatchingRowsWithTheirUrls() {
        navigator.push(Screen.Address)
        show("news")

        // A matching history row renders as its title with the URL muted
        // underneath, and the "no matches" line must not also be there.
        address.assertTextDisplayed("News")
        address.assertTextDisplayed("https://news.example.com")
        address.assertTextCount(str(R.string.address_no_matches), 0)
    }

    @Test
    fun addressScreen_bookmarkOutranksHistoryForTheSameQuery() {
        bookmarks.rows.value = listOf(
            BookmarkEntity("b1", "https://news.example.com", "Saved news", 9, 9),
        )
        navigator.push(Screen.Address)
        show("news")

        // The bookmark and the history entry share a URL; dedupe must keep the
        // bookmark's title, or the user sees a different label for the page
        // they saved.
        address.assertTextDisplayed("Saved news")
        address.assertTextCount("News", 0)
    }

    @Test
    fun addressScreen_queryWithNoHistory_showsTheSearchRowInsteadOfTheFallbackLine() {
        navigator.push(Screen.Address)
        show("zzzz")

        // Probe 0013: no matching history still leaves the typed search as a
        // real row, so the screen no longer reduces to "press OK to search".
        address.assertTextDisplayed("Search for zzzz")
        address.assertTextCount(str(R.string.address_no_matches), 0)
        address.assertTextCount("News", 0)
    }

    @Test
    fun addressScreen_searchOnlyState_keepsTheHintBarPinned() {
        navigator.push(Screen.Address)
        show("zzzz")

        // The search row is the screen's shortest populated state: nothing
        // takes the flexible middle, so the bar floats directly under it
        // unless that state is weighted too.
        address.assertTextDisplayed("Search for zzzz")
        address.assertHintBarPinnedToBottom(str(R.string.hint_suggestions))
    }

    @Test
    fun addressScreen_fieldTakesFocusSoHardwareShortcutsAreGated() {
        navigator.push(Screen.Address)
        show()

        // The screen autofocuses the text field on entry; while the IME is up
        // MainActivity must stop intercepting `*`/`#`/Call, or a keypress
        // would both type and trigger a screen action.
        assertEquals(false, controller.hardwareShortcutsEnabled)
    }

    @Test
    fun addressScreen_hideKeyboardHintReleasesFieldAndHidesBar() {
        navigator.push(Screen.Home)
        navigator.push(Screen.Address)
        // With no suggestions, ▼ has nowhere to move, so it becomes the
        // app-owned Hide keyboard action.
        history.rows.value = emptyList()
        show()

        // Once ▼ releases the field, the dock hides because list navigation
        // and Back are obvious.
        address.clickText("Hide keyboard")
        address.waitForIdle()
        address.assertFieldNotFocused()
        address.assertTextCount("Hide keyboard", 0)
        address.assertTextCount("Suggestions", 0)
    }
}
