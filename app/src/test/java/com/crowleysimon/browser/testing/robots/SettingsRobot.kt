package com.crowleysimon.browser.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.FlowTestBase

class SettingsRobot(private val flow: FlowTestBase) {

    fun open() = flow.home.openSettings()

    fun downToRow(indexFromEngine: Int) {
        repeat(indexFromEngine) { flow.key(KeyEvent.KEYCODE_DPAD_DOWN) }
    }

    fun openUpdateBlocklist() {
        open()
        // Rows: 0 engine, 1 text zoom, 2 page zoom, 3 blocking, 4 update blocklist.
        downToRow(4)
        flow.composeRule.onNodeWithText("5 ${flow.str(R.string.settings_update_blocklist)}")
            .assertIsDisplayed()
    }

    fun openLicences() {
        open()
        downToRow(8)
        flow.key(KeyEvent.KEYCODE_DPAD_CENTER)
        flow.awaitText(flow.str(R.string.licences_title))
    }

    fun backToHome() {
        flow.key(KeyEvent.KEYCODE_BACK)
        flow.key(KeyEvent.KEYCODE_BACK)
        flow.home.awaitShown()
    }
}
