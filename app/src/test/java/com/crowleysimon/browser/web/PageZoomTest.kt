package com.crowleysimon.browser.web

import org.junit.Assert.assertEquals
import org.junit.Test

class PageZoomTest {
    @Test
    fun factor_isNewPercentOverPreviousPercent() {
        assertEquals(1.05f, PageZoom.factor(100, 105), 0.0001f)
        assertEquals(100f / 105f, PageZoom.factor(105, 100), 0.0001f)
    }
}
