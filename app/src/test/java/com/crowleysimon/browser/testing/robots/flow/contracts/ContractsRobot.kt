package com.crowleysimon.browser.testing.robots.flow.contracts

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Exact cross-screen selectedness matchers used by the contracts flow. */
class ContractsRobot(private val browser: BrowserFlowRobot) {
    fun assertSelectedFocusRingCount(
        expectedCount: Int,
        addressText: String,
        firstRowText: String,
        secondRowText: String,
    ) = browser.withCompose {
        val focusRing = hasText(addressText) or
            hasText(firstRowText) or hasText(secondRowText)
        onAllNodes(isSelected() and focusRing).assertCountEquals(expectedCount)
    }

    fun assertNoSelectedNodes() = browser.withCompose {
        onAllNodes(isSelected()).assertCountEquals(0)
    }
}
