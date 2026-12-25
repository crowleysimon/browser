package com.crowleysimon.browser.testing.robots.flow

import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Dialog-window assertions stay on the flow's real activity rule. */
class FlowDialogRobot(private val browser: BrowserFlowRobot) {
    fun assertTitleDisplayed(text: String) = browser.assertTextDisplayed(text)

    fun clickButton(text: String) = browser.clickText(text)
}
