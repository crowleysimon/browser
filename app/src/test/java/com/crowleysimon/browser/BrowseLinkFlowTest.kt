package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Link mode over the real activity and the live WebView.
 *
 * Robolectric never executes `evaluateJavascript`, so this test drives the
 * callback production installed (the same seam as [ReaderFlowTest]) with the
 * list of visible links the page's overlay would report. Everything after
 * that is production: the ViewModel's link state, the strip, key routing and
 * the final WebView load.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class BrowseLinkFlowTest : FlowTestBase() {

    private val page = "https://results.example/"
    private val firstLink = "https://www.instagram.com/example/"
    private val secondLink = "https://en.wikipedia.org/wiki/Example"

    /** Home → Recents list → row 1, the production route onto a page. */
    private fun openPage(): WebView {
        history(page, "Results", 1_000L)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(page))
        val webView = composeRule.activity.liveWebView()
        composeRule.onNodeWithText(page).assertIsDisplayed()
        return webView
    }

    private fun deliverLinks(webView: WebView, links: JSONArray) {
        val shadow = shadowOf(webView)
        assertTrue(
            "5 on a page must ask the page to number its links",
            shadow.lastEvaluatedJavascript.contains("data-keypad-link"),
        )
        val callback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull("link mode must install the result callback", callback)
        composeRule.runOnUiThread {
            // evaluateJavascript hands a JS string result back JSON-quoted.
            callback.onReceiveValue(JSONObject.quote(links.toString()))
        }
        composeRule.waitForIdle()
    }

    @Test
    fun aDigitInLinkModeLoadsThatLinksHref() {
        val webView = openPage()

        // The page bar must say the mode exists; the numbered overlay alone
        // would leave a user guessing which key starts it.
        composeRule.onNodeWithText("Links").assertIsDisplayed()

        key(KeyEvent.KEYCODE_5)
        deliverLinks(webView, JSONArray().put(firstLink).put(secondLink))

        // The cursor starts on the first link, and the strip says where it goes.
        composeRule.onNodeWithText(firstLink).assertIsDisplayed()

        // Up/Down move the cursor without leaving the page.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithText(secondLink).assertIsDisplayed()
        assertTop(Screen.Browse(page))

        // The number opens the link it labels: 2 is the second href. Before
        // link mode, 2 saved a bookmark instead and never loaded anything.
        key(KeyEvent.KEYCODE_2)

        assertEquals(
            "pressing 2 in link mode must load the second visible link",
            secondLink,
            shadowOf(webView).lastLoadedUrl,
        )
        assertTop(Screen.Browse(page))
    }

    @Test
    fun noLinksOnThePageLeavesLinkModeAndOKKeepsItsVisibleAction() {
        val webView = openPage()

        key(KeyEvent.KEYCODE_5)
        // The page answers that it has nothing to open. Entering link mode was
        // only a request; the bar must not keep advertising Open/1-9 over a
        // page with no numbered targets.
        deliverLinks(webView, JSONArray())

        composeRule.onNodeWithText(str(R.string.browse_links_empty)).assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.hint_open)).assertCountEquals(0)
        composeRule.onAllNodesWithText("1-9").assertCountEquals(0)
        composeRule.onNodeWithText(str(R.string.hint_address)).assertIsDisplayed()

        // OK still runs the action the bar names: Address, not a link that
        // does not exist.
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Address)
    }

    @Test
    fun heldUpAndDownRepeatWhileMovingLinkCursor() {
        val webView = openPage()
        key(KeyEvent.KEYCODE_5)
        val links = listOf(
            "https://example.com/1",
            "https://example.com/2",
            "https://example.com/3",
        )
        deliverLinks(webView, JSONArray(links))
        composeRule.onNodeWithText(links[0]).assertIsDisplayed()

        // A held Down stream (repeatCount 0, 1) steps twice to the third link.
        held(KeyEvent.KEYCODE_DPAD_DOWN, repeats = 1)
        composeRule.onNodeWithText(links[2]).assertIsDisplayed()

        // A held Up stream (repeatCount 0, 1) steps back to the first link.
        held(KeyEvent.KEYCODE_DPAD_UP, repeats = 1)
        composeRule.onNodeWithText(links[0]).assertIsDisplayed()
    }

    @Test
    fun backExitsLinkModeWithoutLeavingPageAndRestoresPageMoreShortcut() {
        val webView = openPage()
        key(KeyEvent.KEYCODE_5)
        deliverLinks(webView, JSONArray().put(firstLink).put(secondLink))
        composeRule.onNodeWithText(firstLink).assertIsDisplayed()

        // Back exits link mode while keeping the page open.
        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Browse(page))
        composeRule.onNodeWithText(str(R.string.hint_address)).assertIsDisplayed()

        // Shortcut 7 opens PageMore again once out of link mode.
        key(KeyEvent.KEYCODE_7)
        assertTop(Screen.PageMore)
    }
}
