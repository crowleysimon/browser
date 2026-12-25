package com.crowleysimon.browser.ui

import com.crowleysimon.browser.testing.robots.legacycomponents.FlowCollectRobot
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
    val flowScreen = FlowCollectRobot()

    @Test
    fun stateFlow_writeReachesUi() {
        val flow = MutableStateFlow("initial")
        flowScreen.show(flow)
        flowScreen.assertInitialValue()
        flow.value = "updated"
        flowScreen.waitForIdle()
        flowScreen.assertUpdatedValue()
        assertEquals("updated", flow.value)
    }
}
