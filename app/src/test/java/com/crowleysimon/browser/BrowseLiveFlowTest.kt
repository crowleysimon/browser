package com.crowleysimon.browser

import android.graphics.Color
import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import com.crowleysimon.browser.net.HttpDefaults
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.screens.browse.BrowseViewModel
import com.crowleysimon.browser.web.PageCss
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The WebView the Browse screen really put on screen, observed through the
 * calls production made on it: the night stylesheet injected by
 * `evaluateJavascript`, the zoom floor applied through the store, and the
 * User-Agent the configured view actually carries.
 *
 * The injections are read from `ShadowWebView.getLastEvaluatedJavascript()` —
 * the same hook the WebView's own JS bridge would run. What the stylesheet
 * looks like once a page applied it is device-visible only
 * (`docs/device-checklist.md` §Night mode).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class BrowseLiveFlowTest : FlowTestBase() {

    @Inject
    lateinit var settings: SettingsStore

    private val page = "https://one.example/"

    /** Home → Recents list → row 1, the production route onto a page. */
    private fun openPage(): WebView {
        history(page, "Alpha", 1_000L)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(page))
        val webView = composeRule.activity.liveWebView()
        composeRule.onNodeWithText(page).assertIsDisplayed()
        return webView
    }

    private fun storeZoom() = runBlocking { settings.textZoomPercent.first() }
    private fun storeNight() = runBlocking { settings.nightMode.first() }

    /**
     * Waits for the live WebView's last `evaluateJavascript` payload to settle
     * on [expected]. The injection runs in a `LaunchedEffect` after the store
     * emits, so polling from the test thread (pumping the looper between
     * reads) is the deterministic version of "the effect has run".
     */
    private fun awaitEvaluatedJs(webView: WebView, expected: String) {
        repeat(100) {
            composeRule.waitForIdle()
            if (shadowOf(webView).lastEvaluatedJavascript == expected) return
            Thread.sleep(20)
        }
        assertEquals(
            "the WebView was never asked to evaluate the expected script",
            expected,
            shadowOf(webView).lastEvaluatedJavascript,
        )
    }

    /** See `BrowseFlowTest.awaitPersisted` — same test-thread polling shape. */
    private fun <T> awaitPersisted(read: () -> T, expected: T) {
        repeat(100) {
            composeRule.waitForIdle()
            if (read() == expected) return
            Thread.sleep(20)
        }
        assertEquals("the write never reached the real store", expected, read())
    }

    @Test
    fun aSecondAddressNavigationLoadsTheNewUrlInTheOpenWebView() {
        val webView = openPage()

        // Call over the open page, type a different URL, Go — exactly the
        // device sequence that left the old page on screen (2026-10-03).
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.hint_go))
        composeRule.onNode(hasSetTextAction()).performTextReplacement("https://two.example/")
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://two.example/"))
        // Pushing Address disposes the Browse composition, so Go recreates it:
        // retry while the new WebView attaches before reading it.
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            val current = runCatching { composeRule.activity.liveWebView() }.getOrNull()
            if (current != null && shadowOf(current).lastLoadedUrl == "https://two.example/") return
            Thread.sleep(20)
        }
        val current = composeRule.activity.liveWebView()
        assertEquals(
            "the live WebView must load the URL the address bar produced",
            "https://two.example/",
            shadowOf(current).lastLoadedUrl,
        )
    }

    // ------------------------------------------------------------- night CSS

    @Test
    fun theNightStylesheetIsInjectedIntoTheLiveWebViewAndRemovedAgain() {
        val webView = openPage()
        // At entry with night off the screen has already applied the removal
        // payload: `injectJs("")` is how the style element is deleted.
        awaitEvaluatedJs(webView, PageCss.injectJs(""))

        key(KeyEvent.KEYCODE_POUND)

        // The page's colours come from this call, so its payload is the whole
        // visible half of night mode on a normal page.
        awaitEvaluatedJs(webView, PageCss.injectJs(PageCss.nightOverrideCss()))
        assertTrue("and the toggle persisted", storeNight())

        key(KeyEvent.KEYCODE_POUND)

        awaitEvaluatedJs(webView, PageCss.injectJs(""))
        assertEquals(false, storeNight())
    }

    @Test
    fun nightModeDarkensTheCanvasBehindThePageAndLeavingNightRestoresIt() {
        val webView = openPage()
        composeRule.waitUntil(5_000) { shadowOf(webView).backgroundColor == Color.WHITE }

        key(KeyEvent.KEYCODE_POUND)
        awaitEvaluatedJs(webView, PageCss.injectJs(PageCss.nightOverrideCss()))
        composeRule.waitUntil(5_000) { shadowOf(webView).backgroundColor == 0xFF101418.toInt() }

        key(KeyEvent.KEYCODE_POUND)
        awaitEvaluatedJs(webView, PageCss.injectJs(""))
        composeRule.waitUntil(5_000) { shadowOf(webView).backgroundColor == Color.WHITE }
    }

    @Test
    fun theNightStylesheetIsReappliedAsThePageAdvances() {
        val webView = openPage()
        key(KeyEvent.KEYCODE_POUND)
        awaitEvaluatedJs(webView, PageCss.injectJs(PageCss.nightOverrideCss()))

        // `*` asks the WebView to run Readability, which replaces the last
        // evaluated script. This is production traffic, not a test hook.
        key(KeyEvent.KEYCODE_STAR)
        composeRule.waitForIdle()
        assertTrue(
            "the reader extraction payload must be the last script evaluated",
            shadowOf(webView).lastEvaluatedJavascript.contains("Readability"),
        )

        // The next page load reports progress; the night style must be
        // re-applied because a fresh document dropped the style element.
        pageEvent(webView) { it.webChromeClient?.onProgressChanged(it, 44) }

        awaitEvaluatedJs(webView, PageCss.injectJs(PageCss.nightOverrideCss()))
    }

    private fun pageEvent(webView: WebView, block: (WebView) -> Unit) {
        composeRule.runOnUiThread { block(webView) }
        composeRule.waitForIdle()
    }

    // ------------------------------------------------------------ zoom floor

    @Test
    fun theZoomStopsAtTheMinimumOnTheLivePage() {
        // One step above the floor: 55 - 10 must land on 50, and a second
        // step must stay there. The live view is asserted separately from the
        // store because the store clamps too — the store alone cannot prove
        // the ViewModel clamped before the value reached the page.
        runBlocking { settings.setTextZoomPercent(55) }
        val webView = openPage()
        assertEquals(55, webView.settings.textZoom)

        key(KeyEvent.KEYCODE_1)

        awaitPersisted(::storeZoom, BrowseViewModel.MIN_ZOOM)
        assertEquals(
            "the page must render at the floor, not below it",
            BrowseViewModel.MIN_ZOOM,
            webView.settings.textZoom,
        )

        key(KeyEvent.KEYCODE_1)
        composeRule.waitForIdle()

        assertEquals(
            "a second step below the floor must not move the page",
            BrowseViewModel.MIN_ZOOM,
            webView.settings.textZoom,
        )
        assertEquals(BrowseViewModel.MIN_ZOOM, storeZoom())
    }

    // ---------------------------------------------------------------- UA

    @Test
    fun theLiveWebViewIdentifiesAsTheAppsUserAgent() {
        val webView = openPage()

        // One app, one identity: the same mobile UA the blocklist updater sends
        // over OkHttp must be what this WebView announces to every page.
        assertEquals(
            "the live WebView must carry the shared User-Agent",
            HttpDefaults.userAgent(composeRule.activity),
            webView.settings.userAgentString,
        )
    }
}
