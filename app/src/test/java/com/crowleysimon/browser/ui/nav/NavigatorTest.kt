package com.crowleysimon.browser.ui.nav

import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigatorTest {
    @Test
    fun replace_keepsOtherEntries() {
        val navigator = Navigator()
        navigator.push(Screen.Browse("https://old.com"))
        navigator.push(Screen.Address)
        navigator.replace(1, Screen.Browse("https://new.com"))
        navigator.pop()
        assertTrue(navigator.top is Screen.Browse)
        navigator.pop()
        assertTrue(navigator.top is Screen.Home)
    }

    @Test
    fun pop_recordsOnlyTheScreensThatMustStartFreshOnRePush() {
        val navigator = Navigator()

        navigator.push(Screen.More(HomeFilter.RECENTS, null))
        navigator.pop()
        assertEquals(listOf("more"), navigator.poppedKeys.toList())

        // Settings is meant to keep its focus memory across a pop.
        navigator.push(Screen.Settings)
        navigator.pop()
        assertEquals(listOf("more"), navigator.poppedKeys.toList())

        navigator.push(Screen.Tabs)
        navigator.pop()
        assertEquals(listOf("more", "tabs"), navigator.poppedKeys.toList())
    }

    @Test
    fun savedState_restoresTheWholeStackAndEveryScreenArgument() {
        val navigator = Navigator()
        navigator.push(Screen.More(HomeFilter.BOOKMARKS, "https://saved.example/"))
        navigator.push(Screen.Bookmarks)
        navigator.push(Screen.History)
        navigator.push(Screen.Settings)
        navigator.push(Screen.Licences)
        navigator.push(Screen.Browse("https://page.example/"))
        navigator.pushAddress("https://bad.example/")

        val saved = Bundle()
        navigator.saveState(saved)

        val restored = Navigator()
        restored.restoreState(saved)

        assertEquals(navigator.stack.toList(), restored.stack.toList())
        assertEquals(navigator.topEntryToken, restored.topEntryToken)
    }

    @Test
    fun restoredNavigator_continuesTheEntryTokenSequenceAndPrefill() {
        val navigator = Navigator()
        navigator.push(Screen.More(HomeFilter.RECENTS, null))
        navigator.pushAddress("https://bad.example/")
        val saved = Bundle()
        navigator.saveState(saved)

        val restored = Navigator()
        restored.restoreState(saved)
        val restoredTopToken = restored.topEntryToken

        restored.push(Screen.Settings)

        assertNotEquals(restoredTopToken, restored.topEntryToken)
        assertEquals("https://bad.example/", restored.consumeAddressPrefill())
    }

    @Test
    fun missingSavedState_leavesTheNavigatorAtHome() {
        val navigator = Navigator()

        navigator.restoreState(Bundle())

        assertEquals(listOf(Screen.Home), navigator.stack.toList())
    }
}
