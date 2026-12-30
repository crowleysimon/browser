package com.crowleysimon.browser.testing.robots

import android.net.http.SslCertificate
import android.net.http.SslError
import android.view.KeyEvent
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.TestRequest
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.Screen
import java.io.ByteArrayInputStream
import java.util.Date
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.robolectric.Shadows.shadowOf

class BrowseRobot(private val flow: FlowTestBase) {

    fun webView(): WebView = flow.composeRule.activity.liveWebView()

    fun openViaAddress(domain: String): WebView {
        flow.home.awaitShown()
        val expectedUrl = "https://$domain"
        flow.address.enterAddress(domain, expectedDestination = Screen.Browse(expectedUrl))
        val view = webView()
        flow.composeRule.onNodeWithText(expectedUrl).assertIsDisplayed()
        return view
    }

    fun pageEvent(webView: WebView = webView(), block: (WebView) -> Unit) {
        flow.composeRule.runOnUiThread { block(webView) }
        flow.composeRule.waitForIdle()
    }

    fun <T> pageEventResult(webView: WebView = webView(), block: (WebView) -> T): T {
        var result: T? = null
        flow.composeRule.runOnUiThread { result = block(webView) }
        flow.composeRule.waitForIdle()
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    fun awaitLastLoadedUrl(
        expected: String,
        webView: WebView? = null,
        message: String = "the WebView never loaded $expected",
    ) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            flow.composeRule.waitForIdle()
            val current = webView ?: runCatching { flow.composeRule.activity.liveWebView() }.getOrNull()
            if (current != null && shadowOf(current).lastLoadedUrl == expected) return
            Thread.sleep(20)
        }
        val finalView = webView ?: flow.composeRule.activity.liveWebView()
        assertEquals(message, expected, shadowOf(finalView).lastLoadedUrl)
    }

    fun awaitEvaluatedJs(webView: WebView, expected: String) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            flow.composeRule.waitForIdle()
            if (shadowOf(webView).lastEvaluatedJavascript == expected) return
            Thread.sleep(20)
        }
        assertEquals(
            "the WebView was never asked to evaluate the expected script",
            expected,
            shadowOf(webView).lastEvaluatedJavascript,
        )
    }

    fun awaitAppliedZoom(expected: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            flow.composeRule.waitForIdle()
            if (webView().settings.textZoom == expected) return
            Thread.sleep(20)
        }
        assertEquals(
            "the page never adopted zoom $expected",
            expected,
            webView().settings.textZoom,
        )
    }

    fun requestReaderExtraction(webView: WebView = webView()): ValueCallback<String> {
        flow.key(KeyEvent.KEYCODE_STAR)
        flow.composeRule.waitForIdle()
        val shadow = shadowOf(webView)
        assertTrue(
            "pressing * on a page must evaluate the Readability payload",
            shadow.lastEvaluatedJavascript.contains("Readability"),
        )
        val callback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull("the extraction call must install its result callback", callback)
        return callback!!
    }

    fun deliverJsResult(callback: ValueCallback<String>, raw: String) {
        flow.composeRule.runOnUiThread { callback.onReceiveValue(raw) }
        flow.composeRule.waitForIdle()
    }

    fun awaitReaderLoad(webView: WebView = webView()) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            flow.composeRule.waitForIdle()
            if (shadowOf(webView).lastLoadDataWithBaseURL != null) return
            Thread.sleep(20)
        }
        fail("the reader template was never loaded into the WebView")
    }

    fun enterReader(articleJson: String, webView: WebView = webView()) {
        val callback = requestReaderExtraction(webView)
        deliverJsResult(callback, JSONObject.quote(articleJson))
        awaitReaderLoad(webView)
    }

    fun deliverLinks(webView: WebView, links: JSONArray) {
        val shadow = shadowOf(webView)
        assertTrue(
            "5 on a page must evaluate the link-collection script",
            shadow.lastEvaluatedJavascript.contains("data-keypad-link"),
        )
        val callback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull("link mode must install a result callback", callback)
        deliverJsResult(callback!!, JSONObject.quote(links.toString()))
    }

    fun deliverLinks(webView: WebView, vararg hrefs: String) {
        val array = JSONArray()
        hrefs.forEach { array.put(it) }
        deliverLinks(webView, array)
    }

    fun deliverFeeds(webView: WebView, feedsJson: String) {
        val callback = shadowOf(webView).lastEvaluatedJavascriptCallback
        assertNotNull("page finish must evaluate FeedDiscovery", callback)
        deliverJsResult(callback!!, JSONObject.quote(feedsJson))
    }

    fun deliverLoadError(url: String, mainFrame: Boolean = true, webView: WebView = webView()) {
        pageEvent(webView) {
            it.webViewClient.onReceivedError(it, TestRequest(url, mainFrame), null)
        }
    }

    fun deliverHttpError(
        url: String,
        statusCode: Int,
        reason: String,
        mainFrame: Boolean = true,
        webView: WebView = webView(),
    ) {
        val response = WebResourceResponse(
            "text/html",
            "utf-8",
            statusCode,
            reason,
            emptyMap(),
            ByteArrayInputStream(ByteArray(0)),
        )
        pageEvent(webView) {
            it.webViewClient.onReceivedHttpError(it, TestRequest(url, mainFrame), response)
        }
    }

    fun deliverSslError(url: String, webView: WebView = webView()) {
        val cert = SslCertificate("CN=test", "CN=TestCA", Date(0), Date(1_000_000L))
        val sslError = SslError(SslError.SSL_UNTRUSTED, cert, url)
        val ctor = SslErrorHandler::class.java.declaredConstructors.first { it.parameterCount == 0 }
        ctor.isAccessible = true
        val handler = ctor.newInstance() as SslErrorHandler
        pageEvent(webView) {
            it.webViewClient.onReceivedSslError(it, handler, sslError)
        }
    }

    fun requestShouldOverrideUrl(url: String, webView: WebView = webView()): Boolean =
        pageEventResult(webView) {
            it.webViewClient.shouldOverrideUrlLoading(it, TestRequest(url))
        }

    fun interceptRequest(
        url: String,
        mainFrame: Boolean = false,
        webView: WebView = webView(),
    ): WebResourceResponse? = pageEventResult(webView) {
        it.webViewClient.shouldInterceptRequest(it, TestRequest(url, mainFrame))
    }

    fun openPageMore() {
        flow.key(KeyEvent.KEYCODE_7)
        flow.assertTop(Screen.PageMore)
        flow.awaitText(flow.str(R.string.page_more_title))
    }
}
