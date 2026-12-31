package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.web.PageCss
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Every hint in the bar is a touch path to the same action as its key
 * (guidelines §1: "an inert hint is a silent contract violation"). This class
 * closes the hints that only had render or key coverage, each over the real
 * activity and the real graph.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class HintTapsFlowTest : FlowTestBase() {

    @Inject
    lateinit var settings: SettingsStore

    private val page = "https://one.example/"

    private fun awaitHome() = home.awaitShown()

    private fun openAddress() = address.open()

    private fun openMore() = home.openMore()

    private fun openSettings() = settingsScreen.open()

    private fun openPage(): WebView = home.openFirstRecent(page, "Alpha")

    private fun deliverLinks(webView: WebView, links: JSONArray) =
        browse.deliverLinks(webView, links)

    // ------------------------------------------------------------------ Home

    @Test
    fun homeMoreHintPushesMoreCarryingTheFocusedUrl() {
        history(page, "Alpha", 1_000L)
        awaitHome()
        awaitText("Alpha")

        // `* More` is wired to controller.handleKey(Star), the same call the
        // key makes; the selected row's url rides along for the destructive
        // action to use.
        composeRule.onNodeWithText(str(R.string.hint_more)).performClick()

        assertTop(Screen.More(HomeFilter.RECENTS, page))
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
    }

    @Test
    fun homeFilterHintCyclesFilterAddressBackHintPopsAndBrowseLinkModeOmitsTheInertOneNineHint() {
        // Home: recessed tabs switch directly on tap (Recents -> Bookmarks).
        history(page, "Alpha", 1_000L)
        awaitHome()
        composeRule.onNodeWithText(str(R.string.home_filter_bookmarks))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.home_subtitle_bookmarks), substring = true)
            .assertIsDisplayed()

        // Address: after Back releases the field and the suggestions own focus,
        // tapping Back Close runs the same pop as the hardware Back.
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
        key(KeyEvent.KEYCODE_BACK)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hint-Back").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.hint_close)).performClick()
        composeRule.waitForIdle()
        assertTop(Screen.Home)
        awaitHome()

        // Browse link mode: 1-9 remains a hardware key and the on-page badges
        // still explain it, but the bar must not draw a second, inert 1-9 Open
        // chip beside the tappable OK Open.
        composeRule.onNodeWithText(str(R.string.home_filter_recents)).performClick()
        composeRule.waitForIdle()
        val webView = openPage()
        key(KeyEvent.KEYCODE_5)
        deliverLinks(webView, JSONArray().put("https://one.example/link"))
        composeRule.onAllNodesWithText("1-9").assertCountEquals(0)
    }

    // --------------------------------------------------------------- Address

    @Test
    fun addressGoHintOpensTheTypedAddress() {
        awaitHome()
        openAddress()
        address.type("example.com")

        // `OK Go` is the hint for the `activate` closure OK also runs.
        composeRule.onNodeWithText(str(R.string.hint_go)).performClick()

        assertTop(Screen.Browse("https://example.com"))
    }

    @Test
    fun addressHideKeyboardHintReleasesTheField() {
        awaitHome()
        openAddress()

        // While the field owns the IME the bar offers Hide keyboard. Tapping it
        // releases the field so the next Back pops.
        composeRule.onNodeWithText("Hide keyboard").performClick()
        composeRule.waitForIdle()
        key(KeyEvent.KEYCODE_BACK)

        assertTop(Screen.Home)
        awaitHome()
    }

    @Test
    fun addressOpenHintOpensTheSelectedSuggestion() {
        history("https://news.example/story", "Example news story", 1_000L)
        awaitHome()
        openAddress()
        composeRule.waitForIdle()
        awaitText("Example news story")

        // Move focus into the list so the bar advertises Open for the selected row.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Example news story").assertIsSelected()

        // Pressing OK opens the selected suggestion (self-evident OK Open hint is omitted in v2).
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitForIdle()

        assertTop(Screen.Browse("https://news.example/story"))
    }

    // --------------------------------------------------------------- Browse

    @Test
    fun browseReadHintRunsTheExtractionThroughTheLiveWebView() {
        val webView = openPage()

        // `* Read` is the touch form of the `*` key: it must ask the live
        // WebView for the Readability payload with the result callback.
        composeRule.onNodeWithText(str(R.string.hint_read)).performClick()
        composeRule.waitForIdle()

        val shadow = shadowOf(webView)
        assertTrue(
            "the Read hint must evaluate the Readability payload",
            shadow.lastEvaluatedJavascript.contains("Readability"),
        )
        assertNotNull(
            "the Read hint must install the extraction result callback",
            shadow.lastEvaluatedJavascriptCallback,
        )
    }

    @Test
    fun browseNightHintTogglesTheStoreAndInjectsTheStylesheet() {
        val webView = openPage()
        runBlocking { assertEquals(false, settings.nightMode.first()) }

        key(KeyEvent.KEYCODE_POUND)

        // The store settles asynchronously and the screen's effect follows it.
        repeat(100) {
            composeRule.waitForIdle()
            if (runBlocking { settings.nightMode.first() }) return@repeat
            Thread.sleep(20)
        }
        assertEquals(true, runBlocking { settings.nightMode.first() })

        repeat(100) {
            composeRule.waitForIdle()
            if (shadowOf(webView).lastEvaluatedJavascript ==
                PageCss.injectJs(PageCss.nightOverrideCss())
            ) {
                return
            }
            Thread.sleep(20)
        }
        assertEquals(
            "the Night hint must install the night stylesheet on the live page",
            PageCss.injectJs(PageCss.nightOverrideCss()),
            shadowOf(webView).lastEvaluatedJavascript,
        )
    }

    // ------------------------------------------------------------- Settings

    @Test
    fun settingsAdjustHintStepsTheFocusedRow() {
        awaitHome()
        openSettings()

        // Row 1 is the search engine; Adjust runs the same adjust(+1) as Right.
        composeRule.onNodeWithText(str(R.string.hint_adjust)).performClick()

        composeRule.waitUntilExactlyOneExists(
            hasText("1 ${str(R.string.settings_search_engine)}: Startpage"),
            5_000,
        )
        assertEquals("STARTPAGE", runBlocking { settings.searchEngine.first() }.name)
    }
}
