package com.crowleysimon.browser.ui.screens.tabs

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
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
    val compose = createComposeRule()

    @Test
    fun emptyState_showsEmptyCopyAndNewTabHint() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Tabs)

        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                TabsScreen(viewModel = viewModel)
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.tabs_empty)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.hint_new_tab)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.hint_close_tab)).assertDoesNotExist()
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

        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                TabsScreen(viewModel = viewModel)
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("1 First Page").assertIsDisplayed()
        compose.onNodeWithText("2 Second Page").assertIsDisplayed()
        compose.onNodeWithText(str(R.string.tabs_current_badge)).assertIsDisplayed()

        // Pound closes the focused tab (tab 1) and activates tab 2.
        compose.runOnUiThread {
            assertTrue(controller.handleKey(HardwareKey.Pound))
        }
        compose.waitForIdle()

        assertEquals(1, tabManager.state.value.count)
        compose.onNodeWithText("1 Second Page").assertIsDisplayed()

        // Tapping the remaining tab switches Browse to it.
        compose.onNodeWithText("1 Second Page").performClick()
        compose.waitForIdle()

        assertEquals(Screen.Browse("https://two.example/"), navigator.top)
    }

    @Test
    fun starOpensAddressInNewTabMode() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Tabs)

        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                TabsScreen(viewModel = viewModel)
            }
        }
        compose.waitForIdle()

        compose.runOnUiThread {
            assertTrue(controller.handleKey(HardwareKey.Star))
        }
        compose.waitForIdle()

        assertEquals(Screen.Address, navigator.top)
        assertTrue(navigator.consumeAddressNewTab())
    }
}
