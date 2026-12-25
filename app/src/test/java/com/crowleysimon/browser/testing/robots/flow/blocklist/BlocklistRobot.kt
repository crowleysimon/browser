package com.crowleysimon.browser.testing.robots.flow.blocklist

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** The update row's asynchronous visible outcomes over the real activity. */
class BlocklistRobot(private val browser: BrowserFlowRobot) {
    fun assertUpdateRowDisplayed(text: String) = browser.assertTextDisplayed(text)

    fun awaitUpdated(timeoutMillis: Long = 5_000) = browser.withCompose {
        waitUntil(timeoutMillis) {
            onAllNodesWithText("Updated ", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    fun awaitFailure(text: String, timeoutMillis: Long = 5_000) = browser.withCompose {
        waitUntilExactlyOneExists(hasText(text), timeoutMillis)
    }
}
