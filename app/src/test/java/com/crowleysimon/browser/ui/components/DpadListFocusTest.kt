package com.crowleysimon.browser.ui.components

import com.crowleysimon.browser.testing.robots.v2screens.DpadListRobot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DpadListFocusTest {
    @get:Rule
    val dpadList = DpadListRobot()

    private fun setList(autoFocus: Boolean) {
        dpadList.setFocusList(autoFocus)
    }

    @Test
    fun `the selected row is not drawn focused while the list is unfocused`() {
        setList(autoFocus = false)

        dpadList.assertTextDoesNotExist("one focused")
        dpadList.assertTextDisplayed("one")
    }

    @Test
    fun `the selected row is drawn focused once the list has focus`() {
        setList(autoFocus = true)

        dpadList.assertTextDisplayed("one focused")
    }

    @Test
    fun `a stale selected index does not crash on Up`() {
        var selected = 5
        dpadList.showStaleSelection(
            selected = selected,
            onSelectedIndexChange = { selected = it },
        )

        dpadList.pressUp()

        dpadList.waitForIdle()
        assertEquals(1, selected)
    }
}
