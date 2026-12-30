package com.crowleysimon.browser

import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * End-to-end multi-tab flows over the real MainActivity, Hilt graph, Room
 * database and TabManager, driven through hardware key dispatch.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class TabsFlowTest : FlowTestBase() {

    @Inject
    lateinit var tabManager: TabManager

    private fun openFirstTab(url: String = "https://one.example/", title: String = "Alpha") {
        home.openFirstRecent(url, title)
    }

    @Test
    fun nineOnBrowseOpensANewTabAndFourSixCycleBetweenTabs() {
        openFirstTab()

        // 9 on Browse opens Address in new-tab mode.
        tabs.openNewTabViaNine("two.example")
        assertEquals(2, tabManager.state.value.count)
        composeRule.onNodeWithText("Tab 2/2").assertIsDisplayed()
        assertEquals("https://two.example", shadowOf(browse.webView()).lastLoadedUrl)

        // 4 cycles to the previous tab (Tab 1/2).
        tabs.cyclePrevious()
        assertTop(Screen.Browse("https://one.example/"))
        composeRule.onNodeWithText("Tab 1/2").assertIsDisplayed()

        // 6 cycles forward again (Tab 2/2).
        tabs.cycleNext()
        assertTop(Screen.Browse("https://two.example"))
        composeRule.onNodeWithText("Tab 2/2").assertIsDisplayed()
    }

    @Test
    fun zeroOpensTabsSwitcherWhereDigitsSwitchAndPoundCloses() {
        openFirstTab()

        // Open a second tab via 9 -> Address.
        tabs.openNewTabViaNine("two.example")

        // 0 opens the Tabs switcher.
        tabs.openSwitcher()
        composeRule.onNodeWithText("2 open", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 one.example").assertIsDisplayed()
        composeRule.onNodeWithText("2 two.example").assertIsDisplayed()

        // Pressing 1 switches back to the first tab.
        key(KeyEvent.KEYCODE_1)
        assertTop(Screen.Browse("https://one.example/"))
        composeRule.onNodeWithText("Tab 1/2").assertIsDisplayed()

        // Open Tabs again. The switcher is player-like: a fresh entry selects
        // the active tab (one), not the row remembered from the last visit
        // (two), so # closes the tab the user is actually on.
        tabs.openSwitcher()
        composeRule.onNodeWithText("1 one.example").assertIsSelected()
        tabs.closeSelectedTab()

        assertEquals(1, tabManager.state.value.count)
        composeRule.onNodeWithText("1 open", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 two.example").assertIsDisplayed()

        // Closing the last tab shows the empty state, and Back lands on Home.
        tabs.closeSelectedTab()
        assertEquals(0, tabManager.state.value.count)
        composeRule.onNodeWithText(str(R.string.tabs_empty)).assertIsDisplayed()

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        home.awaitShown()
    }

    @Test
    fun homeShowsTabsHintWhenTabsAreOpenAndZeroOpensSwitcher() {
        openFirstTab()

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        home.awaitShown()
        composeRule.onNodeWithText("Tabs (1)").assertIsDisplayed()

        tabs.openSwitcher()
        composeRule.onNodeWithText("1 one.example").assertIsDisplayed()
    }

    @Test
    fun openTabsSurviveProcessDeath() {
        val first = tabManager.openTab("https://one.example/")
        tabManager.updateActiveTab(title = "One")
        tabManager.openTab("https://two.example/")
        tabManager.updateActiveTab(title = "Two")
        tabManager.switchTo(first.id)
        navigator.push(Screen.Browse(first.url))
        navigator.push(Screen.Tabs)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()

        val saved = Bundle()
        controller.saveInstanceState(saved)
        controller.pause().stop().destroy()

        // Simulate a fresh process clearing the singletons.
        tabManager.closeAllTabs()
        while (navigator.stack.size > 1) navigator.pop()
        assertEquals(0, tabManager.state.value.count)

        val recreated = Robolectric.buildActivity(MainActivity::class.java)
            .create(saved)
            .start()
            .resume()
            .visible()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(Screen.Tabs, navigator.top)
        assertEquals(2, tabManager.state.value.count)
        assertEquals(first.id, tabManager.state.value.activeTabId)
        recreated.destroy()
    }
}
