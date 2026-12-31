package com.crowleysimon.browser.testing.robots

import androidx.compose.ui.test.onAllNodesWithText
import com.crowleysimon.browser.testing.FlowTestBase

class ListsRobot(private val flow: FlowTestBase) {

    fun openBookmarks(waitForRows: Boolean = false) {
        flow.home.openBookmarks()
        if (waitForRows) awaitNumberedRows()
    }

    fun openHistory(waitForRows: Boolean = false) {
        flow.home.openHistory()
        if (waitForRows) awaitNumberedRows()
    }

    fun awaitNumberedRows() {
        flow.composeRule.waitUntil(15_000) {
            flow.composeRule.onAllNodesWithText("1 ", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
