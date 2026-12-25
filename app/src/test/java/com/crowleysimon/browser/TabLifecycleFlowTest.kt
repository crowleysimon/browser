package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.robots.flow.tablifecycle.TabLifecycleFlowRobot
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Advanced multi-tab lifecycle journeys over the real MainActivity, Hilt graph,
 * Room database, TabManager and live WebView: background tabs from link mode,
 * creating tabs from empty/populated Tabs switcher, closing inactive vs active
 * tabs with Back-stack alignment, 3-tab wraparound cycling, and held-key guards.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class TabLifecycleFlowTest : FlowTestBase() {

    private val tabLifecycle = TabLifecycleFlowRobot(browser)

    @Inject
    lateinit var tabManager: TabManager

    private fun pressBack() = tabLifecycle.pressBack()

    private fun openFirstTab(
        url: String = "https://one.example/",
        title: String = "Alpha",
    ): WebView {
        history(url, title, 1_000L)
        awaitText("1 $title")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(url))
        val webView = browser.activity.liveWebView()
        browser.assertTextDisplayed(url)
        return webView
    }

    private fun openNewTabViaNine(domain: String) {
        key(KeyEvent.KEYCODE_9)
        awaitText(str(R.string.address_hint))
        tabLifecycle.enterAddress(domain)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://$domain"))
    }

    private fun deliverLinks(webView: WebView, vararg hrefs: String) {
        val shadow = shadowOf(webView)
        assertTrue(
            "5 on a page must evaluate the link-collection script",
            shadow.lastEvaluatedJavascript.contains("data-keypad-link"),
        )
        val callback = shadow.lastEvaluatedJavascriptCallback
        assertNotNull("link mode must install a result callback", callback)
        val array = JSONArray()
        hrefs.forEach { array.put(it) }
        browser.runOnUiThread {
            callback!!.onReceiveValue(JSONObject.quote(array.toString()))
        }
        browser.waitForIdle()
    }

    @Test
    fun zeroInLinkModeOpensSelectedLinkInBackgroundTabAndLeavesCurrentTabActive() {
        val webView = openFirstTab()
        val firstLink = "https://first-link.example/"
        val secondLink = "https://second-link.example/post"

        key(KeyEvent.KEYCODE_5)
        deliverLinks(webView, firstLink, secondLink)
        browser.assertTextDisplayed(firstLink)

        // Move to the second link and press 0 to open it in a background tab.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        browser.assertTextDisplayed(secondLink)
        key(KeyEvent.KEYCODE_0)

        // Current tab stays active, tab count is 2, link mode exits, and the
        // strip confirms the background tab.
        assertTop(Screen.Browse("https://one.example/"))
        assertEquals(2, tabManager.state.value.count)
        assertEquals("https://one.example/", tabManager.state.value.activeTab?.url)
        awaitText(str(R.string.browse_opened_in_new_tab))
        browser.assertTextDisplayed("Tab 1/2")
        browser.assertTextDisplayed(str(R.string.hint_address))

        // Cycling forward with 6 switches to the background tab and loads it.
        key(KeyEvent.KEYCODE_6)
        assertTop(Screen.Browse(secondLink))
        browser.assertTextDisplayed("Tab 2/2")
        assertEquals(secondLink, shadowOf(browser.activity.liveWebView()).lastLoadedUrl)
    }

    @Test
    fun insecureHttpLinksAreFilteredOutByLinkModeWithoutOpeningTab() {
        val webView = openFirstTab()
        val insecure = "http://insecure-link.example/"

        key(KeyEvent.KEYCODE_5)
        deliverLinks(webView, insecure)

        // LinkMode filters out non-HTTPS hrefs, exits link mode, and shows the
        // empty-links message without opening a tab.
        awaitText(str(R.string.browse_links_empty))
        assertEquals(1, tabManager.state.value.count)
        assertEquals("https://one.example/", tabManager.state.value.activeTab?.url)
    }

    @Test
    fun starOnEmptyTabsSwitcherAndCallOnPopulatedSwitcherOpenNewTabs() {
        openFirstTab()

        // Open Tabs and close the only tab to reach the empty state.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        key(KeyEvent.KEYCODE_POUND)
        awaitText(str(R.string.tabs_empty))
        assertEquals(0, tabManager.state.value.count)

        // `*` on empty Tabs opens Address in new-tab mode and creates a fresh tab.
        key(KeyEvent.KEYCODE_STAR)
        assertTop(Screen.Address)
        awaitText(str(R.string.address_hint))
        tabLifecycle.enterAddress("fresh.example")
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://fresh.example"))
        assertEquals(1, tabManager.state.value.count)

        // Open Tabs again and use Call to open a second tab.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        key(KeyEvent.KEYCODE_CALL)
        assertTop(Screen.Address)
        awaitText(str(R.string.address_hint))
        tabLifecycle.enterAddress("second.example")
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://second.example"))
        assertEquals(2, tabManager.state.value.count)
        browser.assertTextDisplayed("Tab 2/2")
    }

    @Test
    fun closingInactiveVsActiveTabInSwitcherUpdatesUnderlyingBrowseStack() {
        openFirstTab()
        openNewTabViaNine("two.example")
        openNewTabViaNine("three.example")
        assertEquals(3, tabManager.state.value.count)

        // Switch to middle tab (Tab 2/3).
        key(KeyEvent.KEYCODE_4)
        assertTop(Screen.Browse("https://two.example"))
        browser.assertTextDisplayed("Tab 2/3")

        // Open Tabs: active tab (two.example) is selected. Move down to inactive
        // tab 3 and close it with `#`.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        tabLifecycle.assertTabRowSelected("2 two.example")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        tabLifecycle.assertTabRowSelected("3 three.example")
        key(KeyEvent.KEYCODE_POUND)

        assertEquals(2, tabManager.state.value.count)
        assertEquals("https://two.example", tabManager.state.value.activeTab?.url)

        // Back returns to Browse still on two.example (now Tab 2/2).
        pressBack()
        assertTop(Screen.Browse("https://two.example"))
        browser.assertTextDisplayed("Tab 2/2")

        // Open Tabs again, close the active tab (two.example) with `#`.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        tabLifecycle.assertTabRowSelected("2 two.example")
        key(KeyEvent.KEYCODE_POUND)

        assertEquals(1, tabManager.state.value.count)
        assertEquals("https://one.example/", tabManager.state.value.activeTab?.url)

        // Back unwinds to the updated Browse entry showing the surviving tab.
        pressBack()
        assertTop(Screen.Browse("https://one.example/"))
        assertEquals(
            "https://one.example/",
            shadowOf(browser.activity.liveWebView()).lastLoadedUrl,
        )
    }

    @Test
    fun threeTabCyclingWrapsAroundAndHeldTabKeysActOnce() {
        openFirstTab()
        openNewTabViaNine("two.example")
        openNewTabViaNine("three.example")
        browser.assertTextDisplayed("Tab 3/3")

        // 6 wraps from Tab 3/3 -> Tab 1/3.
        key(KeyEvent.KEYCODE_6)
        assertTop(Screen.Browse("https://one.example/"))
        browser.assertTextDisplayed("Tab 1/3")

        // 4 wraps backwards from Tab 1/3 -> Tab 3/3.
        key(KeyEvent.KEYCODE_4)
        assertTop(Screen.Browse("https://three.example"))
        browser.assertTextDisplayed("Tab 3/3")

        // Held 6 cycles exactly once (Tab 3/3 -> Tab 1/3), not once per repeat.
        held(KeyEvent.KEYCODE_6, repeats = 3)
        assertTop(Screen.Browse("https://one.example/"))
        browser.assertTextDisplayed("Tab 1/3")

        // Held 0 pushes Tabs exactly once.
        val beforeTabs = stackSize()
        held(KeyEvent.KEYCODE_0, repeats = 3)
        assertTop(Screen.Tabs)
        assertEquals(beforeTabs + 1, stackSize())
        pressBack()
        assertTop(Screen.Browse("https://one.example/"))

        // Held 9 pushes Address exactly once.
        val beforeAddress = stackSize()
        held(KeyEvent.KEYCODE_9, repeats = 3)
        assertTop(Screen.Address)
        assertEquals(beforeAddress + 1, stackSize())
    }
}
