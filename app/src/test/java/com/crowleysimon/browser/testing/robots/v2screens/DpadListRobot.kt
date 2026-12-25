package com.crowleysimon.browser.testing.robots.v2screens

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.browser.testing.robots.ScreenTestHarness
import com.crowleysimon.family.ui.components.DpadList

class DpadListRobot : ScreenTestHarness() {

    fun setFocusList(autoFocus: Boolean) {
        val focusRequester = FocusRequester()
        setContent {
            DpadList(
                items = listOf("one", "two"),
                keyOf = { it },
                selectedIndex = 0,
                onSelectedIndexChange = {},
                onConfirm = {},
                autoFocus = autoFocus,
                focusRequester = focusRequester,
            ) { item, focused ->
                Text(if (focused) "$item focused" else item)
            }
        }
    }

    fun showStaleSelection(selected: Int, onSelectedIndexChange: (Int) -> Unit) {
        setContent {
            DpadList(
                items = listOf("a", "b"),
                keyOf = { it },
                selectedIndex = selected,
                onSelectedIndexChange = onSelectedIndexChange,
                onConfirm = {},
            ) { item, _ -> Text(item) }
        }
    }

    fun showNumberedItems(onConfirm: (String) -> Unit) {
        setContent {
            DpadList(
                items = listOf("one", "two", "three"),
                keyOf = { it },
                selectedIndex = 0,
                onSelectedIndexChange = {},
                onConfirm = onConfirm,
                numberedItems = 2,
            ) { item, _ -> Text(item) }
        }
    }

    fun setWrappingList(
        items: List<String>,
        wrapUp: Boolean = true,
        selectable: (String) -> Boolean = { true },
    ) {
        setContent {
            var selected by remember { mutableIntStateOf(0) }
            DpadList(
                items = items,
                keyOf = { it },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = {},
                wrapUp = wrapUp,
                isSelectable = selectable,
            ) { item, focused ->
                Text(if (focused) "$item focused" else item)
            }
        }
    }

    fun pressUp() = withCompose {
        onRoot().performKeyInput { pressKey(Key.DirectionUp) }
    }

    fun pressDown() = withCompose {
        onRoot().performKeyInput { pressKey(Key.DirectionDown) }
    }

    fun pressOne() = withCompose {
        onRoot().performKeyInput { pressKey(Key.One) }
    }

    fun pressTwo() = withCompose {
        onRoot().performKeyInput { pressKey(Key.Two) }
    }

    fun pressThree() = withCompose {
        onRoot().performKeyInput { pressKey(Key.Three) }
    }

    fun assertTextDisplayed(text: String) = withCompose {
        onNodeWithText(text).assertIsDisplayed()
    }

    fun assertTextDoesNotExist(text: String) = withCompose {
        onNodeWithText(text).assertDoesNotExist()
    }
}
