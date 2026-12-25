package com.crowleysimon.browser.testing.robots.flow.browsedpad

import android.webkit.WebView
import com.crowleysimon.browser.testing.assertConsumed
import com.crowleysimon.browser.testing.dispatchKeyDown
import com.crowleysimon.browser.testing.dispatchKeyUp
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Browse D-pad operations that are specific to the live WebView flow. */
class BrowseDpadRobot(private val browser: BrowserFlowRobot) {
    fun liveWebView(): WebView = browser.activity.liveWebView()

    fun assertStatusStripDisplayed(url: String) = browser.assertTextDisplayed(url)

    fun assertStatusStripHidden(url: String) = browser.assertTextDoesNotExist(url)

    fun setViewport(webView: WebView, right: Int, bottom: Int) {
        browser.runOnUiThread {
            webView.setRight(right)
            webView.setBottom(bottom)
        }
    }

    /**
     * [com.crowleysimon.browser.testing.FlowTestBase.held] with a consumption
     * assertion on every event, the same DOWN(0), DOWN(1), …, UP(last) stream.
     * Locally built rather than folded into the base: only Browse needs the
     * per-repeat answer, and the base's shape stays the family's canonical one.
     */
    fun heldConsumed(keyCode: Int, repeats: Int) {
        for (repeat in 0..repeats) {
            var consumed = false
            browser.runOnUiThread {
                consumed = browser.activity.dispatchKeyDown(keyCode, repeat)
            }
            browser.waitForIdle()
            assertConsumed(consumed, "repeat $repeat of a held key $keyCode")
        }
        browser.runOnUiThread {
            browser.activity.dispatchKeyUp(keyCode, repeats)
        }
        browser.waitForIdle()
    }
}
