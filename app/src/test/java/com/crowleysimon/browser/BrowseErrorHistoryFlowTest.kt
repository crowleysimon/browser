package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private fun openViaAddress(domain: String): WebView = browse.openViaAddress(domain)

    private fun historyRows() = runBlocking { database.historyDao().all().first() }

    @Test
    fun failedLoadSuppressesHistoryAndRetryRecoveryRecordsVisitOnHome() {
        val webView = openViaAddress("flaky.example")
        val url = "https://flaky.example"

        // Load fails, then Android still delivers onPageFinished for the error page.
        browse.deliverLoadError(url, webView = webView)
        browse.pageEvent(webView) { it.webViewClient.onPageFinished(it, url) }
        awaitText(str(R.string.browse_error_retry_hint))
        assertTrue(
            "a failed load's error-page finish must not enter history",
            historyRows().isEmpty(),
        )

        // Retry with OK, then deliver a real title and page finish.
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitGone(str(R.string.browse_error_retry_hint))
        browse.pageEvent(webView) {
            it.webChromeClient?.onReceivedTitle(it, "Recovered Page")
            it.webViewClient.onPageFinished(it, url)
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

        // Sub-frame 503 must not replace the page with an error pane.
        browse.deliverHttpError(
            "https://cdn.status.example/widget",
            503,
            "Service Unavailable",
            mainFrame = false,
            webView = webView,
        )
        composeRule.onNodeWithText(str(R.string.browse_error_title), substring = true)
            .assertDoesNotExist()

        // Main-frame 503 shows the error pane with the HTTP status description.
        browse.deliverHttpError(url, 503, "Service Unavailable", mainFrame = true, webView = webView)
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
        browse.pageEvent(webView) { it.webViewClient.onPageFinished(it, badUrl) }
        awaitCondition("initial visit recorded before SSL error") {
            historyRows().any { it.url == badUrl }
        }

        browse.deliverSslError(badUrl, webView)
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
        browse.pageEvent(webView) {
            it.loadUrl(firstUrl)
            it.webChromeClient?.onReceivedTitle(it, "First Title")
            it.webViewClient.onPageFinished(it, firstUrl)
        }
        awaitCondition("first page recorded") {
            historyRows().any { it.url == firstUrl && it.title == "First Title" }
        }

        // In-page navigation finishes on secondUrl BEFORE any title arrives for it.
        browse.pageEvent(webView) {
            it.loadUrl(secondUrl)
            it.webViewClient.onPageFinished(it, secondUrl)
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
        home.awaitShown()

        // Home -> More -> Bookmarks -> open row 1 (Alpha Saved).
        home.openBookmarks()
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
        confirmDialog.awaitDeleteBookmark()
        confirmDialog.confirmDeleteBookmark()
        awaitGone("1 Alpha Saved")
        awaitText("1 Beta Saved")

        // Unwind Bookmarks -> More -> Home.
        pressBack()
        assertTop(Screen.More(HomeFilter.RECENTS))
        home.awaitMore()
        pressBack()
        assertTop(Screen.Home)
        home.awaitShown()

        // Switch Home filter to Bookmarks: only Beta Saved remains.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText("1 Beta Saved")
        composeRule.onNodeWithText("Alpha Saved", substring = true).assertDoesNotExist()
    }
}
