package com.crowleysimon.browser.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppControllerTest {
    @Test
    fun `hardwareShortcutsEnabled gates every key`() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        var overrideHits = 0
        controller.setKeyOverride(this) { overrideHits++; true }
        controller.hardwareShortcutsEnabled = false

        assertFalse(controller.handleKey(HardwareKey.Call))
        assertFalse(controller.handleKey(HardwareKey.Star))
        assertFalse(controller.handleKey(HardwareKey.Pound))

        assertEquals(0, overrideHits)
        assertEquals(Screen.Home, navigator.top)
    }

    @Test
    fun `star on home pushes more with recents by default`() {
        val navigator = Navigator()
        val controller = AppController(navigator)

        assertTrue(controller.handleKey(HardwareKey.Star))

        assertEquals(Screen.More(HomeFilter.RECENTS, null), navigator.top)
    }

    @Test
    fun `call and star default to false off home`() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        navigator.push(Screen.Bookmarks)

        assertFalse(controller.handleKey(HardwareKey.Call))
        assertFalse(controller.handleKey(HardwareKey.Star))
        assertEquals(Screen.Bookmarks, navigator.top)
    }

    @Test
    fun `the key override takes precedence over screen defaults`() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        val owner = Any()
        var handled: HardwareKey? = null
        controller.setKeyOverride(owner) { key ->
            handled = key
            true
        }

        assertTrue(controller.handleKey(HardwareKey.Star))

        assertEquals(HardwareKey.Star, handled)
        assertEquals(Screen.Home, navigator.top)
    }

    @Test
    fun `clearKeyOverride only clears its own owner`() {
        val navigator = Navigator()
        navigator.push(Screen.Bookmarks)
        val controller = AppController(navigator)
        val owner = Any()
        var hits = 0
        controller.setKeyOverride(owner) { hits++; true }

        controller.clearKeyOverride(Any()) // wrong owner: override survives
        assertTrue(controller.handleKey(HardwareKey.Star))
        assertEquals(1, hits)

        controller.clearKeyOverride(owner) // right owner: override removed
        assertFalse(controller.handleKey(HardwareKey.Star))
        assertEquals(1, hits)
    }

    @Test
    fun `pound delegates to poundHandler`() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        var calls = 0
        controller.poundHandler = {
            calls++
            true
        }

        assertTrue(controller.handleKey(HardwareKey.Pound))
        assertEquals(1, calls)
        assertEquals(Screen.Home, navigator.top)

        controller.poundHandler = null
        assertFalse(controller.handleKey(HardwareKey.Pound))
    }

    @Test
    fun `a pound override beats the pound handler`() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        var poundCalls = 0
        controller.poundHandler = {
            poundCalls++
            true
        }
        val owner = Any()
        var overrideHits = 0
        controller.setKeyOverride(owner) { key ->
            if (key == HardwareKey.Pound) {
                overrideHits++
                true
            } else {
                false
            }
        }

        assertTrue(controller.handleKey(HardwareKey.Pound))

        assertEquals(1, overrideHits)
        assertEquals(0, poundCalls)
    }
}
