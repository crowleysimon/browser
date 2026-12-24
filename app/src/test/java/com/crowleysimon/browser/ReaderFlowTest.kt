package com.crowleysimon.browser

import android.net.Uri
import android.view.KeyEvent
import android.webkit.ValueCallback
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.browser.reader.ReaderDocument
import com.crowleysimon.browser.reader.ReaderEngine
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.TestRequest
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Reader mode over the real activity and the real `WebView`.
 *
 * Harness limit, re-verified 2026-10-02: Robolectric's `ShadowWebView` never
 * executes `evaluateJavascript`, so Readability itself cannot run here. What
 * the shadow *does* expose is the callback production installed —
 * `getLastEvaluatedJavascriptCallback()` — and that is what these tests drive:
 * `*` must first ask the live WebView to run the real extraction payload, and
 * feeding the callback a Readability-shaped answer runs the production
 * callback, parser, ViewModel, and reader template. The extraction JS itself
 * stays device-owned (`docs/device-checklist.md` §Reader mode).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ReaderFlowTest : FlowTestBase() {

    private val page = "https://one.example/"

    private val articleJson: String = JSONObject()
        .put("title", "A readable article")
        .put("byline", "A. Writer")
        .put("content", "<p>Body paragraph</p>")
        .put("textContent", "x".repeat(ReaderEngine.MIN_TEXT_LENGTH + 50))
        .toString()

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

    /**
     * Presses `*` and returns the callback production attached to the live
     * WebView, asserting the extraction payload was really evaluated first.
     */
    private fun starRunsExtraction(webView: WebView): ValueCallback<String> {
        key(KeyEvent.KEYCODE_STAR)
        composeRule.waitForIdle()
        val shadow = shadowOf(webView)
        assertTrue(
            "pressing * on a page must evaluate the Readability payload",
            shadow.lastEvaluatedJavascript.contains("Readability"),
        )
        val callback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull("the extraction call must install its result callback", callback)
        return callback
    }

    /** Delivers a JS string result through the production callback. */
    private fun deliver(
        callback: ValueCallback<String>,
        raw: String,
    ) {
        composeRule.runOnUiThread { callback.onReceiveValue(raw) }
        composeRule.waitForIdle()
    }

    private fun awaitReaderLoad(webView: WebView) {
        repeat(100) {
            composeRule.waitForIdle()
            if (shadowOf(webView).lastLoadDataWithBaseURL != null) return
            Thread.sleep(20)
        }
        fail("the reader template was never loaded into the WebView")
    }

    private fun pageEvent(webView: WebView, block: (WebView) -> Unit) {
        composeRule.runOnUiThread { block(webView) }
        composeRule.waitForIdle()
    }

    private fun awaitLastLoadedUrl(webView: WebView, expected: String) {
        repeat(100) {
            composeRule.waitForIdle()
            if (shadowOf(webView).lastLoadedUrl == expected) return
            Thread.sleep(20)
        }
        assertEquals(
            "the web page was never reloaded after leaving the reader",
            expected,
            shadowOf(webView).lastLoadedUrl,
        )
    }

    // ------------------------------------------------------------------ enter

    @Test
    fun starExtractsAnArticleAndRendersItInTheReader() {
        val webView = openPage()
        val callback = starRunsExtraction(webView)

        // Readability's answer arrives as a JSON-quoted string, which is what
        // `evaluateJavascript` hands its callback.
        deliver(callback, JSONObject.quote(articleJson))

        awaitReaderLoad(webView)
        val loaded = shadowOf(webView).lastLoadDataWithBaseURL
        assertEquals(
            "Reader must use its explicit local origin, not source-page privileges",
            "https://reader.local/",
            loaded.baseUrl,
        )
        assertTrue(
            "the extracted title must be in the rendered reader document",
            loaded.data.contains("A readable article"),
        )
        assertTrue(
            "the extracted body must be in the rendered reader document",
            loaded.data.contains("Body paragraph"),
        )
        assertTrue("the byline must be rendered too", loaded.data.contains("A. Writer"))
        assertTrue("Reader contains a restrictive CSP", loaded.data.contains("script-src 'none'"))
        assertFalse("Reader JavaScript must be disabled", webView.settings.javaScriptEnabled)

        key(KeyEvent.KEYCODE_STAR)
        awaitLastLoadedUrl(webView, page)
        assertTrue("Normal browsing restores JavaScript", webView.settings.javaScriptEnabled)
    }

    @Test
    fun readerBlocksSubresourcesWithoutBlockingAnOutgoingPage() {
        val webView = openPage()
        deliver(starRunsExtraction(webView), JSONObject.quote(articleJson))
        awaitReaderLoad(webView)
        pageEvent(webView) { it.loadUrl(ReaderDocument.BASE_URL) }

        fun request(url: String, mainFrame: Boolean = false) = object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(url)
            override fun isForMainFrame(): Boolean = mainFrame
            override fun isRedirect(): Boolean = false
            override fun hasGesture(): Boolean = false
            override fun getMethod(): String = "GET"
            override fun getRequestHeaders(): Map<String, String> = emptyMap()
        }

        pageEvent(webView) {
            assertEquals(
                403,
                it.webViewClient.shouldInterceptRequest(it, request("https://one.example/tracker.png"))?.statusCode,
            )
            assertEquals(
                403,
                it.webViewClient.shouldInterceptRequest(it, request("data:text/html,forbidden"))?.statusCode,
            )
            assertNull(it.webViewClient.shouldInterceptRequest(it, request(ReaderDocument.BASE_URL)))
            assertNull(
                "normal anchor navigation must remain available from Reader",
                it.webViewClient.shouldInterceptRequest(it, request(page, mainFrame = true)),
            )
        }
    }

    @Test
    fun starAgainLeavesTheReaderAndReloadsTheWebPage() {
        val webView = openPage()
        val callback = starRunsExtraction(webView)
        deliver(callback, JSONObject.quote(articleJson))
        awaitReaderLoad(webView)

        // The shadow reports only the LAST loaded URL, and the reader entry
        // left it on the page; park a marker through the live WebView so the
        // exit reload is distinguishable from the entry load.
        pageEvent(webView) { it.loadUrl("https://marker.invalid/") }

        key(KeyEvent.KEYCODE_STAR)

        awaitLastLoadedUrl(webView, page)
    }

    // -------------------------------------------------------------- no article

    @Test
    fun anExtractionWithNoArticleKeepsThePageAndSaysSo() {
        val webView = openPage()
        val callback = starRunsExtraction(webView)

        // The production extraction snippet answers the string "null" when
        // Readability finds no article.
        deliver(callback, "null")

        awaitText(str(R.string.browse_reader_no_article))
        assertNull(
            "a failed extraction must not load a reader document",
            shadowOf(webView).lastLoadDataWithBaseURL,
        )

        // Still in WEB mode: the next `*` must run extraction again rather
        // than leaving a reader that was never entered. A marker script makes
        // the two outcomes distinguishable.
        pageEvent(webView) { it.evaluateJavascript("marker", null) }
        assertEquals("marker", shadowOf(webView).lastEvaluatedJavascript)

        key(KeyEvent.KEYCODE_STAR)
        composeRule.waitForIdle()

        assertTrue(
            "a failed extraction must not have switched the screen to reader mode",
            shadowOf(webView).lastEvaluatedJavascript.contains("Readability"),
        )
    }

    // ------------------------------------------- transient status is page-scoped

    /**
     * The probe path: Reader refuses on the results page, a numbered link
     * opens a new page on the same WebView (in-page navigation never calls
     * `start()`), Reader then succeeds — and the transient "no readable
     * article" message from the results page must not survive.
     */
    @Test
    fun noArticleMessageIsGoneAfterOpeningALinkAndEnteringReader() {
        val webView = openPage()
        val articleUrl = "https://en.wikipedia.org/wiki/Example"

        // Refuse on the results page: the transient message appears...
        deliver(starRunsExtraction(webView), "null")
        awaitText(str(R.string.browse_reader_no_article))

        // ...then a numbered link opens a new page on the same WebView.
        key(KeyEvent.KEYCODE_5)
        val shadow = shadowOf(webView)
        assertTrue(
            "5 on a page must ask the page to number its links",
            shadow.lastEvaluatedJavascript.contains("data-keypad-link"),
        )
        val linkCallback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull("link mode must install the result callback", linkCallback)
        composeRule.runOnUiThread {
            linkCallback!!.onReceiveValue(JSONObject.quote(JSONArray().put(articleUrl).toString()))
        }
        composeRule.waitForIdle()

        key(KeyEvent.KEYCODE_1)
        assertEquals(articleUrl, shadowOf(webView).lastLoadedUrl)
        // The real WebView reports the new page finishing.
        pageEvent(webView) { it.webViewClient.onPageFinished(it, articleUrl) }

        // Enter Reader on the new page; the stale refusal must not survive.
        deliver(starRunsExtraction(webView), JSONObject.quote(articleJson))
        awaitReaderLoad(webView)

        awaitGone(str(R.string.browse_reader_no_article))
    }

    // ------------------------------------------------------- no double history

    @Test
    fun readerOwnStartAndRepeatedFinishPreserveReaderAndJavaScriptOff() {
        val webView = openPage()
        deliver(starRunsExtraction(webView), JSONObject.quote(articleJson))
        awaitReaderLoad(webView)

        pageEvent(webView) {
            it.webViewClient.onPageStarted(it, ReaderDocument.BASE_URL, null)
            assertFalse(it.settings.javaScriptEnabled)
            it.webViewClient.onPageFinished(it, ReaderDocument.BASE_URL)
            it.webViewClient.onPageFinished(it, ReaderDocument.BASE_URL)
            assertFalse(it.settings.javaScriptEnabled)
        }

        assertTop(Screen.Browse(page))
        composeRule.onAllNodes(hasTestTag("hint-*") and hasText("Web")).get(0).assertIsDisplayed()
        assertNull(runBlocking { database.historyDao().all().first().firstOrNull { it.url == ReaderDocument.BASE_URL } })
        composeRule.onAllNodesWithText(ReaderDocument.BASE_URL).assertCountEquals(0)

        // Only an explicit user exit moves back to the source and restores JavaScript.
        key(KeyEvent.KEYCODE_STAR)
        awaitLastLoadedUrl(webView, page)
        assertTrue(webView.settings.javaScriptEnabled)
    }

    @Test
    fun refusedNewDestinationRejectsAnOldViewsExtractionBeforeAndAfterATabSwitch() {
        val oldWebView = openPage()
        val callback = starRunsExtraction(oldWebView)
        val refused = "http://insecure.example/destination"

        pageEvent(oldWebView) {
            assertTrue(it.webViewClient.shouldOverrideUrlLoading(it, TestRequest(refused)))
            // Deliberately no onPageStarted: this is the signposted-link race.
        }
        assertTop(Screen.Browse(page))
        deliver(callback, JSONObject.quote(articleJson))
        assertNull(shadowOf(oldWebView).lastLoadDataWithBaseURL)

        key(KeyEvent.KEYCODE_9)
        awaitText(str(R.string.address_hint))
        composeRule.onNode(hasSetTextAction()).performTextInput("two.example")
        composeRule.waitForIdle()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://two.example"))
        val currentWebView = composeRule.activity.liveWebView()

        deliver(callback, JSONObject.quote(articleJson))
        assertNull(shadowOf(oldWebView).lastLoadDataWithBaseURL)
        assertNull(shadowOf(currentWebView).lastLoadDataWithBaseURL)
        assertNull(runBlocking { database.historyDao().all().first().firstOrNull { it.url == refused } })
    }

    @Test
    fun errorBeforeStartRejectsAnAlreadyStagedExtraction() {
        val webView = openPage()
        val callback = starRunsExtraction(webView)
        pageEvent(webView) {
            it.webViewClient.onReceivedError(it, TestRequest(page), null)
        }

        deliver(callback, JSONObject.quote(articleJson))

        assertNull(shadowOf(webView).lastLoadDataWithBaseURL)
        composeRule.onNodeWithText(str(R.string.browse_error_title), substring = true).assertIsDisplayed()
        assertTop(Screen.Browse(page))
    }

    @Test
    fun aReaderPageFinishDoesNotReRecordTheVisit() {
        val webView = openPage()
        val callback = starRunsExtraction(webView)
        deliver(callback, JSONObject.quote(articleJson))
        awaitReaderLoad(webView)

        val before = runBlocking { database.historyDao().all().first() }
        assertEquals(1, before.size)
        assertEquals(1_000L, before.single().visitedAt)

        // The reader document's own load finishes. This arrives through the
        // real installed client, exactly as the WebView would deliver it; in
        // reader mode it must not touch the table (spec §7). The timestamp is
        // the observable: an unguarded re-record upserts the same row with a
        // fresh `clock.millis()`.
        pageEvent(webView) { it.webViewClient.onPageFinished(it, page) }

        val after = runBlocking { database.historyDao().all().first() }
        assertEquals("the reader load must not add or rewrite a visit", 1, after.size)
        assertEquals(
            "the visit's timestamp must be untouched by the reader load",
            1_000L,
            after.single().visitedAt,
        )
    }
}
