package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.assertConsumed
import com.crowleysimon.browser.testing.dispatchKeyDown
import com.crowleysimon.browser.testing.dispatchKeyUp
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.web.PageScroll
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Browse's D-pad contract over the real activity: up/down scroll the page and
 * left/right walk its history, and all four keys are consumed by the screen's
 * handler rather than falling through to the (focused) WebView or the platform.
 *
 * The keys never reach the Compose focus system: `MainActivity.dispatchKeyEvent`
 * routes Browse's D-pad to the handler `BrowseScreen` registers on the
 * `AppController` precisely because a focused WebView would eat them. That
 * makes consumption itself the routing proof — `MainActivity` only returns
 * `true` when the handler claims the key. The step is asserted against the
 * WebView's `scrollY` with a simulated viewport; the scroll's feel stays on
 * `docs/device-checklist.md`.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class BrowseDpadFlowTest : FlowTestBase() {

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

    // ----------------------------------------------------------- page scroll

    @Test
    fun upAndDownOnThePageAreConsumedByTheScreensScrollHandler() {
        openPage()

        // The handler's Up/Down branches return true after asking the WebView
        // to move; without them the event falls through to the platform and
        // this is false. `assertConsumed` is the key half of the row: the page
        // must never scroll the platform's focus ring instead.
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_DOWN), "Down on Browse")
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_UP), "Up on Browse")

        // A consumed scroll is not a navigation.
        assertTop(Screen.Browse(page))
        assertEquals(2, stackSize())
    }

    @Test
    fun downAndUpMoveAQuarterOfTheVisiblePage() {
        val webView = openPage()
        // Robolectric's AndroidView host does not lay the WebView out; give it
        // a viewport so the production height-based step has a value.
        composeRule.runOnUiThread {
            webView.setRight(360)
            webView.setBottom(500)
        }
        val step = PageScroll.distance(webView.height)
        assertEquals(0, webView.scrollY)

        key(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Down must move one quarter page", step, webView.scrollY)

        key(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("Up must return to the top", 0, webView.scrollY)
    }

    @Test
    fun theStatusStripHidesOnScrollDownAndReturnsOnScrollUp() {
        openPage()
        composeRule.onNodeWithText(page).assertIsDisplayed()

        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithText(page).assertDoesNotExist()

        key(KeyEvent.KEYCODE_DPAD_UP)
        composeRule.onNodeWithText(page).assertIsDisplayed()
    }

    @Test
    fun everyRepeatOfAHeldScrollKeyStaysConsumed() {
        openPage()

        // A real hold: DOWN(0), DOWN(1), DOWN(2), then UP(2) — one event per
        // frame, no UP between repeats (`FlowTestBase.held`'s shape). Every
        // repeat must be claimed by the screen's handler; one that only
        // accepted the initial press would leak the rest to the platform.
        heldConsumed(KeyEvent.KEYCODE_DPAD_DOWN, repeats = 2)

        assertTop(Screen.Browse(page))
        assertEquals(2, stackSize())
    }

    /**
     * [FlowTestBase.held] with a consumption assertion on every event, the
     * same DOWN(0), DOWN(1), …, UP(last) stream. Locally built rather than
     * folded into the base: only Browse needs the per-repeat answer, and the
     * base's shape stays the family's single canonical one.
     */
    private fun heldConsumed(keyCode: Int, repeats: Int) {
        for (repeat in 0..repeats) {
            var consumed = false
            composeRule.runOnUiThread {
                consumed = composeRule.activity.dispatchKeyDown(keyCode, repeat)
            }
            composeRule.waitForIdle()
            assertConsumed(consumed, "repeat $repeat of a held key $keyCode")
        }
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyUp(keyCode, repeats)
        }
        composeRule.waitForIdle()
    }

    // -------------------------------------------------------- history nav

    @Test
    fun leftGoesBackOnlyWhenThereIsHistoryAndIsConsumed() {
        val webView = openPage()

        // Nothing loaded before the page, so there is nowhere to go back to:
        // the key is still consumed (the screen handles D-pad) but must not
        // call `goBack` on a WebView with no back entry.
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_LEFT), "Left with no history")
        assertEquals(
            "Left must not call goBack when the WebView cannot go back",
            0,
            shadowOf(webView).goBackInvocations,
        )

        // Robolectric's own shadow history models a WebView that has a back
        // entry; the production branch reads the same `canGoBack()`.
        shadowOf(webView).pushEntryToHistory("https://zero.example/")
        shadowOf(webView).pushEntryToHistory(page)

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_LEFT), "Left with history")
        assertEquals(
            "Left on a page with history must call goBack exactly once",
            1,
            shadowOf(webView).goBackInvocations,
        )
        assertTop(Screen.Browse(page))
    }

    @Test
    fun backWalksPageHistoryBeforeLeavingBrowse() {
        val webView = openPage()

        // Following a result makes the page itself two entries: the results
        // page followed by the result. Back is a browser's Back, so it must
        // walk that page history instead of discarding the Browse screen.
        shadowOf(webView).pushEntryToHistory("https://results.example/")
        shadowOf(webView).pushEntryToHistory(page)

        key(KeyEvent.KEYCODE_BACK)

        assertEquals(
            "Back with page history must call goBack exactly once",
            1,
            shadowOf(webView).goBackInvocations,
        )
        assertTop(Screen.Browse(page))
        assertEquals("Back inside page history must not pop Browse", 2, stackSize())

        // Only with no page history left does the same key leave Browse.
        key(KeyEvent.KEYCODE_BACK)

        assertEquals(
            "Back at the start of page history must not call goBack",
            1,
            shadowOf(webView).goBackInvocations,
        )
        awaitText(str(R.string.app_name))
        assertTop(Screen.Home)
        assertEquals(1, stackSize())
    }

    @Test
    fun rightGoesForwardOnlyWhenThereIsForwardHistoryAndIsConsumed() {
        val webView = openPage()

        // Nothing loaded before this page: no forward entry exists.
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_RIGHT), "Right with no forward history")
        assertEquals(
            "Right must not call goForward when the WebView has no forward entry",
            0,
            shadowOf(webView).goForwardInvocations,
        )

        // Give the shadow a two-entry history and walk back through the real
        // Left path, which is what leaves a forward entry behind.
        shadowOf(webView).pushEntryToHistory("https://one.example/")
        shadowOf(webView).pushEntryToHistory("https://two.example/")
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_LEFT), "Left into the history")
        assertEquals(
            "the setup Back must have run the real Left path once",
            1,
            shadowOf(webView).goBackInvocations,
        )

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_DPAD_RIGHT), "Right with forward history")
        assertEquals(
            "Right on a page with forward history must call goForward exactly once",
            1,
            shadowOf(webView).goForwardInvocations,
        )
        assertTop(Screen.Browse(page))
    }
}
