package com.crowleysimon.browser.ui.screens.tabs

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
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
    val compose = createComposeRule()

    private fun twoTabs(tabManager: TabManager): Pair<String, String> {
        val first = tabManager.openTab("https://one.example/")
        tabManager.updateActiveTab(title = "First Page")
        tabManager.openTab("https://two.example/")
        tabManager.updateActiveTab(title = "Second Page")
        return first.id to tabManager.state.value.tabs.last().id
    }

    @Test
    fun seedsSelectedToActiveTabOnFirstEntry() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val (firstId, secondId) = twoTabs(tabManager)
        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Tabs)

        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                TabsScreen(viewModel = viewModel)
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("2 Second Page").assertIsSelected()

        // Pound must close the active (second) tab, not row 0.
        compose.runOnUiThread { controller.handleKey(HardwareKey.Pound) }
        compose.waitForIdle()

        assertEquals(1, tabManager.state.value.count)
        assertEquals(firstId, tabManager.state.value.tabs.single().id)
    }

    @Test
    fun repushEvictsStaleSelectedAndReseedsToActive() {
        val navigator = Navigator()
        val tabManager = TabManager()
        val (firstId, secondId) = twoTabs(tabManager)
        val controller = AppController(navigator)
        val viewModel = TabsViewModel(tabManager, navigator)
        navigator.push(Screen.Tabs)

        compose.setContent {
            val holder = rememberSaveableStateHolder()
            CompositionLocalProvider(LocalAppController provides controller) {
                var previousSize by remember { mutableStateOf(navigator.stack.size) }
                LaunchedEffect(navigator.stack.size) {
                    if (navigator.stack.size < previousSize) {
                        holder.removeState(Screen.Tabs.saveKey())
                    }
                    previousSize = navigator.stack.size
                }
                when (val screen = navigator.stack.last()) {
                    Screen.Tabs -> holder.SaveableStateProvider(screen.saveKey()) {
                        TabsScreen(viewModel = viewModel)
                    }
                    else -> androidx.compose.material3.Text("Home")
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("2 Second Page").assertIsSelected()

        // Pop Tabs, evicting its saved state, then re-push.
        compose.runOnUiThread { navigator.pop() }
        compose.waitForIdle()
        compose.runOnUiThread { navigator.push(Screen.Tabs) }
        compose.waitForIdle()

        // After re-push selected re-seeds to the active tab (row 2), not a
        // stale remembered row.
        compose.onNodeWithText("2 Second Page").assertIsSelected()
    }
}
