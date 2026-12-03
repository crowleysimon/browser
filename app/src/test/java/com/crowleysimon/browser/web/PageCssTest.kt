package com.crowleysimon.browser.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCssTest {
    @Test
    fun nightOverrideCss_setsColorsWithImportance() {
        val css = PageCss.nightOverrideCss()
        assertTrue(css.contains("#0e1114"))
        assertTrue(css.contains("!important"))
    }

    @Test
    fun injectJs_targetsNightCssStyleElement() {
        val js = PageCss.injectJs(PageCss.nightOverrideCss())
        assertTrue(js.contains("night-css"))
        assertTrue(js.contains("createElement") || js.contains("getElementById"))
    }

    @Test
    fun injectJs_emptyCssRemovesTheStyle() {
        val js = PageCss.injectJs("")
        assertTrue(js.contains("remove"))
        assertFalse(js.contains("#0e1114"))
    }
}
