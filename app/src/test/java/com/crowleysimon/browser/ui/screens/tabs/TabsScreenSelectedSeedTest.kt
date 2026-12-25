package com.crowleysimon.browser.ui.screens.tabs

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.testing.robots.legacycomponents.TabsScreenRobot
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TabsScreenSelectedSeedTest {
    @get:Rule
    val tabs = TabsScreenRobot()

    @Test
    fun seedsSelectedToActiveTabOnFirstEntry() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Tabs)

        // Render while tabs are still empty so `selected` cannot be seeded from
        // an already-loaded state; the rows then load and the entry must seed
        // `selected` to the active tab.
        tabs.show(viewModel, controller)

        tabManager.openTab("https://one.example/")
        tabManager.updateActiveTab(title = "First Page")
        tabManager.openTab("https://two.example/")
        tabManager.updateActiveTab(title = "Second Page")
        tabs.waitForIdle()

        tabs.assertSecondPageSelected()

        // Pound must close the active (second) tab, not row 0.
        tabs.closeActiveTab(controller)
        tabs.waitForIdle()

        assertEquals(1, tabManager.state.value.count)
        assertEquals("tab-1", tabManager.state.value.tabs.single().id)
    }


}
