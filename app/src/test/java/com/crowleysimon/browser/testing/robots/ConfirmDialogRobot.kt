package com.crowleysimon.browser.testing.robots

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.FlowTestBase

class ConfirmDialogRobot(private val flow: FlowTestBase) {

    fun awaitClearHistory() = flow.awaitText(flow.str(R.string.clear_history_confirm_title))

    fun awaitDeleteBookmark() = flow.awaitText(flow.str(R.string.delete_confirm_title))

    fun confirmClearHistory() {
        flow.composeRule.onNodeWithText(flow.str(R.string.clear_history_confirm_button)).performClick()
        flow.awaitGone(flow.str(R.string.clear_history_confirm_title))
    }

    fun cancelClearHistory() {
        flow.composeRule.onNodeWithText(flow.str(R.string.confirm_cancel)).performClick()
        flow.awaitGone(flow.str(R.string.clear_history_confirm_title))
    }

    fun confirmDeleteBookmark() {
        flow.composeRule.onNodeWithText(flow.str(R.string.delete_confirm_button)).performClick()
        flow.awaitGone(flow.str(R.string.delete_confirm_title))
    }

    fun cancelDeleteBookmark() {
        flow.composeRule.onNodeWithText(flow.str(R.string.confirm_cancel)).performClick()
        flow.awaitGone(flow.str(R.string.delete_confirm_title))
    }
}
