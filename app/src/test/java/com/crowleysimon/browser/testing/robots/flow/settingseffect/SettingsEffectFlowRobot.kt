package com.crowleysimon.browser.testing.robots.flow.settingseffect

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Cross-screen semantics for settings effects over the real MainActivity. */
class SettingsEffectFlowRobot(private val browser: BrowserFlowRobot) {
    fun awaitText(text: String) = browser.withCompose {
        waitUntilExactlyOneExists(hasText(text), 5_000)
    }

    /** The rendered height of the hint cell carrying [label]. */
    fun hintHeight(label: String): Int = browser.withCompose {
        onNodeWithText(label).fetchSemanticsNode().size.height
    }

    fun awaitHintShorterThan(label: String, defaultHeight: Int) = browser.withCompose {
        waitUntil(5_000) {
            onNodeWithText(label).fetchSemanticsNode().size.height < defaultHeight
        }
    }

    fun assertTextDisplayedAndSelected(text: String) = browser.withCompose {
        onNodeWithText(text).assertIsDisplayed().assertIsSelected()
    }

    fun assertSelectedTextCount(text: String, count: Int) = browser.withCompose {
        onAllNodes(hasText(text) and isSelected()).assertCountEquals(count)
    }
}
