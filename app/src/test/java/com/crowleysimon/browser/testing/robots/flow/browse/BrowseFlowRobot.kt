package com.crowleysimon.browser.testing.robots.flow.browse

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.TextRange
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot
import org.junit.Assert.assertEquals

/** Browse-flow-only Compose operations hosted by the one real activity rule. */
class BrowseFlowRobot(private val browser: BrowserFlowRobot) {
    fun awaitAddressFieldWithText(text: String) = browser.withCompose {
        waitUntilExactlyOneExists(hasSetTextAction() and hasText(text), 5_000)
    }

    fun assertPrefilledUrlSelected(url: String) = browser.withCompose {
        val selection = onNode(hasSetTextAction())
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]
        assertEquals(
            "the prefilled URL must be selected so typing replaces it",
            TextRange(0, url.length),
            selection,
        )
    }
}
