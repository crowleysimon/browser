package com.crowleysimon.browser.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Minimal repro: does an external StateFlow write reach the composed UI? */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlowCollectReproTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun stateFlow_writeReachesUi() {
        val flow = MutableStateFlow("initial")
        compose.setContent {
            val value by flow.collectAsState()
            Text(value)
        }
        compose.waitForIdle()
        compose.onNodeWithText("initial").assertExists()
        flow.value = "updated"
        compose.waitForIdle()
        compose.onNodeWithText("updated").assertExists()
        assertEquals("updated", flow.value)
    }
}
