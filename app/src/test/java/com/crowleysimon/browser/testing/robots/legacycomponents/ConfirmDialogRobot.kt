package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.browser.testing.robots.LegacyDialogHarness
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.components.ConfirmDialog
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator

class ConfirmDialogRobot : LegacyDialogHarness() {
    fun show(onConfirm: () -> Unit, onDismiss: () -> Unit) {
        val controller = AppController(Navigator())
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                ConfirmDialog(
                    title = "Delete this bookmark?",
                    message = "https://saved.example/",
                    confirmLabel = "Delete",
                    onConfirm = onConfirm,
                    onDismiss = onDismiss,
                )
            }
        }
        waitForIdle()
    }

    fun assertTextAndButtonsDisplayed() = withCompose {
        onNodeWithText("Delete this bookmark?").assertIsDisplayed()
        onNodeWithText("https://saved.example/").assertIsDisplayed()
        onNodeWithText("Cancel").assertIsDisplayed()
    }

    fun clickConfirm() = withCompose {
        onNodeWithText("Delete").performClick()
    }

    fun clickCancel() = withCompose {
        onNodeWithText("Cancel").performClick()
    }

    fun assertCancelFocused() = withCompose {
        onNodeWithText("Cancel").assertIsFocused()
    }

    fun assertConfirmFocused() = withCompose {
        onNodeWithText("Delete").assertIsFocused()
    }

    fun pressRightOnCancel() = withCompose {
        onNodeWithText("Cancel").performKeyInput { pressKey(Key.DirectionRight) }
    }

    fun pressCenterOnConfirm() = withCompose {
        onNodeWithText("Delete").performKeyInput { pressKey(Key.DirectionCenter) }
    }

    fun pressCallOnCancel() = withCompose {
        onNodeWithText("Cancel").performKeyInput { pressKey(Key.Call) }
    }

    fun assertTitleDisplayed() = withCompose {
        onNodeWithText("Delete this bookmark?").assertIsDisplayed()
    }
}
