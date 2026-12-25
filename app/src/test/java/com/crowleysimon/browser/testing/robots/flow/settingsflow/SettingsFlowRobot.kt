package com.crowleysimon.browser.testing.robots.flow.settingsflow

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot
import org.junit.Assert.assertTrue

/** Settings and licences semantics over the flow's real MainActivity. */
class SettingsFlowRobot(private val browser: BrowserFlowRobot) {
    fun awaitText(text: String) = browser.withCompose {
        waitUntilExactlyOneExists(hasText(text), 5_000)
    }

    fun awaitNoTextContaining(text: String) = browser.withCompose {
        waitUntil(5_000) {
            onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()
        }
    }

    fun assertLicenceRendered(entryName: String, licence: String) {
        assertTrue(
            "the licence for $entryName must be rendered",
            browser.withCompose {
                onAllNodesWithText(licence).fetchSemanticsNodes().isNotEmpty()
            },
        )
    }
}
