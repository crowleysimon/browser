package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.crowleysimon.browser.R
import com.crowleysimon.browser.data.Licenses
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.screens.licences.LicencesScreen

class LicencesScreenRobot : LegacyScreenTestHarness() {
    fun show(navigator: Navigator) {
        setContent { LicencesScreen(navigator = navigator) }
        waitForIdle()
    }

    fun assertTitleAndFirstEntriesWithLicences() = withCompose {
        onNodeWithText(str(R.string.licences_title)).assertIsDisplayed()
        Licenses.entries.take(3).forEach { entry ->
            onNodeWithText(entry.name).assertIsDisplayed()
            onAllNodesWithText(entry.licence)[0].assertIsDisplayed()
        }
    }

    fun scrollToLastEntry() = withCompose {
        val last = Licenses.entries.last()
        onNode(hasScrollAction()).performScrollToNode(hasText(last.name))
    }

    fun assertLastEntryAndLicenceDisplayed() = withCompose {
        val last = Licenses.entries.last()
        onNodeWithText(last.name).assertIsDisplayed()
        onAllNodesWithText(last.licence)[0].assertIsDisplayed()
    }

    fun clickFirstEntry() = withCompose {
        onNodeWithText(Licenses.entries.first().name).performClick()
    }

    fun assertReadOnlyHintsHidden() = withCompose {
        onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
        onAllNodesWithText("Back").assertCountEquals(0)
    }
}
