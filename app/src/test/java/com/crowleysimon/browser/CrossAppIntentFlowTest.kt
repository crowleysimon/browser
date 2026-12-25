package com.crowleysimon.browser

import android.content.Intent
import android.view.KeyEvent
import androidx.core.net.toUri
import com.crowleysimon.browser.reader.ReaderEngine
import com.crowleysimon.browser.testing.TestRequest
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.flow.ExternalIntentRobot
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * End-to-end tests for incoming `ACTION_VIEW` intents (including
 * `EXTRA_READER_MODE` and `onNewIntent`), external feed-scheme handoff, and
 * Page actions (`7`) sharing / feed subscription over the real `MainActivity`
 * and Hilt graph.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class CrossAppIntentFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = ExternalIntentRobot()

    @Inject
    lateinit var navigator: Navigator

    @Inject
    lateinit var tabManager: TabManager

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun actionViewIntent_opensUrlInNewTabAndLoadsWebView() {
        val url = "https://incoming.example/article"
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())

        val controller = robot.launchMainActivity(intent)

        assertEquals(Screen.Browse(url, autoReader = false), navigator.top)
        assertEquals(1, tabManager.state.value.count)
        assertEquals(url, tabManager.state.value.activeTab?.url)
        val webView = controller.get().liveWebView()
        assertEquals(url, shadowOf(webView).lastLoadedUrl)
        robot.assertPageDisplayed(url)

        controller.destroy()
    }

    @Test
    fun actionViewWithReaderModeExtra_autoTriggersReaderOnPageFinished() {
        val url = "https://reader.example/post"
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            putExtra(IncomingBrowserIntent.EXTRA_READER_MODE, true)
        }

        val controller = robot.launchMainActivity(intent)

        assertEquals(Screen.Browse(url, autoReader = true), navigator.top)
        val webView = controller.get().liveWebView()

        robot.receivePageCallback(controller.get()) {
            webView.webViewClient.onPageFinished(webView, url)
        }

        val shadowWebView = shadowOf(webView)
        assertTrue(
            "EXTRA_READER_MODE must trigger Readability extraction on page finish",
            shadowWebView.lastEvaluatedJavascript.contains("Readability"),
        )
        assertNotNull(shadowWebView.lastEvaluatedJavascriptCallback)

        controller.destroy()
    }

    @Test
    fun onNewIntent_opensSecondTabAndNavigatesBrowse() {
        val firstUrl = "https://first.example/"
        val secondUrl = "https://second.example/story"

        val controller = robot.launchMainActivity(Intent(Intent.ACTION_VIEW, firstUrl.toUri()))
        assertEquals(1, tabManager.state.value.count)

        robot.receiveNewIntent(controller, Intent(Intent.ACTION_VIEW, secondUrl.toUri()))

        assertEquals(Screen.Browse(secondUrl, autoReader = false), navigator.top)
        assertEquals(2, tabManager.state.value.count)
        assertEquals(secondUrl, tabManager.state.value.activeTab?.url)
        assertEquals(secondUrl, shadowOf(controller.get().liveWebView()).lastLoadedUrl)

        controller.destroy()
    }

    @Test
    fun tappingFeedSchemeLink_launchesExternalActionViewIntent() {
        val pageUrl = "https://site.example/"
        val feedUrl = "feed://site.example/rss.xml"
        val controller = robot.launchMainActivity(Intent(Intent.ACTION_VIEW, pageUrl.toUri()))

        val activity = controller.get()
        val webView = activity.liveWebView()
        robot.receivePageCallback(activity) {
            webView.webViewClient.shouldOverrideUrlLoading(webView, TestRequest(feedUrl))
        }

        val started = shadowOf(activity).nextStartedActivity
        assertNotNull("tapping a feed:// link must launch an external ACTION_VIEW intent", started)
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(feedUrl, started.dataString)

        controller.destroy()
    }

    @Test
    fun pageMore_sharesPageDiscoveredFeedAndReaderArticle() {
        val pageUrl = "https://news.example/story"
        val controller = robot.launchMainActivity(Intent(Intent.ACTION_VIEW, pageUrl.toUri()))

        val activity = controller.get()
        val webView = activity.liveWebView()
        robot.receivePageCallback(activity) {
            webView.webChromeClient?.onReceivedTitle(webView, "Breaking Story")
            webView.webViewClient.onPageFinished(webView, pageUrl)
        }

        // Deliver a discovered RSS feed from the pageFinished evaluation callback.
        val feedJson = JSONArray()
            .put(
                JSONObject()
                    .put("url", "https://news.example/rss.xml")
                    .put("title", "News RSS")
                    .put("type", "application/rss+xml"),
            )
            .toString()
        val feedCallback = shadowOf(webView).lastEvaluatedJavascriptCallback
        assertNotNull(feedCallback)
        robot.receivePageCallback(activity) { feedCallback.onReceiveValue(JSONObject.quote(feedJson)) }

        // Enter Reader mode via `*` so "Save article to Notes" is also available.
        robot.dispatchKey(activity, KeyEvent.KEYCODE_STAR)
        val articleJson = JSONObject()
            .put("title", "Breaking Story")
            .put("content", "<p>Full story body</p>")
            .put("textContent", "x".repeat(ReaderEngine.MIN_TEXT_LENGTH + 20))
            .toString()
        val readerCallback = shadowOf(webView).lastEvaluatedJavascriptCallback
        assertNotNull(readerCallback)
        robot.receivePageCallback(activity) { readerCallback.onReceiveValue(JSONObject.quote(articleJson)) }

        // Open Page actions via `7`.
        robot.dispatchKey(activity, KeyEvent.KEYCODE_7)
        assertEquals(Screen.PageMore, navigator.top)
        robot.assertPageMoreRowsDisplayed()

        // Trigger row 2 ("Save article to Notes") and verify the ACTION_SEND chooser.
        robot.dispatchKey(activity, KeyEvent.KEYCODE_2)
        val started = shadowOf(activity).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        val wrapped = started.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull(wrapped)
        assertEquals(Intent.ACTION_SEND, wrapped!!.action)
        assertEquals("Breaking Story", wrapped.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(wrapped.getStringExtra(Intent.EXTRA_TEXT)!!.contains(pageUrl))

        controller.destroy()
    }
}
