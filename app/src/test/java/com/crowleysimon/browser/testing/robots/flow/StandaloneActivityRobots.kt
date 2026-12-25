package com.crowleysimon.browser.testing.robots.flow

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.browser.MainActivity
import com.crowleysimon.browser.testing.dispatchKey
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import com.crowleysimon.browser.testing.robots.LegacyBrowserAppRobot

/**
 * Real activity and intentional legacy dialog-window dispatch. Do not replace
 * this with v2: only this generation reaches the legacy dialog's focus window.
 */
class DialogKeysRobot : LegacyBrowserAppRobot() {
    fun awaitText(text: String, timeoutMillis: Long = 15_000, substring: Boolean = false) {
        waitUntil(timeoutMillis) {
            withCompose {
                onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    fun press(keyCode: Int) {
        runOnUiThread {
            activity.dispatchKey(keyCode)
        }
        waitForIdle()
    }

    fun assertFocused(text: String) = withCompose {
        onNodeWithText(text).assertIsFocused()
    }

    fun assertDialogDisplayed(text: String) = withCompose {
        onNodeWithText(text).assertIsDisplayed()
    }

    /** Legacy focus-window injection, not a synthetic activity key rewrite. */
    private fun pressKeyOnDialog(text: String, key: Key) = withCompose {
        onNodeWithText(text).performKeyInput { pressKey(key) }
    }

    fun pressRightOnDialog(text: String) = pressKeyOnDialog(text, Key.DirectionRight)

    fun pressLeftOnDialog(text: String) = pressKeyOnDialog(text, Key.DirectionLeft)

    fun pressCenterOnDialog(text: String) = pressKeyOnDialog(text, Key.DirectionCenter)

    fun pressCallOnDialog(text: String) = pressKeyOnDialog(text, Key.Call)

    fun assertTitleGone(text: String) = withCompose {
        onAllNodesWithText(text).assertCountEquals(0)
    }

    fun assertNoSelectedRowsBehindDialog() = withCompose {
        onAllNodes(isSelected()).assertCountEquals(0)
    }
}

/** Robolectric launches MainActivity; this is the original v2 empty observer. */
class ActivityRecreationRobot : com.crowleysimon.browser.testing.robots.EmptyComposeTestHarness() {
    fun awaitText(text: String) = withCompose {
        waitUntilExactlyOneExists(hasText(text), 5_000)
    }

    fun assertFieldFocused() = withCompose {
        onNode(hasSetTextAction()).assertIsFocused()
    }

    fun assertSelectedText(text: String) = withCompose {
        onNodeWithText(text).assertIsSelected()
    }
}

/** Real MainActivity instances launched by incoming intents; legacy is intentional. */
class ExternalIntentRobot : com.crowleysimon.browser.testing.robots.LegacyEmptyComposeTestHarness() {
    private fun pump() {
        shadowOf(Looper.getMainLooper()).idle()
        waitForIdle()
    }

    fun launchMainActivity(intent: Intent): ActivityController<MainActivity> {
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        pump()
        return controller
    }

    fun receiveNewIntent(controller: ActivityController<MainActivity>, intent: Intent) {
        controller.newIntent(intent)
        pump()
    }

    fun dispatchKey(activity: MainActivity, keyCode: Int) {
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        pump()
    }

    fun receivePageCallback(activity: MainActivity, callback: () -> Unit) {
        activity.runOnUiThread(callback)
        pump()
    }

    fun assertPageDisplayed(url: String) = withCompose {
        onNodeWithText(url).assertIsDisplayed()
    }

    fun assertPageMoreRowsDisplayed() = withCompose {
        onNodeWithText("1 Share page").assertIsDisplayed()
        onNodeWithText("2 Save article to Notes").assertIsDisplayed()
        onNodeWithText("3 Subscribe: News RSS").assertIsDisplayed()
    }
}
