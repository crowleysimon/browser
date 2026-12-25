package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.flow.hinttaps.HintTapsRobot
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

    private val hintTaps = HintTapsRobot(browser)

    @Inject
    lateinit var settings: SettingsStore

    private val page = "https://one.example/"

    private fun awaitHome() = awaitText(str(R.string.app_name))

    private fun openAddress() {
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
    }

    /** Home → More (the `*` key), the production route to the menu. */
    private fun openMore() {
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: only the More menu renders this numbered row.
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
    }

    /** Home → More → Settings (digit 3, so a remembered More selection cannot interfere). */
    private fun openSettings() {
        openMore()
        key(KeyEvent.KEYCODE_3)
        awaitText(str(R.string.settings_title))
    }

    private fun openPage(): WebView {
        history(page, "Alpha", 1_000L)
        awaitHome()
        awaitText("1 Alpha")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(page))
        val webView = browser.activity.liveWebView()
        browser.assertTextDisplayed(page)
        return webView
    }

    // ------------------------------------------------------------------ Home

    @Test
    fun homeMoreHintPushesMoreCarryingTheFocusedUrl() {
        history(page, "Alpha", 1_000L)
        awaitHome()
        awaitText("1 Alpha")

        // `* More` is wired to controller.handleKey(Star), the same call the
        // key makes; the selected row's url rides along for the destructive
        // action to use.
        browser.clickText(str(R.string.hint_more))

        assertTop(Screen.More(HomeFilter.RECENTS, page))
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
    }

    @Test
    fun homeFilterHintCyclesFilterAddressBackHintPopsAndBrowseLinkModeOmitsTheInertOneNineHint() {
        // Home: the focused filter bar's ◀▶ Filter chip runs the same cycle as
        // Left/Right instead of being an inert placeholder.
        history(page, "Alpha", 1_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.waitForIdle()
        hintTaps.clickDisplayedText(str(R.string.hint_filter))
        browser.waitForIdle()
        browser.assertTextDisplayed(str(R.string.home_subtitle_bookmarks), substring = true)

        // Address: after Back releases the field and the suggestions own focus,
        // tapping Back Close runs the same pop as the hardware Back.
        key(KeyEvent.KEYCODE_DPAD_UP)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.address_hint))
        key(KeyEvent.KEYCODE_BACK)
        browser.waitForIdle()
        hintTaps.assertTagDisplayed("hint-Back")
        hintTaps.clickText(str(R.string.hint_close))
        browser.waitForIdle()
        assertTop(Screen.Home)
        awaitHome()

        // Browse link mode: 1-9 remains a hardware key and the on-page badges
        // still explain it, but the bar must not draw a second, inert 1-9 Open
        // chip beside the tappable OK Open.
        hintTaps.clickText(str(R.string.home_filter_recents))
        browser.waitForIdle()
        val webView = openPage()
        key(KeyEvent.KEYCODE_5)
        hintTaps.deliverLinks(webView, JSONArray().put("https://one.example/link"))
        hintTaps.assertNoText("1-9")
    }

    // --------------------------------------------------------------- Address

    @Test
    fun addressGoHintOpensTheTypedAddress() {
        awaitHome()
        openAddress()
        browser.enterTextIntoField("example.com")
        browser.waitForIdle()

        // `OK Go` is the hint for the `activate` closure OK also runs.
        hintTaps.clickText(str(R.string.hint_go))

        assertTop(Screen.Browse("https://example.com"))
    }

    @Test
    fun addressHideKeyboardHintReleasesTheField() {
        awaitHome()
        openAddress()

        // While the field owns the IME the bar offers Hide keyboard. Tapping it
        // releases the field so the next Back pops.
        hintTaps.clickText("Hide keyboard")
        browser.waitForIdle()
        key(KeyEvent.KEYCODE_BACK)

        assertTop(Screen.Home)
        awaitHome()
    }

    @Test
    fun addressOpenHintOpensTheSelectedSuggestion() {
        history("https://news.example/story", "Example news story", 1_000L)
        awaitHome()
        openAddress()
        browser.waitForIdle()
        awaitText("Example news story")

        // Move focus into the list so the bar advertises Open for the selected row.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.waitForIdle()
        hintTaps.assertSelected("Example news story")

        // The visible OK hint must open that selected suggestion, not re-run the
        // typed-text branch (which has nothing typed here).
        hintTaps.clickTag("hint-OK")
        browser.waitForIdle()

        assertTop(Screen.Browse("https://news.example/story"))
    }

    // --------------------------------------------------------------- Browse

    @Test
    fun browseReadHintRunsTheExtractionThroughTheLiveWebView() {
        val webView = openPage()

        // `* Read` is the touch form of the `*` key: it must ask the live
        // WebView for the Readability payload with the result callback.
        hintTaps.clickText(str(R.string.hint_read))
        browser.waitForIdle()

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

        hintTaps.clickText(str(R.string.hint_night))

        // The store settles asynchronously and the screen's effect follows it.
        repeat(100) {
            browser.waitForIdle()
            if (runBlocking { settings.nightMode.first() }) return@repeat
            Thread.sleep(20)
        }
        assertEquals(true, runBlocking { settings.nightMode.first() })

        repeat(100) {
            browser.waitForIdle()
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
        hintTaps.clickText(str(R.string.hint_adjust))

        awaitText("1 ${str(R.string.settings_search_engine)}: Startpage", 5_000)
        assertEquals("STARTPAGE", runBlocking { settings.searchEngine.first() }.name)
    }
}
