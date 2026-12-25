package com.crowleysimon.browser.testing.robots.v2screens

import android.os.Looper
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.ComponentActivityRobot
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.screens.browse.BrowseScreen
import com.crowleysimon.browser.ui.screens.browse.BrowseViewModel
import java.time.Duration
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

class BrowseScreenRenderRobot : ComponentActivityRobot() {
    fun show(
        initialUrl: String,
        navigator: Navigator,
        viewModel: BrowseViewModel,
        controller: AppController,
    ) {
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                BrowseScreen(initialUrl = initialUrl, navigator = navigator, viewModel = viewModel)
            }
        }
        waitForIdle()
    }

    fun assertTextDisplayed(text: String, substring: Boolean = false) = withCompose {
        onNodeWithText(text, substring).assertIsDisplayed()
    }

    fun assertTextDoesNotExist(text: String, substring: Boolean = false) = withCompose {
        onNodeWithText(text, substring).assertDoesNotExist()
    }

    fun assertTextCount(text: String, count: Int, substring: Boolean = false) = withCompose {
        onAllNodesWithText(text, substring).assertCountEquals(count)
    }

    fun assertTagTextDisplayed(tag: String, text: String) = withCompose {
        onNode(hasTestTag(tag) and hasText(text)).assertIsDisplayed()
    }

    fun assertTagTextDoesNotExist(tag: String, text: String) = withCompose {
        onNode(hasTestTag(tag) and hasText(text)).assertDoesNotExist()
    }

    fun clickTagText(tag: String, text: String) = withCompose {
        onNode(hasTestTag(tag) and hasText(text)).performClick()
    }

    fun clickText(text: String, substring: Boolean = false) = withCompose {
        onNodeWithText(text, substring).performClick()
    }

    fun clickPageAction(text: String) = withCompose {
        onNode(hasText(text) and hasAnyAncestor(hasTestTag("browse-page"))).performClick()
    }

    fun assertHintBarPinnedToBottom(label: String) = assertHintBarPinned(label)

    fun assertPageDoesNotStartUnderStatusStrip() = withCompose {
        // The strip used to float over the WebView's top edge, so the page's
        // first row was permanently clipped behind it. The page must start at
        // or below the strip's bottom while the strip is showing.
        val page = onNodeWithTag("browse-page").fetchSemanticsNode()
        val strip = onNodeWithTag("browse-status-strip").fetchSemanticsNode()
        val stripBottom = strip.positionInRoot.y + strip.size.height
        assertTrue(
            "page top ${page.positionInRoot.y} must not sit under the visible strip " +
                "(bottom $stripBottom)",
            page.positionInRoot.y >= stripBottom,
        )
    }

    fun pageHeight(): Int = withCompose {
        onNodeWithTag("browse-page").fetchSemanticsNode().size.height
    }

    fun dispatchDpad(controller: AppController, keyCode: Int) {
        runOnUiThread { controller.dpadHandler?.invoke(keyCode, true) }
    }

    fun dispatchHardwareKey(controller: AppController, key: HardwareKey) {
        runOnUiThread { controller.handleKey(key) }
    }

    fun startTouchScroll() {
        val webView = activity.liveWebView()
        runOnUiThread {
            webView.dispatchTouchEvent(
                MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 100f, 0),
            )
            webView.scrollTo(0, 200)
        }
    }

    fun finishTouchScrollAndAdvanceClock() {
        val webView = activity.liveWebView()
        runOnUiThread {
            webView.dispatchTouchEvent(
                MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, 100f, 100f, 0),
            )
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        withCompose { mainClock.advanceTimeBy(1_000) }
    }

    /** The same real WebView instance remains observable after its pane is replaced. */
    fun liveWebView(): WebView = activity.liveWebView()

    fun lastEvaluatedJavascript(webView: WebView) = shadowOf(webView).lastEvaluatedJavascript
}
