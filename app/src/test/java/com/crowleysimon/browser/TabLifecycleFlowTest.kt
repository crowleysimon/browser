package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.liveWebView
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

    @Inject
    lateinit var tabManager: TabManager

    private fun pressBack() {
        composeRule.activityRule.scenario.onActivity {
            it.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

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
        val webView = composeRule.activity.liveWebView()
        composeRule.onNodeWithText(url).assertIsDisplayed()
        return webView
    }

    private fun openNewTabViaNine(domain: String) {
        key(KeyEvent.KEYCODE_9)
        awaitText(str(R.string.address_hint))
        composeRule.onNode(hasSetTextAction()).performTextInput(domain)
        composeRule.waitForIdle()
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
        composeRule.runOnUiThread {
            callback!!.onReceiveValue(JSONObject.quote(array.toString()))
        }
        composeRule.waitForIdle()
    }

    @Test
    fun zeroInLinkModeOpensSelectedLinkInBackgroundTabAndLeavesCurrentTabActive() {
        val webView = openFirstTab()
        val firstLink = "https://first-link.example/"
        val secondLink = "https://second-link.example/post"

        key(KeyEvent.KEYCODE_5)
        deliverLinks(webView, firstLink, secondLink)
        composeRule.onNodeWithText(firstLink).assertIsDisplayed()

        // Move to the second link and press 0 to open it in a background tab.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithText(secondLink).assertIsDisplayed()
        key(KeyEvent.KEYCODE_0)

        // Current tab stays active, tab count is 2, link mode exits, and the
        // strip confirms the background tab.
        assertTop(Screen.Browse("https://one.example/"))
        assertEquals(2, tabManager.state.value.count)
        assertEquals("https://one.example/", tabManager.state.value.activeTab?.url)
        awaitText(str(R.string.browse_opened_in_new_tab))
        composeRule.onNodeWithText("Tab 1/2").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.hint_address)).assertIsDisplayed()

        // Cycling forward with 6 switches to the background tab and loads it.
        key(KeyEvent.KEYCODE_6)
        assertTop(Screen.Browse(secondLink))
        composeRule.onNodeWithText("Tab 2/2").assertIsDisplayed()
        assertEquals(secondLink, shadowOf(composeRule.activity.liveWebView()).lastLoadedUrl)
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
        composeRule.onNode(hasSetTextAction()).performTextInput("fresh.example")
        composeRule.waitForIdle()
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
        composeRule.onNode(hasSetTextAction()).performTextInput("second.example")
        composeRule.waitForIdle()
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://second.example"))
        assertEquals(2, tabManager.state.value.count)
        composeRule.onNodeWithText("Tab 2/2").assertIsDisplayed()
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
        composeRule.onNodeWithText("Tab 2/3").assertIsDisplayed()

        // Open Tabs: active tab (two.example) is selected. Move down to inactive
        // tab 3 and close it with `#`.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        composeRule.onNodeWithText("2 two.example").assertIsSelected()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithText("3 three.example").assertIsSelected()
        key(KeyEvent.KEYCODE_POUND)

        assertEquals(2, tabManager.state.value.count)
        assertEquals("https://two.example", tabManager.state.value.activeTab?.url)

        // Back returns to Browse still on two.example (now Tab 2/2).
        pressBack()
        assertTop(Screen.Browse("https://two.example"))
        composeRule.onNodeWithText("Tab 2/2").assertIsDisplayed()

        // Open Tabs again, close the active tab (two.example) with `#`.
        key(KeyEvent.KEYCODE_0)
        assertTop(Screen.Tabs)
        awaitText(str(R.string.tabs_title))
        composeRule.onNodeWithText("2 two.example").assertIsSelected()
        key(KeyEvent.KEYCODE_POUND)

        assertEquals(1, tabManager.state.value.count)
        assertEquals("https://one.example/", tabManager.state.value.activeTab?.url)

        // Back unwinds to the updated Browse entry showing the surviving tab.
        pressBack()
        assertTop(Screen.Browse("https://one.example/"))
        assertEquals(
            "https://one.example/",
            shadowOf(composeRule.activity.liveWebView()).lastLoadedUrl,
        )
    }

    @Test
    fun threeTabCyclingWrapsAroundAndHeldTabKeysActOnce() {
        openFirstTab()
        openNewTabViaNine("two.example")
        openNewTabViaNine("three.example")
        composeRule.onNodeWithText("Tab 3/3").assertIsDisplayed()

        // 6 wraps from Tab 3/3 -> Tab 1/3.
        key(KeyEvent.KEYCODE_6)
        assertTop(Screen.Browse("https://one.example/"))
        composeRule.onNodeWithText("Tab 1/3").assertIsDisplayed()

        // 4 wraps backwards from Tab 1/3 -> Tab 3/3.
        key(KeyEvent.KEYCODE_4)
        assertTop(Screen.Browse("https://three.example"))
        composeRule.onNodeWithText("Tab 3/3").assertIsDisplayed()

        // Held 6 cycles exactly once (Tab 3/3 -> Tab 1/3), not once per repeat.
        held(KeyEvent.KEYCODE_6, repeats = 3)
        assertTop(Screen.Browse("https://one.example/"))
        composeRule.onNodeWithText("Tab 1/3").assertIsDisplayed()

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
