package com.crowleysimon.browser

import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.flow.tabs.TabsFlowRobot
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

    private val tabs = TabsFlowRobot(browser)

    @Inject
    lateinit var tabManager: TabManager

    private fun openFirstTab(url: String = "https://one.example/", title: String = "Alpha") {
        history(url, title, 1_000L)
        awaitText("1 $title")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(url))
        browser.assertTextDisplayed(url)
    }

    @Test
    fun nineOnBrowseOpensANewTabAndFourSixCycleBetweenTabs() {
        openFirstTab()

        // 9 on Browse opens Address in new-tab mode.
        key(KeyEvent.KEYCODE_9)
        awaitText(str(R.string.address_hint))
        tabs.enterAddress("two.example")
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://two.example"))
        assertEquals(2, tabManager.state.value.count)
        browser.assertTextDisplayed("Tab 2/2")
        assertEquals("https://two.example", shadowOf(browser.activity.liveWebView()).lastLoadedUrl)

        // 4 cycles to the previous tab (Tab 1/2).
        key(KeyEvent.KEYCODE_4)
        assertTop(Screen.Browse("https://one.example/"))
        browser.assertTextDisplayed("Tab 1/2")

        // 6 cycles forward again (Tab 2/2).
        key(KeyEvent.KEYCODE_6)
        assertTop(Screen.Browse("https://two.example"))
        browser.assertTextDisplayed("Tab 2/2")
    }

    @Test
    fun zeroOpensTabsSwitcherWhereDigitsSwitchAndPoundCloses() {
        openFirstTab()

        // Open a second tab via 9 -> Address.
        key(KeyEvent.KEYCODE_9)
        awaitText(str(R.string.address_hint))
        tabs.enterAddress("two.example")
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://two.example"))

        // 0 opens the Tabs switcher.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        tabs.assertOpenTabsCount(2)
        browser.assertTextDisplayed("1 one.example")
        browser.assertTextDisplayed("2 two.example")

        // Pressing 1 switches back to the first tab.
        key(KeyEvent.KEYCODE_1)
        assertTop(Screen.Browse("https://one.example/"))
        browser.assertTextDisplayed("Tab 1/2")

        // Open Tabs again. The switcher is player-like: a fresh entry selects
        // the active tab (one), not the row remembered from the last visit
        // (two), so # closes the tab the user is actually on.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        tabs.assertTabRowSelected("1 one.example")
        key(KeyEvent.KEYCODE_POUND)

        assertEquals(1, tabManager.state.value.count)
        tabs.assertOpenTabsCount(1)
        browser.assertTextDisplayed("1 two.example")

        // Closing the last tab shows the empty state, and Back lands on Home.
        key(KeyEvent.KEYCODE_POUND)
        assertEquals(0, tabManager.state.value.count)
        browser.assertTextDisplayed(str(R.string.tabs_empty))

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        awaitText(str(R.string.app_name))
    }

    @Test
    fun homeShowsTabsHintWhenTabsAreOpenAndZeroOpensSwitcher() {
        openFirstTab()

        key(KeyEvent.KEYCODE_BACK)
        assertTop(Screen.Home)
        awaitText(str(R.string.app_name))
        browser.assertTextDisplayed("Tabs (1)")

        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        browser.assertTextDisplayed("1 one.example")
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
