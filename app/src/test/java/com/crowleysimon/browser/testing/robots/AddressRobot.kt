package com.crowleysimon.browser.testing.robots

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.FlowTestBase

class AddressRobot(private val flow: FlowTestBase) {

    fun open(keyCode: Int = KeyEvent.KEYCODE_CALL) {
        flow.key(keyCode)
        flow.awaitText(flow.str(R.string.address_hint))
    }

    fun type(text: String) {
        flow.composeRule.onNode(hasSetTextAction()).performTextInput(text)
        flow.composeRule.waitForIdle()
    }

    fun replace(text: String) {
        flow.composeRule.onNode(hasSetTextAction()).performTextReplacement(text)
        flow.composeRule.waitForIdle()
    }

    /**
     * Opens the address bar with [openKey], enters [text], and confirms with OK.
     * Single entry point replacing the per-test `openViaAddress` / `openNewTabViaNine`
     * helpers across the flow suites.
     */
    fun enterAddress(
        text: String,
        openKey: Int = KeyEvent.KEYCODE_CALL,
        replaceExisting: Boolean = false,
        expectedDestination: com.crowleysimon.browser.ui.nav.Screen? = null,
    ) {
        flow.key(openKey)
        flow.composeRule.waitUntilExactlyOneExists(hasSetTextAction(), 5_000)
        if (replaceExisting) {
            replace(text)
        } else {
            type(text)
        }
        flow.key(KeyEvent.KEYCODE_DPAD_CENTER)
        if (expectedDestination != null) {
            flow.assertTop(expectedDestination)
        }
    }

    fun submitWithImeGo() {
        flow.composeRule.onNode(hasSetTextAction()).performImeAction()
    }

    /**
     * Sends a key down the platform path BEFORE the IME (`dispatchKeyEventPreIme`),
     * which is the only path Traditional T9 lets the field see for Down/OK.
     */
    fun dispatchBeforeIme(keyCode: Int) {
        flow.composeRule.runOnUiThread {
            val decor = flow.composeRule.activity.window.decorView
            val composeView = findView(decor, "androidx.compose.ui.platform.AndroidComposeView")
                ?: error("Compose view not found")
            composeView.requestFocus()
        }
        flow.composeRule.waitForIdle()
        flow.composeRule.runOnUiThread {
            val decor = flow.composeRule.activity.window.decorView
            val composeView = findView(decor, "androidx.compose.ui.platform.AndroidComposeView")
                ?: error("Compose view not found")
            composeView.dispatchKeyEventPreIme(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        }
        flow.composeRule.waitForIdle()
    }

    private fun findView(root: View, className: String): View? {
        if (root.javaClass.name == className) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findView(root.getChildAt(index), className)?.let { return it }
            }
        }
        return null
    }
}
