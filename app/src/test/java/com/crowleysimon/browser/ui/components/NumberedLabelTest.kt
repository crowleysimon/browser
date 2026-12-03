package com.crowleysimon.browser.ui.components

import com.crowleysimon.family.ui.input.numberedLabel

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberedLabelTest {
    @Test
    fun `positions up to nine are prefixed and later positions are not`() {
        assertEquals("1 Play", numberedLabel(0, "Play"))
        assertEquals("9 Search", numberedLabel(8, "Search"))
        assertEquals("Queue", numberedLabel(9, "Queue"))
    }
}
