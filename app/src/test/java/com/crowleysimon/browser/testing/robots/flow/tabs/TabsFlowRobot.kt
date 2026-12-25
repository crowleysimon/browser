package com.crowleysimon.browser.testing.robots.flow.tabs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Tabs-flow-only Compose operations on the inherited real activity rule. */
class TabsFlowRobot(private val browser: BrowserFlowRobot) {
    fun enterAddress(address: String) = browser.withCompose {
        onNode(hasSetTextAction()).performTextInput(address)
        waitForIdle()
    }

    fun assertOpenTabsCount(count: Int) = browser.withCompose {
        onNodeWithText("$count open", substring = true).assertIsDisplayed()
    }

    fun assertTabRowSelected(text: String) = browser.withCompose {
        onNodeWithText(text).assertIsSelected()
    }
}
