package com.crowleysimon.browser.ui.screens.licences

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.R
import com.crowleysimon.browser.data.Licenses
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * LicencesScreen had no test at all. It is the screen a user opens to check
 * what an app is built from, so the audit trail itself is the thing worth
 * pinning: every declared library must be reachable, each with its licence.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LicencesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(navigator: Navigator) {
        compose.setContent { LicencesScreen(navigator = navigator) }
        compose.waitForIdle()
    }

    @Test
    fun licencesScreen_rendersTheTitleAndTheFirstEntriesWithTheirLicences() {
        val navigator = Navigator()
        navigator.push(Screen.Licences)
        show(navigator)

        compose.onNodeWithText(str(R.string.licences_title)).assertIsDisplayed()
        // Each row is a name with its licence underneath: the pair is what a
        // reader checks, so pin both halves of the first screenful.
        Licenses.entries.take(3).forEach { entry ->
            compose.onNodeWithText(entry.name).assertIsDisplayed()
            compose.onAllNodesWithText(entry.licence)[0].assertIsDisplayed()
        }
    }

    @Test
    fun licencesScreen_theLastDeclaredEntryIsReachableByScrolling() {
        val navigator = Navigator()
        navigator.push(Screen.Licences)
        show(navigator)

        val last = Licenses.entries.last()
        // The list is a LazyColumn, so the audit trail is only trustworthy if
        // the tail is actually scrollable into view.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(last.name))
        compose.waitForIdle()
        compose.onNodeWithText(last.name).assertIsDisplayed()
        compose.onAllNodesWithText(last.licence)[0].assertIsDisplayed()
    }

    @Test
    fun licencesScreen_readOnly_soRowsDoNotNavigateAndHintBarHides() {
        val navigator = Navigator()
        navigator.push(Screen.Licences)
        show(navigator)

        // Read-only recipe: a tap on a licence row must not pop the screen.
        compose.onNodeWithText(Licenses.entries.first().name).performClick()
        compose.waitForIdle()
        assertEquals(Screen.Licences, navigator.top)

        // And with no non-obvious shortcuts, the hint bar stays hidden.
        compose.onAllNodesWithText(str(R.string.hint_more)).assertCountEquals(0)
        compose.onAllNodesWithText("Back").assertCountEquals(0)
    }
}
