package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import kotlinx.coroutines.flow.MutableStateFlow

class FlowCollectRobot : LegacyScreenTestHarness() {
    fun show(flow: MutableStateFlow<String>) {
        setContent {
            val value by flow.collectAsState()
            Text(value)
        }
        waitForIdle()
    }

    fun assertInitialValue() = withCompose {
        onNodeWithText("initial").assertExists()
    }

    fun assertUpdatedValue() = withCompose {
        onNodeWithText("updated").assertExists()
    }
}
