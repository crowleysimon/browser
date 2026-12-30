package com.crowleysimon.browser.testing.robots

import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.Screen

class HomeRobot(private val flow: FlowTestBase) {

    fun awaitShown() = flow.awaitText(flow.str(R.string.app_name))

    /** Down from the address row to the filter chip, Down again into the list. */
    fun intoList() {
        flow.key(KeyEvent.KEYCODE_DPAD_DOWN)
        flow.key(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    /**
     * Waits for the More menu's numbered first row, which is unique to the
     * menu (unlike `more_title`, which collides with Home's `*` hint label).
     */
    fun awaitMore() {
        flow.awaitText("1 ${flow.str(R.string.more_open_bookmarks)}")
    }

    fun openMore() {
        flow.key(KeyEvent.KEYCODE_STAR)
        awaitMore()
    }

    fun openBookmarks() {
        openMore()
        flow.key(KeyEvent.KEYCODE_1)
        flow.awaitText(flow.str(R.string.bookmarks_title))
    }

    fun openHistory() {
        openMore()
        flow.key(KeyEvent.KEYCODE_2)
        flow.awaitText(flow.str(R.string.history_title))
    }

    fun openSettings() {
        openMore()
        flow.key(KeyEvent.KEYCODE_3)
        flow.awaitText(flow.str(R.string.settings_title))
    }

    fun openClearHistoryFromMore() {
        openMore()
        repeat(3) { flow.key(KeyEvent.KEYCODE_DPAD_DOWN) }
        flow.key(KeyEvent.KEYCODE_DPAD_CENTER)
        flow.awaitText(flow.str(R.string.clear_history_confirm_title))
    }

    fun openLicences() {
        openSettings()
        flow.key(KeyEvent.KEYCODE_9)
        flow.awaitText(flow.str(R.string.licences_title))
    }

    /** Seeds a recent entry and opens it through Home's production list route. */
    fun openFirstRecent(url: String, title: String, visitedAt: Long = 1_000L): WebView {
        flow.history(url, title, visitedAt)
        awaitShown()
        flow.awaitText("1 $title")
        intoList()
        flow.key(KeyEvent.KEYCODE_DPAD_CENTER)
        flow.assertTop(Screen.Browse(url))
        val webView = flow.composeRule.activity.liveWebView()
        flow.composeRule.onNodeWithText(url).assertIsDisplayed()
        return webView
    }
}
