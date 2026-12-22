package com.crowleysimon.browser

import android.view.KeyEvent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import com.crowleysimon.browser.data.BrowserDatabase
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.stableIdFor
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Settings and Licences over the real graph: rows built by the real
 * `SettingsViewModel`, values written through the real DataStore-backed
 * `SettingsStore` and read back both off screen and out of the store.
 *
 * Every adjustment is asserted on the row label as well as the store, so a
 * change that reaches one but not the other fails.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SettingsFlowTest : FlowTestBase() {

    @Inject
    lateinit var settings: com.crowleysimon.browser.settings.SettingsStore

    private fun has(text: String): Boolean =
        composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    /** Home → More → Settings, the production route. */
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

    private fun storeEngine() = runBlocking { settings.searchEngine.first() }
    private fun storeZoom() = runBlocking { settings.textZoomPercent.first() }
    private fun storePageZoom() = runBlocking { settings.pageZoomPercent.first() }
    private fun storeBlocklist() = runBlocking { settings.blocklistEnabled.first() }
    private fun storeHints() = runBlocking { settings.hintBarStyle.first() }
    private fun storeNight() = runBlocking { settings.nightMode.first() }

    // ------------------------------------------------------------- arrival

    @Test
    fun settingsShowsEveryRowWithItsStoredValue() {
        openSettings()

        // The rows exist and carry their real values, not placeholders.
        composeRule.onNodeWithText("1 ${str(R.string.settings_search_engine)}: DuckDuckGo")
            .assertIsDisplayed()
        composeRule.onNodeWithText("2 ${str(R.string.settings_text_zoom)}: 100%")
            .assertIsDisplayed()
        composeRule.onNodeWithText("3 ${str(R.string.settings_page_zoom)}: 100%")
            .assertIsDisplayed()
        composeRule.onNodeWithText("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_on)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText("5 ${str(R.string.settings_update_blocklist)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText("6 ${str(R.string.settings_night_mode)}: ${str(R.string.settings_off)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText("7 ${str(R.string.settings_hint_bar)}: Default")
            .assertIsDisplayed()
        composeRule.onNodeWithText("8 ${str(R.string.settings_clear_history)}")
            .assertIsDisplayed()
        composeRule.onNodeWithText("9 ${str(R.string.settings_licences)}")
            .assertIsDisplayed()
    }

    @Test
    fun settingsReflectsValuesSeededThroughTheRealStore() {
        runBlocking {
            settings.setTextZoomPercent(175)
            settings.setPageZoomPercent(145)
            settings.setBlocklistEnabled(false)
        }
        openSettings()

        composeRule.onNodeWithText("2 ${str(R.string.settings_text_zoom)}: 175%")
            .assertIsDisplayed()
        composeRule.onNodeWithText("3 ${str(R.string.settings_page_zoom)}: 145%")
            .assertIsDisplayed()
        composeRule.onNodeWithText("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_off)}")
            .assertIsDisplayed()
    }

    // ------------------------------------------------------------- adjusting

    @Test
    fun rightCyclesTheSearchEngineAndWritesItThrough() {
        openSettings()

        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        // DuckDuckGo → Startpage, on screen and in the store.
        composeRule.waitUntilExactlyOneExists(
            hasText("1 ${str(R.string.settings_search_engine)}: Startpage"),
            5_000,
        )
        org.junit.Assert.assertEquals("STARTPAGE", storeEngine().name)
    }

    @Test
    fun leftCyclesTheSearchEngineBackwards() {
        runBlocking { settings.setSearchEngine(com.crowleysimon.browser.web.SearchEngine.GOOGLE) }
        openSettings()
        composeRule.onNodeWithText("1 ${str(R.string.settings_search_engine)}: Google")
            .assertIsDisplayed()

        key(KeyEvent.KEYCODE_DPAD_LEFT)

        composeRule.waitUntilExactlyOneExists(
            hasText("1 ${str(R.string.settings_search_engine)}: Startpage"),
            5_000,
        )
        org.junit.Assert.assertEquals("STARTPAGE", storeEngine().name)
    }

    @Test
    fun rightOnTheZoomRowStepsItByTen() {
        openSettings()
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        composeRule.waitUntilExactlyOneExists(
            hasText("2 ${str(R.string.settings_text_zoom)}: 110%"),
            5_000,
        )
        org.junit.Assert.assertEquals(110, storeZoom())
    }

    @Test
    fun leftOnTheZoomRowStepsItDown() {
        openSettings()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_LEFT)

        composeRule.waitUntilExactlyOneExists(
            hasText("2 ${str(R.string.settings_text_zoom)}: 90%"),
            5_000,
        )
        org.junit.Assert.assertEquals(90, storeZoom())
    }

    @Test
    fun rightOnThePageZoomRowStepsItByFive() {
        openSettings()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        composeRule.waitUntilExactlyOneExists(
            hasText("3 ${str(R.string.settings_page_zoom)}: 105%"),
            5_000,
        )
        org.junit.Assert.assertEquals(105, storePageZoom())
        org.junit.Assert.assertEquals(100, storeZoom())
    }

    @Test
    fun okOnTheBlocklistRowTogglesIt() {
        openSettings()
        org.junit.Assert.assertTrue(storeBlocklist())

        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(
            hasText("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_off)}"),
            5_000,
        )
        org.junit.Assert.assertFalse(storeBlocklist())
    }

    @Test
    fun rightOnTheHintBarRowChangesItsStyle() {
        openSettings()
        repeat(6) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        org.junit.Assert.assertEquals(
            com.crowleysimon.browser.settings.HintBarStyle.DEFAULT,
            storeHints(),
        )

        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        composeRule.waitUntilExactlyOneExists(
            hasText("7 ${str(R.string.settings_hint_bar)}: Compact"),
            5_000,
        )
        org.junit.Assert.assertEquals(
            com.crowleysimon.browser.settings.HintBarStyle.COMPACT,
            storeHints(),
        )
    }

    @Test
    fun rightOnTheNightModeRowFlipsTheStoredSetting() {
        openSettings()
        repeat(5) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        org.junit.Assert.assertFalse(storeNight())

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(
            hasText("6 ${str(R.string.settings_night_mode)}: ${str(R.string.settings_on)}"),
            5_000,
        )
        org.junit.Assert.assertTrue(storeNight())
    }

    // -------------------------------------------------------- destructive

    @Test
    fun clearHistoryAsksFirstAndCancellingKeepsTheRows() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        openSettings()
        repeat(7) { key(KeyEvent.KEYCODE_DPAD_DOWN) }

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.clear_history_confirm_title))
        // Nothing is deleted until the dialog is confirmed.
        org.junit.Assert.assertEquals(2, runBlocking { database.historyDao().count() })

        composeRule.onNodeWithText(str(R.string.confirm_cancel)).performClick()

        awaitGone(str(R.string.clear_history_confirm_title))
        // Dismissed: the rows are still there.
        org.junit.Assert.assertEquals(2, runBlocking { database.historyDao().count() })
    }

    @Test
    fun confirmingClearHistoryEmptiesTheTableAndTheListWithIt() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        openSettings()
        repeat(7) { key(KeyEvent.KEYCODE_DPAD_DOWN) }

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.clear_history_confirm_title))
        // Material's AlertDialog puts its buttons in a separate window, so they
        // are addressed by tapping rather than by key. See ConfirmDialogFlowTest.
        composeRule.onNodeWithText(str(R.string.clear_history_confirm_button))
            .performClick()

        org.junit.Assert.assertEquals(0, runBlocking { database.historyDao().count() })
        composeRule.waitUntil(
            5_000,
        ) { composeRule.onAllNodesWithText("Alpha", substring = true).fetchSemanticsNodes().isEmpty() }
    }

    // ------------------------------------------------------------ licences

    @Test
    fun okOnTheLicencesRowOpensTheLicencesList() {
        openSettings()
        repeat(8) { key(KeyEvent.KEYCODE_DPAD_DOWN) }

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        awaitText(str(R.string.licences_title))
        assertTop(Screen.Licences)
        composeRule.onNodeWithText("OkHttp").assertIsDisplayed()
        composeRule.onNodeWithText("Dagger/Hilt").assertIsDisplayed()
        composeRule.onNodeWithText("Sentry Android SDK").assertIsDisplayed()
    }

    @Test
    fun theLicencesScreenRendersEveryEntryAndItsLicenceThroughToTheLast() {
        openSettings()
        repeat(8) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.licences_title))

        // Drive the selection down the whole list: each declared entry and its
        // licence must be rendered, and the last one must be reachable — that
        // is the audit trail the screen exists to show.
        val entries = com.crowleysimon.browser.data.Licenses.entries
        entries.forEachIndexed { index, entry ->
            if (index > 0) key(KeyEvent.KEYCODE_DPAD_DOWN)
            composeRule.onNodeWithText(entry.name).assertIsDisplayed()
            assertTrue(
                "the licence for ${entry.name} must be rendered",
                composeRule.onAllNodesWithText(entry.licence).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        composeRule.onNodeWithText(entries.last().name).assertIsDisplayed()
    }

    @Test
    fun theLicencesListScrollsAndClosesWithBack() {
        openSettings()
        repeat(8) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.licences_title))

        // Down moves the selection, which scrolls the read-only list.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        // OK does nothing here: the screen is read-only.
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Licences)

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Settings)
        awaitText(str(R.string.settings_title))
    }
}
