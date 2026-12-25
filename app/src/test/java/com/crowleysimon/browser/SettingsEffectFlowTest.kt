package com.crowleysimon.browser

import android.view.KeyEvent
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.robots.flow.settingseffect.SettingsEffectFlowRobot
import com.crowleysimon.browser.ui.nav.HomeFilter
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
 * The settings that change what the app *looks* like, and the two empty/focal
 * states the routing suites walked past.
 *
 * `SettingsFlowTest` proves a value reaches the store and the row label. That
 * is half the claim: a setting whose effect is never observed is a setting that
 * could be wired to nothing. These tests cross screens — change the setting,
 * leave, and check the app actually looks different — and cover the More menu's
 * own delete path, which is a different code path from the Bookmarks screen's
 * even though the dialog looks the same.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SettingsEffectFlowTest : FlowTestBase() {

    private val settingsEffects = SettingsEffectFlowRobot(browser)

    @Inject
    lateinit var settings: SettingsStore

    private fun storeHintStyle() = runBlocking { settings.hintBarStyle.first() }
    private fun storeZoom() = runBlocking { settings.textZoomPercent.first() }
    private fun storePageZoom() = runBlocking { settings.pageZoomPercent.first() }
    private fun storeEngine() = runBlocking { settings.searchEngine.first() }
    private fun nightIsOn() = runBlocking { settings.nightMode.first() }

    /**
     * Home → More → Settings.
     *
     * The digit shortcut rather than Down-twice-OK: the More menu deliberately
     * remembers its selection between visits (`HomeNavigationFlowTest` pins
     * that), so "Down Down OK" only reaches Settings on a menu that has never
     * been opened, and these tests go there more than once.
     */
    private fun openSettings() {
        key(KeyEvent.KEYCODE_STAR)
        awaitMore()
        key(KeyEvent.KEYCODE_3)
        awaitText(str(R.string.settings_title))
    }

    /**
     * Settings is two levels down (Home → More → Settings), so unwinding to
     * Home is two Backs. One would stop on the More menu.
     */
    private fun backToHome() {
        key(KeyEvent.KEYCODE_BACK)
        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))
    }

    /** Moves the settings selection down [times] rows, from the engine row. */
    private fun downTo(row: Int) {
        repeat(row) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
    }

    private fun bookmarkCount() =
        runBlocking { database.bookmarkDao().observeAll().first().size }

    /**
     * Waits for the More menu to be on screen.
     *
     * Not `awaitText(more_title)`: the More menu's title is "More" and so is
     * the label of Home's `*` hint, so that wait is already satisfied while
     * still on Home. Asserting after it would be asserting against a screen
     * that has not composed. The numbered first row is unique to the menu.
     */
    private fun awaitMore() {
        settingsEffects.awaitText("1 ${str(R.string.more_open_bookmarks)}")
    }

    // -------------------------------------------------------- the hint bar

    @Test
    fun turningTheHintBarOffRemovesItFromTheScreen() {
        awaitText(str(R.string.app_name))
        openSettings()
        // The hint bar is the strip of key/label pairs along the bottom. On
        // Home it reads "OK Open" and "* More".
        backToHome()
        browser.assertTextDisplayed(str(R.string.hint_more))

        // Set it off through the UI: row 7, two rights from Default.
        openSettings()
        downTo(6)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        settingsEffects.awaitText(
            "7 ${str(R.string.settings_hint_bar)}: ${str(R.string.hint_style_compact)}",
        )
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        settingsEffects.awaitText("7 ${str(R.string.settings_hint_bar)}: ${str(R.string.hint_style_off)}")
        assertEquals(
            com.crowleysimon.browser.settings.HintBarStyle.OFF,
            storeHintStyle(),
        )

        backToHome()

        // The point of the test: the setting is not just a label, the bar is gone.
        browser.assertTextDoesNotExist(str(R.string.hint_more))
    }

    @Test
    fun aCompactHintBarKeepsTheHintsButShrinksThem() {
        runBlocking { settings.setHintBarStyle(com.crowleysimon.browser.settings.HintBarStyle.COMPACT) }
        awaitText(str(R.string.app_name))

        // The control for the test above: compact is a size, not a removal, so
        // the hints must still be there.
        browser.assertTextDisplayed(str(R.string.hint_more))
    }

    @Test
    fun aCompactHintBarRendersShorterThanTheDefaultOne() {
        awaitText(str(R.string.app_name))
        val defaultHeight = settingsEffects.hintHeight(str(R.string.hint_more))

        runBlocking { settings.setHintBarStyle(com.crowleysimon.browser.settings.HintBarStyle.COMPACT) }
        settingsEffects.awaitHintShorterThan(str(R.string.hint_more), defaultHeight)

        // The size reduction itself: the same hint cell, one dp tighter at
        // each edge. Without it, "Compact" would be a label that changes
        // nothing.
        val compactHeight = settingsEffects.hintHeight(str(R.string.hint_more))
        assertTrue(
            "Compact must render a shorter bar than Default " +
                "(default=$defaultHeight, compact=$compactHeight)",
            compactHeight < defaultHeight,
        )
        browser.assertTextDisplayed(str(R.string.hint_more))
    }

    // ------------------------------------------------------------- the zoom

    @Test
    fun steppingTheZoomDownStopsAtTheMinimum() {
        // One step below the floor, so a single Left is the whole test — no
        // repeat timing, and the store's own clamp cannot mask a missing one
        // because the label is read back off the screen.
        runBlocking { settings.setTextZoomPercent(55) }
        openSettings()
        downTo(1)
        browser.assertTextDisplayed("2 ${str(R.string.settings_text_zoom)}: 55%")

        key(KeyEvent.KEYCODE_DPAD_LEFT)

        settingsEffects.awaitText("2 ${str(R.string.settings_text_zoom)}: 50%")
        assertEquals(50, storeZoom())
    }

    @Test
    fun steppingTheZoomUpStopsAtTheMaximum() {
        runBlocking { settings.setTextZoomPercent(195) }
        openSettings()
        downTo(1)

        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        settingsEffects.awaitText("2 ${str(R.string.settings_text_zoom)}: 200%")
        assertEquals(200, storeZoom())
    }

    @Test
    fun steppingThePageZoomStopsAtTheMinimumAndLeavesTextZoom() {
        runBlocking { settings.setPageZoomPercent(55) }
        openSettings()
        downTo(2)
        browser.assertTextDisplayed("3 ${str(R.string.settings_page_zoom)}: 55%")

        key(KeyEvent.KEYCODE_DPAD_LEFT)

        settingsEffects.awaitText("3 ${str(R.string.settings_page_zoom)}: 50%")
        // A further Left at the floor must stay at 50%, not step to 45%.
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        browser.waitForIdle()
        browser.assertTextDisplayed("3 ${str(R.string.settings_page_zoom)}: 50%")
        assertEquals(50, storePageZoom())
        assertEquals(100, storeZoom())
    }

    // ---------------------------------------------------------- the engine

    @Test
    fun steppingTheEngineLeftFromTheFirstWrapsToTheLast() {
        // DuckDuckGo is first in the enum; stepping left from the first entry
        // must wrap to the last rather than stick or crash.
        assertEquals("DUCKDUCKGO", storeEngine().name)
        openSettings()

        key(KeyEvent.KEYCODE_DPAD_LEFT)

        settingsEffects.awaitText("1 ${str(R.string.settings_search_engine)}: Bing")
        assertEquals("BING", storeEngine().name)
    }

    @Test
    fun steppingTheEngineRightFromTheLastWrapsToTheFirst() {
        runBlocking { settings.setSearchEngine(com.crowleysimon.browser.web.SearchEngine.BING) }
        openSettings()
        browser.assertTextDisplayed("1 ${str(R.string.settings_search_engine)}: Bing")

        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        settingsEffects.awaitText("1 ${str(R.string.settings_search_engine)}: DuckDuckGo")
        assertEquals("DUCKDUCKGO", storeEngine().name)
    }

    // ------------------------------------------------ night mode app-wide

    @Test
    fun thePoundKeyPersistsNightModeWhereSettingsCanSeeIt() {
        awaitText(str(R.string.app_name))
        assertFalse(nightIsOn())

        // `#` outside a screen override is the app-wide night toggle, and it
        // writes through the store rather than any in-memory flag.
        key(KeyEvent.KEYCODE_POUND)

        repeat(100) {
            browser.waitForIdle()
            if (nightIsOn()) return@repeat
            Thread.sleep(20)
        }
        assertTrue("the # key must persist night mode to the store", nightIsOn())

        openSettings()

        // The cross-screen proof: the persisted setting is what Settings shows.
        browser.assertTextDisplayed(
            "6 ${str(R.string.settings_night_mode)}: ${str(R.string.settings_on)}",
        )
    }

    @Test
    fun theAdjustHintStepsTheFocusedRowLikeTheRightKey() {
        openSettings()
        downTo(1)
        browser.assertTextDisplayed("2 ${str(R.string.settings_text_zoom)}: 100%")

        // The hint bar's "◀▶" row is the touch equivalent of the Right key and
        // must reach the same guarded action, not a private one.
        browser.clickText(str(R.string.hint_adjust))

        settingsEffects.awaitText("2 ${str(R.string.settings_text_zoom)}: 110%")
        assertEquals(110, storeZoom())
    }

    // ------------------------------------------------------------- licences

    @Test
    fun theLicencesListDoesNotWrapUpwards() {
        openSettings()
        downTo(8)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.licences_title))
        val first = com.crowleysimon.browser.data.Licenses.entries.first()
        val last = com.crowleysimon.browser.data.Licenses.entries.last()
        browser.assertTextDisplayed(first.name)

        key(KeyEvent.KEYCODE_DPAD_UP)

        // A read-only screen sets `wrapUp = false`: Up on the first entry is a
        // no-op rather than a jump to the bottom of the list.
        settingsEffects.assertTextDisplayedAndSelected(first.name)
        settingsEffects.assertSelectedTextCount(last.name, 0)
    }

    // ---------------------------------------------------- Home empty states

    @Test
    fun theBookmarksFilterWithNothingSavedShowsItsOwnEmptyState() {
        awaitText(str(R.string.app_name))
        browser.assertTextDisplayed(str(R.string.home_empty_recents))

        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)

        // Each filter has its own copy, and switching must not leave the
        // recents message on screen.
        browser.assertTextDisplayed(str(R.string.home_empty_bookmarks))
        browser.assertTextDoesNotExist(str(R.string.home_empty_recents))
        browser.assertTextDisplayed(str(R.string.home_empty_bookmarks_hint))
    }

    @Test
    fun theBookmarksFilterWithNothingSavedTakesNoDeleteAction() {
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        settingsEffects.assertTextDisplayedAndSelected(str(R.string.home_filter_bookmarks))

        key(KeyEvent.KEYCODE_STAR)
        awaitMore()

        // There is no focused row, so there is nothing to delete and the menu
        // must not offer it — offering it would open a confirm dialog naming
        // nothing. The wait above matters: asserting on a menu that has not
        // composed yet would pass whatever it goes on to show.
        assertTop(Screen.More(HomeFilter.BOOKMARKS, null))
        // `substring`, because the rows are numbered ("4 Delete bookmark"): an
        // exact match would not see the row and would pass either way.
        browser.assertTextDoesNotExist(str(R.string.more_delete_bookmark), substring = true)
        browser.assertTextDisplayed("3 ${str(R.string.more_open_settings)}")
    }

    // ------------------------------------------- the More menu's own delete

    @Test
    fun theMoreMenuDeletesTheFocusedBookmarkAfterConfirming() {
        awaitText(str(R.string.app_name))
        bookmark("https://one.example/", "Alpha", 1_000L)
        bookmark("https://two.example/", "Bravo", 2_000L)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        browser.assertTextSelected(str(R.string.home_filter_bookmarks))
        // One Down from the chip enters the list; a second would move the
        // selection off row 1.
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        key(KeyEvent.KEYCODE_STAR)
        awaitMore()
        assertTop(Screen.More(HomeFilter.BOOKMARKS, "https://two.example/"))

        // Row 4 on the bookmarks filter.
        downTo(3)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.delete_confirm_title))
        assertEquals("nothing is deleted until the dialog is confirmed", 2, bookmarkCount())

        dialog.clickButton(str(R.string.delete_confirm_button))

        awaitGone(str(R.string.delete_confirm_title))
        // The More menu pops itself back to Home after the delete, so the user
        // lands where they started rather than on a menu about a row that is
        // gone.
        awaitText(str(R.string.app_name))
        assertEquals(1, bookmarkCount())
        browser.assertTextDisplayed("1 Alpha")
        browser.assertTextDoesNotExist("Bravo")
    }

    @Test
    fun cancellingTheMoreMenuDeleteKeepsTheBookmarkAndTheMenu() {
        awaitText(str(R.string.app_name))
        bookmark("https://one.example/", "Alpha", 1_000L)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        browser.assertTextSelected(str(R.string.home_filter_bookmarks))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_STAR)
        awaitMore()
        downTo(3)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.delete_confirm_title))

        dialog.clickButton(str(R.string.confirm_cancel))

        awaitGone(str(R.string.delete_confirm_title))
        assertEquals("cancelling must not delete the bookmark", 1, bookmarkCount())
        // The menu is still underneath, not popped anywhere.
        assertTop(Screen.More(HomeFilter.BOOKMARKS, "https://one.example/"))
        awaitMore()
    }
}
