package com.crowleysimon.browser.ui.components

import com.crowleysimon.family.ui.components.FilterBar
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.input.numberedLabel

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UiKitTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun numberedLabel_prefixesPosition() {
        assertEquals("1 Bookmarks", numberedLabel(0, "Bookmarks"))
        assertEquals("9 Settings", numberedLabel(8, "Settings"))
    }

    @Test
    fun hintBar_rendersHintLabelsAndRunsActions() {
        var toggled = false
        compose.setContent {
            HintBar(
                hints = listOf(
                    Hint(key = "OK", label = "Open", onClick = {}),
                    Hint(key = "*", label = "More", onClick = { toggled = true }),
                ),
            )
        }
        compose.onNodeWithText("Open").assertExists()
        compose.onNodeWithText("More").assertExists()
        compose.onNodeWithText("More").performClick()
        assertEquals(true, toggled)
    }

    @Test
    fun filterBar_rendersLabelAndRunsCycleOnTap() {
        var cycles = 0
        compose.setContent {
            FilterBar(
                label = "Recents",
                focused = false,
                onCycle = { cycles++ },
                onEnterList = {},
                onFocused = {},
                focusRequester = remember { FocusRequester() },
            )
        }
        compose.onNodeWithText("Recents").assertExists()
        compose.onNodeWithText("Recents").performClick()
        assertEquals(1, cycles)
    }

    @Test
    fun confirmDialog_focusesCancelByDefault() {
        val controller = AppController(Navigator())
        compose.setContent {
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
        compose.onNodeWithText("Cancel").assertIsFocused()
    }
}
