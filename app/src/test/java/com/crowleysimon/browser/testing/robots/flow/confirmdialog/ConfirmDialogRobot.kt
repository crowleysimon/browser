package com.crowleysimon.browser.testing.robots.flow.confirmdialog

import android.view.KeyEvent
import com.crowleysimon.browser.testing.dispatchKey
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Dialog lifecycle and same-frame input over the flow's real activity. */
class ConfirmDialogRobot(private val browser: BrowserFlowRobot) {
    fun requestClearHistoryWithImmediateCall() {
        browser.runOnUiThread {
            browser.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER)
            browser.activity.dispatchKey(KeyEvent.KEYCODE_CALL)
        }
        browser.waitForIdle()
    }

    fun recreateActivity() {
        browser.recreateActivity()
        browser.waitForIdle()
    }
}
