package com.crowleysimon.browser.testing.robots.flow.browse

import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Exact error-detail waits for the real-activity error/history flow. */
class BrowseErrorHistoryFlowRobot(private val browser: BrowserFlowRobot) {
    fun awaitErrorDetail(text: String) {
        browser.awaitText(text, substring = true)
    }
}
