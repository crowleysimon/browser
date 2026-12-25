package com.crowleysimon.browser.ui.screens.tabs

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.testing.robots.legacycomponents.TabsScreenRobot
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TabsScreenRenderTest {
    @get:Rule
    val tabs = TabsScreenRobot()

    @Test
    fun emptyState_showsEmptyCopyAndNewTabHint() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Tabs)

        tabs.show(viewModel, controller)

        tabs.assertEmptyState()
    }

    @Test
    fun listsOpenTabsAndSupportsSwitchingAndClosing() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val first = tabManager.openTab("https://one.example/")
        tabManager.updateActiveTab(title = "First Page")
        tabManager.openTab("https://two.example/")
        tabManager.updateActiveTab(title = "Second Page")
        tabManager.switchTo(first.id)

        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Browse(first.url))
        navigator.push(Screen.Tabs)

        tabs.show(viewModel, controller)

        tabs.assertOpenTabsAndCurrentBadge()

        // Pound closes the focused tab (tab 1) and activates tab 2.
        tabs.closeFocusedTab(controller)
        tabs.waitForIdle()

        assertEquals(1, tabManager.state.value.count)
        tabs.assertOnlySecondPageRemains()

        // Tapping the remaining tab switches Browse to it.
        tabs.clickSecondPage()
        tabs.waitForIdle()

        assertEquals(Screen.Browse("https://two.example/"), navigator.top)
    }

    @Test
    fun starOpensAddressInNewTabMode() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Tabs)

        tabs.show(viewModel, controller)

        tabs.openAddressInNewTabMode(controller)
        tabs.waitForIdle()

        assertEquals(Screen.Address, navigator.top)
        assertTrue(navigator.consumeAddressNewTab())
    }
}
