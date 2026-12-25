package com.crowleysimon.browser.testing.robots.legacyviewmodels

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.LocalNavigator
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.screens.settings.SettingsKind
import com.crowleysimon.browser.ui.screens.settings.SettingsScreen
import com.crowleysimon.browser.ui.screens.settings.SettingsViewModel

/** The real isolated Settings screen, with every Compose interaction kept out of its tests. */
class SettingsScreenRobot : LegacyScreenTestHarness() {
    fun show(viewModel: SettingsViewModel, navigator: Navigator) {
        val controller = AppController(navigator)
        setContent {
            CompositionLocalProvider(
                LocalNavigator provides navigator,
                LocalAppController provides controller,
            ) {
                SettingsScreen(viewModel = viewModel)
            }
        }
        waitForIdle()
    }

    fun assertDisplayed(text: String) {
        withCompose { onNodeWithText(text).assertIsDisplayed() }
    }

    fun assertNoNodesWithText(text: String) {
        withCompose { onAllNodesWithText(text).assertCountEquals(0) }
    }

    fun click(text: String) {
        withCompose { onNodeWithText(text).performClick() }
        waitForIdle()
    }

    fun adjustSearchEngine(viewModel: SettingsViewModel) {
        viewModel.adjust(SettingsKind.SEARCH_ENGINE, left = false)
        waitForIdle()
    }

    fun assertDisplayedAfterScroll(text: String) {
        scrollTo(text).assertIsDisplayed()
    }

    fun clickAfterScroll(text: String) {
        scrollTo(text).performClick()
        waitForIdle()
    }

    /**
     * The settings list is a LazyColumn and only the visible rows are
     * composed, so reaching a row the user would have to scroll to needs an
     * explicit scroll. Keep assertions and actions on the returned row here.
     */
    private fun scrollTo(text: String): SemanticsNodeInteraction = withCompose {
        onNode(hasScrollAction()).performScrollToNode(hasText(text))
        waitForIdle()
        onNodeWithText(text)
    }
}
