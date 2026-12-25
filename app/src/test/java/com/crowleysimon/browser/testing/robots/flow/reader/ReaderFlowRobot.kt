package com.crowleysimon.browser.testing.robots.flow.reader

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Reader UI assertions on the inherited, real MainActivity rule. */
class ReaderFlowRobot(private val browser: BrowserFlowRobot) {
    fun assertSourcePageDisplayed(url: String) = browser.assertTextDisplayed(url)

    fun enterAddress(address: String) = with(browser) { enterTextIntoField(address) }

    fun assertWebHintDisplayed() = browser.withCompose {
        onAllNodes(hasTestTag("hint-*") and hasText("Web")).get(0).assertIsDisplayed()
    }

    fun assertReaderOriginAbsent(origin: String) = browser.withCompose {
        onAllNodesWithText(origin).assertCountEquals(0)
    }
}
