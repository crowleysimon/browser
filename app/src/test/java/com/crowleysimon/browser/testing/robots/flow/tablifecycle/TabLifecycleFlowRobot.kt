package com.crowleysimon.browser.testing.robots.flow.tablifecycle

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Tab-lifecycle-only Compose operations on the inherited real activity rule. */
class TabLifecycleFlowRobot(private val browser: BrowserFlowRobot) {
    fun enterAddress(address: String) = browser.withCompose {
        onNode(hasSetTextAction()).performTextInput(address)
        waitForIdle()
    }

    fun assertTabRowSelected(text: String) = browser.withCompose {
        onNodeWithText(text).assertIsSelected()
    }

    fun pressBack() = browser.withCompose {
        activityRule.scenario.onActivity {
            it.onBackPressedDispatcher.onBackPressed()
        }
        waitForIdle()
    }
}
