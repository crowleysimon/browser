package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.browser.testing.robots.LegacyDialogHarness
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.components.ConfirmDialog
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.family.ui.components.FilterBar
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar

class UiKitRobot : LegacyDialogHarness() {
    fun showHintBar(onMore: () -> Unit) {
        setContent {
            HintBar(
                hints = listOf(
                    Hint(key = "OK", label = "Open", onClick = {}),
                    Hint(key = "*", label = "More", onClick = onMore),
                ),
            )
        }
    }

    fun assertHintLabels() = withCompose {
        onNodeWithText("Open").assertExists()
        onNodeWithText("More").assertExists()
    }

    fun clickMoreHint() = withCompose {
        onNodeWithText("More").performClick()
    }

    fun showFilterBar(onCycle: () -> Unit) {
        setContent {
            FilterBar(
                label = "Recents",
                focused = false,
                onCycle = onCycle,
                onEnterList = {},
                onFocused = {},
                focusRequester = remember { FocusRequester() },
            )
        }
    }

    fun assertFilterLabel() = withCompose {
        onNodeWithText("Recents").assertExists()
    }

    fun clickFilter() = withCompose {
        onNodeWithText("Recents").performClick()
    }

    fun showConfirmDialog() {
        val controller = AppController(Navigator())
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                ConfirmDialog(
                    title = "Clear history?",
                    message = "All visited pages will be removed",
                    confirmLabel = "Clear",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }
    }

    fun assertCancelFocused() = withCompose {
        onNodeWithText("Cancel").assertIsFocused()
    }
}
