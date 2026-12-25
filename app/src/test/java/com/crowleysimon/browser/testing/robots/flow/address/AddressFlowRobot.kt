package com.crowleysimon.browser.testing.robots.flow.address

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot
import org.junit.Assert.assertEquals

/** Address-field Compose operations and the real View pre-IME key path. */
class AddressFlowRobot(private val browser: BrowserFlowRobot) {
    /** Type into the field and let the recomposed suggestion state settle. */
    fun type(text: String) {
        browser.withCompose {
            onNode(hasSetTextAction()).performTextInput(text)
            waitForIdle()
        }
    }

    /**
     * Sends a key down the path the platform uses BEFORE the IME: ViewRootImpl
     * hands the event to the focused view's `dispatchKeyEventPreIme`, and only
     * then does Traditional T9 see it. Normal `Activity.dispatchKeyEvent` is
     * the post-IME path, so it cannot model an IME that consumes Down.
     */
    fun dispatchBeforeIme(keyCode: Int) {
        browser.withCompose {
            runOnUiThread {
                val decor = activity.window.decorView
                val composeView = findView(decor, "androidx.compose.ui.platform.AndroidComposeView")
                    ?: error("Compose view not found")
                composeView.requestFocus()
            }
            // Let any focus invalidation from taking Android focus settle before
            // asking Compose's focus owner to intercept the key.
            waitForIdle()
            runOnUiThread {
                val decor = activity.window.decorView
                val composeView = findView(decor, "androidx.compose.ui.platform.AndroidComposeView")
                    ?: error("Compose view not found")
                composeView.dispatchKeyEventPreIme(
                    KeyEvent(KeyEvent.ACTION_DOWN, keyCode),
                )
            }
            waitForIdle()
        }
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

    /** Poll from the TEST thread so the DataStore writer is never blocked. */
    fun awaitNight(expected: Boolean, nightIsOn: () -> Boolean) {
        repeat(100) {
            browser.withCompose { waitForIdle() }
            if (nightIsOn() == expected) return
            Thread.sleep(20)
        }
        assertEquals("night mode never reached $expected", expected, nightIsOn())
    }

    /** Preserve the original two idle pumps around the 200 ms settling pause. */
    fun settleAfterPound() {
        browser.withCompose { waitForIdle() }
        Thread.sleep(200)
        browser.withCompose { waitForIdle() }
    }

    fun recreateActivity() {
        browser.withCompose {
            activityRule.scenario.recreate()
            waitForIdle()
        }
    }

    fun clickEmptyFieldDownHint() {
        browser.withCompose {
            onNodeWithTag("hint-▼").performClick()
            waitForIdle()
        }
    }

    fun selectFieldTextAtStart() {
        browser.withCompose {
            onNode(hasSetTextAction()).performTextInputSelection(TextRange(0))
            waitForIdle()
        }
    }

    fun assertHintTagDisplayed(tag: String) {
        browser.withCompose {
            onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    fun assertHintTagDoesNotExist(tag: String) {
        browser.withCompose {
            onNodeWithTag(tag).assertDoesNotExist()
        }
    }

    fun assertResultsFocused() {
        browser.withCompose {
            onNodeWithTag("address-results").assertIsFocused()
        }
    }

    fun awaitFirstListRow() {
        browser.withCompose {
            waitUntil(15_000) {
                onAllNodesWithText("1 ", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }
}
