package com.crowleysimon.browser.ui.screens.address

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
import com.crowleysimon.browser.testing.assertHintBarPinned
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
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
import org.junit.Assert.assertTrue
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
    val compose = createComposeRule()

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
        val viewModel = AddressViewModel(history, bookmarks, settings, navigator)
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                AddressScreen(navigator = navigator, viewModel = viewModel)
            }
        }
        compose.waitForIdle()
        if (text.isNotEmpty()) {
            // The screen clears the query on open (the activity-scoped ViewModel
            // must not leak a previous visit's text), so a populated screen is
            // produced by typing after it is shown, not by pre-seeding the VM.
            compose.onNode(hasSetTextAction()).performTextInput(text)
            compose.waitForIdle()
        }
    }

    @Test
    fun addressScreen_rendersThePromptAndItsImeHints() {
        navigator.push(Screen.Address)
        show()

        compose.onNodeWithText(str(R.string.address_hint)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.hint_go)).assertIsDisplayed()
        compose.onNodeWithText("Suggestions").assertIsDisplayed()
        // Suggestions exist, so ▼ belongs to them; the app no longer offers
        // Back as the keyboard key while the field is focused.
        compose.onAllNodesWithText("Hide keyboard").assertCountEquals(0)
        compose.assertHintBarPinned(str(R.string.hint_digits))
    }

    @Test
    fun addressScreen_namesTheKeyThatSwitchesTheImeToDigitsAndSymbols() {
        navigator.push(Screen.Address)
        show()

        // Typing goes through Traditional T9, which never sends the pressed
        // digits: five digit presses become a word ("Illnp"), so an IP address
        // or a URL path is untypable until the IME is switched to 123. Its
        // default mode key is `#`, which the app's night-mode gate already
        // leaves to the IME while the field has focus. The field-focused bar
        // must name it: without this hint nothing on the screen says a numeric
        // mode exists.
        //
        // The label is literal on purpose: this test is the proof for the
        // change, and referring to the new `hint_digits` resource would fail
        // compilation (not the assertion) when the production change is
        // reverted.
        compose.onNodeWithTag("hint-#").assertIsDisplayed()
        compose.onNodeWithText("123 / symbols").assertIsDisplayed()
    }

    @Test
    fun addressScreen_hintIsAPlaceholder_visibleOnlyWhileTheBarIsEmpty() {
        navigator.push(Screen.Address)
        show()

        // Empty bar: the prompt is on screen, which is what the flow suites
        // await on entry.
        compose.onNodeWithText(str(R.string.address_hint)).assertIsDisplayed()

        compose.onNode(hasSetTextAction()).performTextInput("example.com")
        compose.waitForIdle()

        // Typed: the prompt is a placeholder, not a permanent sibling label
        // that the query glues itself onto ("Search or type URLexample.com").
        // It must be gone, and the field's text must be exactly the query.
        compose.onAllNodesWithText(str(R.string.address_hint)).assertCountEquals(0)
        compose.onNode(hasSetTextAction()).assertTextEquals("example.com")
    }

    @Test
    fun addressScreen_typedQuery_showsSearchRowAboveMatchingHistory() {
        navigator.push(Screen.Address)
        show("news")

        // Probe 0018: the typed intent is a visible row of its own, above the
        // history row that happens to match it.
        compose.onNodeWithText("Search for news").assertIsDisplayed()
        compose.onNodeWithText("News").assertIsDisplayed()
    }

    @Test
    fun addressScreen_typedUrl_showsTheFullUrlOnceAndKeepsTheRowToTwoLines() {
        navigator.push(Screen.Address)
        val url = "https://html.duckduckgo.com/html/?q=Fyr"
        show(url)

        // A typed URL is one action: the title names the host, and the full URL
        // appears once underneath rather than wrapping in the title and being
        // printed again as the subtitle. The unmerged tree separates the title
        // and subtitle, and the results tag excludes the field's own text.
        val row = hasAnyAncestor(hasTestTag("address-results"))
        val title = compose.onNodeWithText(
            "Go to html.duckduckgo.com",
            useUnmergedTree = true,
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("title wrapped to ${title.height}", title.height < 40.dp)

        compose.onAllNodes(
            hasText(url, substring = true) and row,
            useUnmergedTree = true,
        ).assertCountEquals(1)

        compose.onNode(
            hasText(url) and row,
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    @Test
    fun addressScreen_typedQuery_showsMatchingRowsWithTheirUrls() {
        navigator.push(Screen.Address)
        show("news")

        // A matching history row renders as its title with the URL muted
        // underneath, and the "no matches" line must not also be there.
        compose.onNodeWithText("News").assertIsDisplayed()
        compose.onNodeWithText("https://news.example.com").assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.address_no_matches)).assertCountEquals(0)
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
        compose.onNodeWithText("Saved news").assertIsDisplayed()
        compose.onAllNodesWithText("News").assertCountEquals(0)
    }

    @Test
    fun addressScreen_queryWithNoHistory_showsTheSearchRowInsteadOfTheFallbackLine() {
        navigator.push(Screen.Address)
        show("zzzz")

        // Probe 0013: no matching history still leaves the typed search as a
        // real row, so the screen no longer reduces to "press OK to search".
        compose.onNodeWithText("Search for zzzz").assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.address_no_matches)).assertCountEquals(0)
        compose.onAllNodesWithText("News").assertCountEquals(0)
    }

    @Test
    fun addressScreen_searchOnlyState_keepsTheHintBarPinned() {
        navigator.push(Screen.Address)
        show("zzzz")

        // The search row is the screen's shortest populated state: nothing
        // takes the flexible middle, so the bar floats directly under it
        // unless that state is weighted too.
        compose.onNodeWithText("Search for zzzz").assertIsDisplayed()
        compose.assertHintBarPinned(str(R.string.hint_digits))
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
        compose.onNodeWithText("Hide keyboard").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onAllNodesWithText("Hide keyboard").assertCountEquals(0)
        compose.onAllNodesWithText("Suggestions").assertCountEquals(0)
    }
}
