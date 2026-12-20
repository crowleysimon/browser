package com.crowleysimon.browser

import android.net.http.SslCertificate
import android.net.http.SslError
import android.view.KeyEvent
import android.webkit.SslErrorHandler
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.TestRequest
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.ByteArrayInputStream
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end error recovery, SSL/HTTP failure handling, history suppression &
 * retraction, title-to-URL binding, and cross-screen Back unwinding over the
 * real MainActivity, Hilt graph, Room database, and live WebView.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class BrowseErrorHistoryFlowTest : FlowTestBase() {

    private fun pressBack() {
        composeRule.activityRule.scenario.onActivity {
            it.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    private fun openViaAddress(domain: String): WebView {
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_CALL)
        awaitText(str(R.string.address_hint))
        composeRule.onNode(hasSetTextAction()).performTextInput(domain)
        composeRule.waitForIdle()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        val expectedUrl = "https://$domain"
        assertTop(Screen.Browse(expectedUrl))
        val webView = composeRule.activity.liveWebView()
        composeRule.onNodeWithText(expectedUrl).assertIsDisplayed()
        return webView
    }

    private fun historyRows() = runBlocking { database.historyDao().all().first() }

    private fun awaitCondition(what: String, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            if (predicate()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for: $what")
    }

    private fun constructSslErrorHandler(): SslErrorHandler {
        val ctor = SslErrorHandler::class.java.declaredConstructors.first { it.parameterCount == 0 }
        ctor.isAccessible = true
        return ctor.newInstance() as SslErrorHandler
    }

    @Test
    fun failedLoadSuppressesHistoryAndRetryRecoveryRecordsVisitOnHome() {
        val webView = openViaAddress("flaky.example")
        val url = "https://flaky.example"

        // Load fails, then Android still delivers onPageFinished for the error page.
        composeRule.runOnUiThread {
            webView.webViewClient.onReceivedError(webView, TestRequest(url), null)
            webView.webViewClient.onPageFinished(webView, url)
        }
        awaitText(str(R.string.browse_error_retry_hint))
        assertTrue(
            "a failed load's error-page finish must not enter history",
            historyRows().isEmpty(),
        )

        // Retry with OK, then deliver a real title and page finish.
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitGone(str(R.string.browse_error_retry_hint))
        composeRule.runOnUiThread {
            webView.webChromeClient?.onReceivedTitle(webView, "Recovered Page")
            webView.webViewClient.onPageFinished(webView, url)
        }
        awaitCondition("recovered visit recorded") {
            historyRows().any { it.url == url && it.title == "Recovered Page" }
        }

        // Back lands on Home showing the newly recorded visit.
        pressBack()
        assertTop(Screen.Home)
        awaitText("1 Recovered Page")
    }

    @Test
    fun mainFrameHttpErrorShowsErrorPaneWhileSubFrameHttpErrorDoesNot() {
        val webView = openViaAddress("status.example")
        val url = "https://status.example"
        val response503 = WebResourceResponse(
            "text/html",
            "utf-8",
            503,
            "Service Unavailable",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0)),
        )

        // Sub-frame 503 must not replace the page with an error pane.
        composeRule.runOnUiThread {
            webView.webViewClient.onReceivedHttpError(
                webView,
                TestRequest("https://cdn.status.example/widget", mainFrame = false),
                response503,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.browse_error_title), substring = true)
            .assertDoesNotExist()

        // Main-frame 503 shows the error pane with the HTTP status description.
        composeRule.runOnUiThread {
            webView.webViewClient.onReceivedHttpError(
                webView,
                TestRequest(url, mainFrame = true),
                response503,
            )
        }
        composeRule.waitUntilExactlyOneExists(hasText("HTTP 503", substring = true), 5_000)
        composeRule.onNodeWithText(str(R.string.browse_error_retry_hint)).assertIsDisplayed()
    }

    @Test
    fun sslErrorRetractsPrematurelyRecordedVisitWhileKeepingPriorHistory() {
        // Seed an earlier valid visit that must NOT be retracted.
        val earlierUrl = "https://valid.example/"
        history(earlierUrl, "Valid Site", 1_000L)
        awaitText("1 Valid Site")

        val webView = openViaAddress("badcert.example")
        val badUrl = "https://badcert.example"

        // Simulate Android firing onPageFinished before onReceivedSslError.
        composeRule.runOnUiThread {
            webView.webViewClient.onPageFinished(webView, badUrl)
        }
        awaitCondition("initial visit recorded before SSL error") {
            historyRows().any { it.url == badUrl }
        }

        val cert = SslCertificate("CN=badcert.example", "CN=TestCA", Date(0), Date(1_000_000L))
        val sslError = SslError(SslError.SSL_UNTRUSTED, cert, badUrl)
        val handler = constructSslErrorHandler()
        composeRule.runOnUiThread {
            webView.webViewClient.onReceivedSslError(webView, handler, sslError)
        }
        composeRule.waitUntilExactlyOneExists(hasText("SSL error", substring = true), 5_000)

        // The bad-cert visit is retracted, while the earlier valid visit remains.
        awaitCondition("bad-cert visit retracted") {
            historyRows().none { it.url == badUrl }
        }
        assertEquals(listOf(earlierUrl), historyRows().map { it.url })
    }

    @Test
    fun titleFromPreviousPageIsNotAttachedToNextPageVisit() {
        val webView = openViaAddress("first.example")
        val firstUrl = "https://first.example"
        val secondUrl = "https://second.example/next"

        // First page reports its title and finishes.
        composeRule.runOnUiThread {
            webView.loadUrl(firstUrl)
            webView.webChromeClient?.onReceivedTitle(webView, "First Title")
            webView.webViewClient.onPageFinished(webView, firstUrl)
        }
        awaitCondition("first page recorded") {
            historyRows().any { it.url == firstUrl && it.title == "First Title" }
        }

        // In-page navigation finishes on secondUrl BEFORE any title arrives for it.
        composeRule.runOnUiThread {
            webView.loadUrl(secondUrl)
            webView.webViewClient.onPageFinished(webView, secondUrl)
        }
        awaitCondition("second page recorded") {
            historyRows().any { it.url == secondUrl }
        }

        val secondRow = historyRows().first { it.url == secondUrl }
        assertEquals(
            "previous page's title must not be attached to the new page's visit",
            "",
            secondRow.title,
        )
    }

    @Test
    fun bookmarkOpenUnwindsThroughMoreAndDeletionUpdatesHomeBookmarksFilter() {
        val alphaUrl = "https://alpha.example/"
        val betaUrl = "https://beta.example/"
        bookmark(alphaUrl, "Alpha Saved", 2_000L)
        bookmark(betaUrl, "Beta Saved", 1_000L)
        awaitText(str(R.string.app_name))

        // Home -> More -> Bookmarks -> open row 1 (Alpha Saved).
        key(KeyEvent.KEYCODE_STAR)
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_1)
        assertTop(Screen.Bookmarks)
        awaitText("1 Alpha Saved")

        key(KeyEvent.KEYCODE_1)
        assertTop(Screen.Browse(alphaUrl))

        // Back unwinds one screen at a time: Browse -> Bookmarks.
        pressBack()
        assertTop(Screen.Bookmarks)
        awaitText("1 Alpha Saved")

        // Delete Alpha Saved from Bookmarks via `*` and confirm in the dialog.
        // Activity.dispatchKeyEvent does not reach a Compose Dialog window in
        // Robolectric (see DialogKeysFlowTest), so the dialog button is clicked.
        key(KeyEvent.KEYCODE_STAR)
        awaitText(str(R.string.delete_confirm_title))
        composeRule.onNodeWithText(str(R.string.delete_confirm_button)).performClick()
        awaitGone("1 Alpha Saved")
        awaitText("1 Beta Saved")

        // Unwind Bookmarks -> More -> Home.
        pressBack()
        assertTop(Screen.More(HomeFilter.RECENTS))
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        pressBack()
        assertTop(Screen.Home)
        awaitText(str(R.string.app_name))

        // Switch Home filter to Bookmarks: only Beta Saved remains.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText("1 Beta Saved")
        composeRule.onNodeWithText("Alpha Saved", substring = true).assertDoesNotExist()
    }
}
