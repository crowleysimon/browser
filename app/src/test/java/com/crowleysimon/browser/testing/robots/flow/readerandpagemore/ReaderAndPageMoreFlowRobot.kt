package com.crowleysimon.browser.testing.robots.flow.readerandpagemore

import android.webkit.ValueCallback
import android.webkit.WebResourceRequest
import android.webkit.WebView
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot
import org.json.JSONObject
import org.junit.Assert.fail
import org.robolectric.Shadows.shadowOf

/** Live WebView callbacks and Compose settling for Reader/PageMore flows. */
class ReaderAndPageMoreFlowRobot(private val browser: BrowserFlowRobot) {
    fun pressBack() {
        browser.withCompose {
            activityRule.scenario.onActivity {
                it.onBackPressedDispatcher.onBackPressed()
            }
            waitForIdle()
        }
    }

    fun liveWebView(): WebView = browser.activity.liveWebView()

    fun waitForReaderExtraction() {
        browser.withCompose { waitForIdle() }
    }

    fun deliverReaderResult(callback: ValueCallback<String>?, articleJson: String) {
        browser.withCompose {
            runOnUiThread { callback!!.onReceiveValue(JSONObject.quote(articleJson)) }
        }
    }

    fun awaitCondition(what: String, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            browser.withCompose { waitForIdle() }
            if (predicate()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for: $what")
    }

    fun loadUrlAndSettle(webView: WebView, url: String) {
        browser.withCompose {
            runOnUiThread { webView.loadUrl(url) }
            waitForIdle()
        }
    }

    fun settleAfterIgnoredReload() {
        browser.withCompose { waitForIdle() }
    }

    fun receiveTitle(webView: WebView, title: String) {
        browser.withCompose {
            runOnUiThread {
                webView.webChromeClient?.onReceivedTitle(webView, title)
            }
            waitForIdle()
        }
    }

    fun receivePageFinished(webView: WebView, url: String) {
        browser.withCompose {
            runOnUiThread {
                webView.webViewClient.onPageFinished(webView, url)
            }
            waitForIdle()
        }
    }

    fun deliverFeedDiscovery(callback: ValueCallback<String>?, feedsJson: String) {
        browser.withCompose {
            runOnUiThread {
                callback!!.onReceiveValue(JSONObject.quote(feedsJson))
            }
            waitForIdle()
        }
    }

    fun receiveMainFrameError(webView: WebView, request: WebResourceRequest) {
        browser.withCompose {
            runOnUiThread {
                webView.webViewClient.onReceivedError(webView, request, null)
            }
        }
    }

    fun parkErrorPaneMarkers(webView: WebView) {
        browser.withCompose {
            runOnUiThread {
                webView.evaluateJavascript("marker", null)
                webView.loadUrl("https://marker.invalid/")
            }
            waitForIdle()
        }
    }

    fun nextStartedActivity() = shadowOf(browser.activity).nextStartedActivity
}
