package com.crowleysimon.browser.testing.robots.flow.hinttaps

import android.webkit.WebView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

/** Hint-specific semantics and the live WebView's numbered-link callback. */
class HintTapsRobot(private val browser: BrowserFlowRobot) {
    fun assertTagDisplayed(tag: String) = browser.withCompose {
        onNodeWithTag(tag).assertIsDisplayed()
    }

    fun clickDisplayedText(text: String) = browser.withCompose {
        onNodeWithText(text).assertIsDisplayed().performClick()
    }

    fun clickText(text: String) = browser.withCompose {
        onNodeWithText(text).performClick()
    }

    fun clickTag(tag: String) = browser.withCompose {
        onNodeWithTag(tag).performClick()
    }

    fun assertSelected(text: String) = browser.withCompose {
        onNodeWithText(text).assertIsSelected()
    }

    fun assertNoText(text: String) = browser.withCompose {
        onAllNodesWithText(text).assertCountEquals(0)
    }

    fun deliverLinks(webView: WebView, links: JSONArray) {
        val shadow = shadowOf(webView)
        assertTrue(
            "5 on a page must ask the page to number its links",
            shadow.lastEvaluatedJavascript.contains("data-keypad-link"),
        )
        val callback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull("link mode must install the result callback", callback)
        browser.runOnUiThread {
            callback.onReceiveValue(JSONObject.quote(links.toString()))
        }
        browser.waitForIdle()
    }
}
