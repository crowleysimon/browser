package com.crowleysimon.browser.testing.robots

import android.view.KeyEvent
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.Screen

class TabsRobot(private val flow: FlowTestBase) {

    fun openSwitcher() {
        flow.key(KeyEvent.KEYCODE_0)
        flow.assertTop(Screen.Tabs)
        flow.awaitText(flow.str(R.string.tabs_title))
    }

    fun closeSelectedTab() = flow.key(KeyEvent.KEYCODE_POUND)

    fun cyclePrevious() = flow.key(KeyEvent.KEYCODE_4)

    fun cycleNext() = flow.key(KeyEvent.KEYCODE_6)

    fun openNewTabViaNine(domain: String) {
        flow.address.enterAddress(
            domain,
            openKey = KeyEvent.KEYCODE_9,
            expectedDestination = Screen.Browse("https://$domain"),
        )
    }
}
