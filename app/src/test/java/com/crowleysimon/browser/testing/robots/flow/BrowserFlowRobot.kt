package com.crowleysimon.browser.testing.robots.flow

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import com.crowleysimon.browser.testing.robots.BrowserAppRobot

/** Exact Compose assertions for flows hosted by Browser's real MainActivity. */
open class BrowserFlowRobot : BrowserAppRobot() {
    fun awaitText(text: String, timeoutMillis: Long = 5_000, substring: Boolean = false) = withCompose {
        waitUntilExactlyOneExists(hasText(text, substring = substring), timeoutMillis)
    }

    fun awaitGone(text: String, timeoutMillis: Long = 5_000) = withCompose {
        waitUntilDoesNotExist(hasText(text), timeoutMillis)
    }

    fun somethingIsFocused(): Boolean {
        var focused = false
        fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
            if (node.config.asSequence().any { (key, value) -> key.name == "Focused" && value == true }) {
                focused = true
            }
            node.children.forEach(::walk)
        }
        withCompose {
            walk(onRoot().fetchSemanticsNode())
        }
        return focused
    }

    fun assertTextDisplayed(text: String, substring: Boolean = false, ignoreCase: Boolean = false) = withCompose {
        onNodeWithText(text, substring, ignoreCase).assertIsDisplayed()
    }

    fun assertTextDoesNotExist(text: String, substring: Boolean = false, ignoreCase: Boolean = false) = withCompose {
        onNodeWithText(text, substring, ignoreCase).assertDoesNotExist()
    }

    fun assertTextsDoNotExist(text: String, substring: Boolean = false) = withCompose {
        onAllNodesWithText(text, substring).assertCountEquals(0)
    }

    fun assertTextFocused(text: String) = withCompose {
        onNodeWithText(text).assertIsFocused()
    }

    fun assertTextSelected(text: String, substring: Boolean = false) = withCompose {
        onNodeWithText(text, substring).assertIsSelected()
    }

    fun assertTextNotSelected(text: String, substring: Boolean = false) = withCompose {
        onNodeWithText(text, substring).assertIsNotSelected()
    }

    fun assertTextEquals(text: String, expected: String) = withCompose {
        onNodeWithText(text).assertTextEquals(expected)
    }

    fun assertTextTagDisplayed(tag: String, text: String) = withCompose {
        onNodeWithTag(tag, useUnmergedTree = true).assertTextEquals(text).assertIsDisplayed()
    }

    fun assertTagSelected(tag: String) = withCompose {
        onNodeWithTag(tag).assertIsSelected()
    }

    fun clickText(text: String, substring: Boolean = false) = withCompose {
        onNodeWithText(text, substring).performClick()
    }

    fun clickTag(tag: String) = withCompose {
        onNodeWithTag(tag).performClick()
    }

    fun countTexts(text: String, substring: Boolean = false): Int = withCompose {
        onAllNodesWithText(text, substring).fetchSemanticsNodes().size
    }

    fun assertTextCount(text: String, count: Int, substring: Boolean = false) {
        org.junit.Assert.assertEquals(count, countTexts(text, substring))
    }

    fun assertSelectedRows(count: Int) = withCompose {
        onAllNodesWithText("", substring = true).filter(isSelected()).assertCountEquals(count)
    }

    fun assertSelectedRowCount(text: String, count: Int, substring: Boolean = false) = withCompose {
        onAllNodesWithText(text, substring).filter(isSelected()).assertCountEquals(count)
    }

    fun countProgressBars() = withCompose {
        onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.4f, 0f..1f)))
            .fetchSemanticsNodes().size
    }

    fun clickRetry() = withCompose {
        onNode(hasText("Retry") and hasAnyAncestor(hasTestTag("browse-page"))).performClick()
    }

    fun clickEditAddress() = withCompose {
        onNode(hasText("Edit address") and hasAnyAncestor(hasTestTag("browse-page"))).performClick()
    }

    fun enterTextIntoField(text: String) = withCompose {
        onNode(hasSetTextAction()).performTextInput(text)
    }

    fun replaceFieldText(text: String) = withCompose {
        onNode(hasSetTextAction()).performTextReplacement(text)
    }

    fun clearFieldText() = withCompose {
        onNode(hasSetTextAction()).performTextClearance()
    }

    fun assertFieldText(expected: String) = withCompose {
        onNode(hasSetTextAction()).assertTextEquals(expected)
    }

    fun assertFieldFocused() = withCompose {
        onNode(hasSetTextAction()).assertIsFocused()
    }

    fun assertFieldNotFocused() = withCompose {
        onNode(hasSetTextAction()).assertIsNotFocused()
    }

    fun selectFieldText(start: Int, end: Int) = withCompose {
        onNode(hasSetTextAction()).performTextInputSelection(TextRange(start, end))
    }

    fun submitField() = withCompose {
        onNode(hasSetTextAction()).performImeAction()
    }

    fun setupTextFieldInput() = withCompose {
        onNode(hasSetTextAction()).performClick()
    }

    fun assertFieldExists() = withCompose {
        onNode(hasSetTextAction()).assertExists()
    }
}

/** Browser's existing root-geometry test, including its failure contract. */
class FlowHintBarRobot(private val browser: BrowserFlowRobot) {
    fun assertPinned(label: String) = browser.assertHintBarPinned(label)
}
