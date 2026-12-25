package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.screens.tabs.TabsScreen
import com.crowleysimon.browser.ui.screens.tabs.TabsViewModel
import org.junit.Assert.assertTrue

class TabsScreenRobot : LegacyScreenTestHarness() {
    fun show(viewModel: TabsViewModel, controller: AppController) {
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                TabsScreen(viewModel = viewModel)
            }
        }
        waitForIdle()
    }

    fun assertEmptyState() = withCompose {
        onNodeWithText(str(R.string.tabs_empty)).assertIsDisplayed()
        onNodeWithText(str(R.string.hint_new_tab)).assertIsDisplayed()
        onNodeWithText(str(R.string.hint_close_tab)).assertDoesNotExist()
    }

    fun assertOpenTabsAndCurrentBadge() = withCompose {
        onNodeWithText("1 First Page").assertIsDisplayed()
        onNodeWithText("2 Second Page").assertIsDisplayed()
        onNodeWithText(str(R.string.tabs_current_badge)).assertIsDisplayed()
    }

    fun closeFocusedTab(controller: AppController) {
        runOnUiThread {
            assertTrue(controller.handleKey(HardwareKey.Pound))
        }
    }

    fun openAddressInNewTabMode(controller: AppController) {
        runOnUiThread {
            assertTrue(controller.handleKey(HardwareKey.Star))
        }
    }

    fun closeActiveTab(controller: AppController) {
        runOnUiThread { controller.handleKey(HardwareKey.Pound) }
    }

    fun assertOnlySecondPageRemains() = withCompose {
        onNodeWithText("1 Second Page").assertIsDisplayed()
    }

    fun clickSecondPage() = withCompose {
        onNodeWithText("1 Second Page").performClick()
    }

    fun assertSecondPageSelected() = withCompose {
        onNodeWithText("2 Second Page").assertIsSelected()
    }
}
