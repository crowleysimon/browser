package com.crowleysimon.browser

import android.content.Intent
import android.view.KeyEvent
import android.webkit.WebView
import com.crowleysimon.browser.reader.ReaderEngine
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.TestRequest
import com.crowleysimon.browser.testing.robots.flow.readerandpagemore.ReaderAndPageMoreFlowRobot
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
 * End-to-end Reader mode, Page actions (`7`), and error-pane guard flows over
 * the real MainActivity, Hilt graph, SettingsStore, Room, and live WebView.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ReaderAndPageMoreFlowTest : FlowTestBase() {

    private val reader = ReaderAndPageMoreFlowRobot(browser)

    @Inject
    lateinit var settings: SettingsStore

    private val page = "https://article.example/post"

    private val articleJson: String = JSONObject()
        .put("title", "Longform Essay")
        .put("byline", "S. Author")
        .put("content", "<p>Deep dive body</p>")
        .put("textContent", "x".repeat(ReaderEngine.MIN_TEXT_LENGTH + 40))
        .toString()

    private fun pressBack() = reader.pressBack()

    private fun openPage(): WebView {
        history(page, "Essay", 1_000L)
        awaitText("1 Essay")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(page))
        val webView = reader.liveWebView()
        browser.assertTextDisplayed(page)
        return webView
    }

    private fun enterReader(webView: WebView) {
        key(KeyEvent.KEYCODE_STAR)
        reader.waitForReaderExtraction()
        val shadow = shadowOf(webView)
        assertTrue(
            "* must evaluate Readability extraction",
            shadow.lastEvaluatedJavascript.contains("Readability"),
        )
        val callback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull(callback)
        reader.deliverReaderResult(callback, articleJson)
        awaitCondition("reader template load") {
            shadowOf(webView).lastLoadDataWithBaseURL != null
        }
    }

    private fun awaitCondition(what: String, predicate: () -> Boolean) =
        reader.awaitCondition(what, predicate)

    @Test
    fun nightModeToggleInReaderReRendersDarkAndLightTemplateAndPersists() {
        val webView = openPage()
        enterReader(webView)

        // Initial light theme template.
        assertTrue(
            "initial reader HTML must use light background",
            shadowOf(webView).lastLoadDataWithBaseURL.data.contains("#fbfaf8"),
        )

        // `#` toggles night mode on -> persists to store and re-renders dark HTML.
        key(KeyEvent.KEYCODE_POUND)
        awaitCondition("dark reader template") {
            shadowOf(webView).lastLoadDataWithBaseURL.data.contains("#0e1114")
        }
        awaitCondition("persisted nightMode true") {
            runBlocking { settings.nightMode.first() }
        }

        // `#` again toggles night mode off -> persists and re-renders light HTML.
        key(KeyEvent.KEYCODE_POUND)
        awaitCondition("light reader template") {
            shadowOf(webView).lastLoadDataWithBaseURL.data.contains("#fbfaf8")
        }
        awaitCondition("persisted nightMode false") {
            !runBlocking { settings.nightMode.first() }
        }
    }

    @Test
    fun zoomAndBookmarkInReaderPersistWithoutLeavingReader() {
        val webView = openPage()
        enterReader(webView)

        // `3` zooms in on the reader WebView and persists to SettingsStore.
        key(KeyEvent.KEYCODE_3)
        awaitCondition("textZoom 110") { webView.settings.textZoom == 110 }
        awaitCondition("persisted textZoomPercent 110") {
            runBlocking { settings.textZoomPercent.first() } == 110
        }

        // `2` saves a bookmark to Room while keeping Reader mode active.
        key(KeyEvent.KEYCODE_2)
        awaitText(str(R.string.browse_saved))
        val saved = runBlocking { database.bookmarkDao().findByUrl(page) }
        assertNotNull("bookmark must be saved to Room", saved)
        assertEquals(page, saved!!.url)
        // Hint bar still shows "Web" (meaning Reader mode is still active).
        browser.assertTextDisplayed(str(R.string.hint_web))
    }

    @Test
    fun reloadKeyReloadsInWebModeButIsIgnoredInReaderMode() {
        val webView = openPage()

        // In WEB mode, 8 reloads the current URL.
        reader.loadUrlAndSettle(webView, "https://marker.invalid/")
        key(KeyEvent.KEYCODE_8)
        awaitCondition("web mode reload") { shadowOf(webView).lastLoadedUrl == page }

        // In READER mode, 8 must NOT reload the raw page or exit Reader.
        enterReader(webView)
        reader.loadUrlAndSettle(webView, "https://marker.invalid/")
        key(KeyEvent.KEYCODE_8)
        reader.settleAfterIgnoredReload()

        assertEquals(
            "8 in Reader mode must not trigger a raw WebView reload",
            "https://marker.invalid/",
            shadowOf(webView).lastLoadedUrl,
        )
        browser.assertTextDisplayed(str(R.string.hint_web))
    }

    @Test
    fun pageMoreInWebModeSharesPageAndReturningFromPageMorePreservesReaderMode() {
        val webView = openPage()
        reader.receiveTitle(webView, "Essay Title")

        // In WEB mode, `7` opens PageMore with Share page, without Save article.
        key(KeyEvent.KEYCODE_7)
        assertTop(Screen.PageMore)
        awaitText(str(R.string.page_more_title))
        browser.assertTextDisplayed("1 ${str(R.string.page_more_share_page)}")
        browser.assertTextDisplayed("2 ${str(R.string.settings_title)}")
        browser.assertTextDoesNotExist(str(R.string.page_more_save_article), substring = true)

        // Pressing `1` launches the share chooser and pops back to Browse.
        key(KeyEvent.KEYCODE_1)
        assertTop(Screen.Browse(page))
        val chooser = reader.nextStartedActivity()
        assertNotNull("Share page must start a chooser intent", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val inner = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull(inner)
        assertEquals(Intent.ACTION_SEND, inner!!.action)
        assertEquals("Essay Title", inner.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(page, inner.getStringExtra(Intent.EXTRA_TEXT))

        // Enter Reader mode, push PageMore, press Back -> Reader mode survives.
        val liveAfterPop = reader.liveWebView()
        enterReader(liveAfterPop)
        key(KeyEvent.KEYCODE_7)
        assertTop(Screen.PageMore)
        awaitText(str(R.string.page_more_title))
        browser.assertTextDisplayed("2 ${str(R.string.page_more_save_article)}")

        pressBack()
        assertTop(Screen.Browse(page))
        browser.assertTextDisplayed(str(R.string.hint_web))
    }

    @Test
    fun pageActionsOpensSettingsDirectlyAndBackReturnsToThePage() {
        openPage()
        key(KeyEvent.KEYCODE_7)
        assertTop(Screen.PageMore)
        awaitText(str(R.string.page_more_title))
        browser.assertTextDisplayed("2 ${str(R.string.settings_title)}")

        key(KeyEvent.KEYCODE_2)

        awaitText("1 ${str(R.string.settings_search_engine)}: DuckDuckGo")
        assertTop(Screen.Settings)
        pressBack()
        assertTop(Screen.Browse(page))
    }

    @Test
    fun pageMoreListsNamedAndUnnamedDiscoveredFeedsAndSubscribesViaDigit() {
        val webView = openPage()
        reader.receivePageFinished(webView, page)

        val feedsJson = JSONArray()
            .put(
                JSONObject()
                    .put("url", "https://article.example/rss.xml")
                    .put("title", "Tech RSS")
                    .put("type", "application/rss+xml"),
            )
            .put(
                JSONObject()
                    .put("url", "https://article.example/atom.xml")
                    .put("title", "")
                    .put("type", "application/atom+xml"),
            )
            .toString()
        val feedCallback = shadowOf(webView).lastEvaluatedJavascriptCallback
        assertNotNull("page finish must evaluate FeedDiscovery", feedCallback)
        reader.deliverFeedDiscovery(feedCallback, feedsJson)

        // Status strip advertises the discovered feeds.
        awaitText("2 feeds found — press 7")

        key(KeyEvent.KEYCODE_7)
        assertTop(Screen.PageMore)
        awaitText(str(R.string.page_more_title))
        browser.assertTextDisplayed("2 Subscribe: Tech RSS")
        browser.assertTextDisplayed("3 ${str(R.string.page_more_subscribe_feed)}")

        // Pressing 3 subscribes to the unnamed Atom feed and pops PageMore.
        key(KeyEvent.KEYCODE_3)
        assertTop(Screen.Browse(page))
        val chooser = reader.nextStartedActivity()
        assertNotNull("Subscribe to feed must start a chooser intent", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    }

    @Test
    fun errorPaneBlocksReaderBookmarkReloadAndLinkModeShortcuts() {
        val webView = openPage()

        // Trigger a main-frame load error.
        reader.receiveMainFrameError(webView, TestRequest(page))
        awaitText(str(R.string.browse_error_retry_hint))

        // Park markers on the WebView so any accidental JS eval or reload is visible.
        reader.parkErrorPaneMarkers(webView)

        // `*` (Reader), `2` (Bookmark), `5` (Links), `8` (Reload) must all be blocked.
        key(KeyEvent.KEYCODE_STAR)
        key(KeyEvent.KEYCODE_2)
        key(KeyEvent.KEYCODE_5)
        key(KeyEvent.KEYCODE_8)

        assertEquals(
            "neither * nor 5 may evaluate JS while error pane is showing",
            "marker",
            shadowOf(webView).lastEvaluatedJavascript,
        )
        assertEquals(
            "8 must not reload behind the error pane",
            "https://marker.invalid/",
            shadowOf(webView).lastLoadedUrl,
        )
        assertTrue(
            "2 must not save a bookmark while error pane is showing",
            runBlocking { database.bookmarkDao().observeAll().first() }.isEmpty(),
        )
    }
}
