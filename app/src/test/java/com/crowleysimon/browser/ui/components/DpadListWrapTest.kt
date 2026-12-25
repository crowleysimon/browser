package com.crowleysimon.browser.ui.components

import com.crowleysimon.browser.testing.robots.v2screens.DpadListRobot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DpadListWrapTest {
    @get:Rule
    val dpadList = DpadListRobot()

    private fun setList(
        items: List<String>,
        wrapUp: Boolean = true,
        selectable: (String) -> Boolean = { true },
    ) {
        dpadList.setWrappingList(items, wrapUp, selectable)
    }

    private fun pressDown() {
        dpadList.pressDown()
    }

    private fun pressUp() {
        dpadList.pressUp()
    }

    @Test
    fun `down at the last row wraps to the first`() {
        setList(listOf("a", "b", "c"))

        pressDown()
        pressDown()
        pressDown()

        dpadList.assertTextDisplayed("a focused")
    }

    @Test
    fun `up at the first row wraps to the last`() {
        setList(listOf("a", "b", "c"))

        pressUp()

        dpadList.assertTextDisplayed("c focused")
    }

    @Test
    fun `up at the first row does not wrap when wrapUp is false`() {
        setList(listOf("a", "b", "c"), wrapUp = false)

        pressUp()

        dpadList.assertTextDisplayed("a focused")
        dpadList.assertTextDoesNotExist("c focused")
    }

    @Test
    fun `down wraps past a non-selectable last row`() {
        setList(listOf("a", "b", "c"), selectable = { it != "c" })

        pressDown()
        pressDown()

        dpadList.assertTextDisplayed("a focused")
    }

    @Test
    fun `up wraps past a non-selectable first row`() {
        setList(listOf("a", "b", "c"), selectable = { it != "a" })

        pressUp()

        dpadList.assertTextDisplayed("c focused")
    }

    @Test
    fun `a single row list does not crash on wrap`() {
        setList(listOf("a"))

        pressDown()
        pressUp()

        dpadList.assertTextDisplayed("a focused")
    }

    @Test
    fun `an empty list does not crash on wrap`() {
        setList(emptyList())

        pressDown()
        pressUp()
    }
}
