package com.crowleysimon.browser.ui.components

import com.crowleysimon.browser.testing.robots.v2screens.DpadListRobot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DpadListNumberTest {
    @get:Rule
    val dpadList = DpadListRobot()

    @Test
    fun `number keys confirm only the numbered items`() {
        val confirmed = mutableListOf<String>()
        dpadList.showNumberedItems(onConfirm = { confirmed += it })

        dpadList.pressOne()
        dpadList.pressTwo()
        dpadList.pressThree()

        assertEquals(listOf("one", "two"), confirmed)
    }
}
