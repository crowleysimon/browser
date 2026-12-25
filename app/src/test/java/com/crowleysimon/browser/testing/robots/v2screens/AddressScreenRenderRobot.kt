package com.crowleysimon.browser.testing.robots.v2screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.ScreenTestHarness
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.screens.address.AddressScreen
import com.crowleysimon.browser.ui.screens.address.AddressViewModel
import org.junit.Assert.assertTrue

class AddressScreenRenderRobot : ScreenTestHarness() {
    fun show(
        history: FakeHistorySource,
        bookmarks: FakeBookmarkSource,
        settings: SettingsStore,
        navigator: Navigator,
        controller: AppController,
        text: String = "",
    ) {
        val viewModel = AddressViewModel(history, bookmarks, settings, navigator)
        setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                AddressScreen(navigator = navigator, viewModel = viewModel)
            }
        }
        waitForIdle()
        if (text.isNotEmpty()) {
            // The screen clears the query on open (the activity-scoped ViewModel
            // must not leak a previous visit's text), so a populated screen is
            // produced by typing after it is shown, not by pre-seeding the VM.
            withCompose {
                onNode(hasSetTextAction()).performTextInput(text)
            }
            waitForIdle()
        }
    }

    fun assertTextDisplayed(text: String, substring: Boolean = false) = withCompose {
        onNodeWithText(text, substring).assertIsDisplayed()
    }

    fun assertTextCount(text: String, count: Int, substring: Boolean = false) = withCompose {
        onAllNodesWithText(text, substring).assertCountEquals(count)
    }

    fun assertTagDisplayedAndEnabled(tag: String) = withCompose {
        onNodeWithTag(tag).assertIsDisplayed().assertIsEnabled()
    }

    fun assertTagDoesNotExist(tag: String) = withCompose {
        onNodeWithTag(tag).assertDoesNotExist()
    }

    fun assertHintBarPinnedToBottom(label: String) = assertHintBarPinned(label)

    fun enterText(text: String) = withCompose {
        onNode(hasSetTextAction()).performTextInput(text)
    }

    fun assertFieldText(expected: String) = withCompose {
        onNode(hasSetTextAction()).assertTextEquals(expected)
    }

    fun assertTypedUrlRowAndGeometry(url: String) = withCompose {
        // A typed URL is one action: the title names the host, and the full URL
        // appears once underneath rather than wrapping in the title and being
        // printed again as the subtitle. The unmerged tree separates the title
        // and subtitle, and the results tag excludes the field's own text.
        val row = hasAnyAncestor(hasTestTag("address-results"))
        val title = onNodeWithText(
            "Go to html.duckduckgo.com",
            useUnmergedTree = true,
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("title wrapped to ${title.height}", title.height < 40.dp)

        onAllNodes(
            hasText(url, substring = true) and row,
            useUnmergedTree = true,
        ).assertCountEquals(1)

        onNode(
            hasText(url) and row,
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    fun clickText(text: String) = withCompose {
        onNodeWithText(text).performClick()
    }

    fun assertFieldNotFocused() = withCompose {
        onNode(hasSetTextAction()).assertIsNotFocused()
    }
}
