package com.crowleysimon.browser.testing.robots.flow.homenavigation

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot

/** Home/address focus waits that are specific to the navigation flow. */
class HomeNavigationFlowRobot(private val browser: BrowserFlowRobot) {
    fun enterAddressText(text: String) {
        browser.withCompose {
            onNode(hasSetTextAction()).performTextInput(text)
        }
    }

    fun awaitAddressFocused() {
        val address = browser.activity.getString(R.string.home_address)
        browser.withCompose {
            waitUntilExactlyOneExists(hasText(address) and isFocused(), 5_000)
        }
    }

    fun awaitAddressSelected() {
        val address = browser.activity.getString(R.string.home_address)
        browser.withCompose {
            waitUntilExactlyOneExists(hasText(address) and isSelected(), 5_000)
        }
    }

    fun awaitRowSelected(text: String) {
        browser.withCompose {
            waitUntilExactlyOneExists(hasText(text) and isSelected(), 5_000)
        }
    }

    fun activityLifecycleState(): Lifecycle.State = browser.activity.lifecycle.currentState
}
