package com.crowleysimon.browser.ui.screens.licences

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.testing.robots.legacycomponents.LicencesScreenRobot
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
    val licences = LicencesScreenRobot()

    private fun show(navigator: Navigator) {
        licences.show(navigator)
    }

    @Test
    fun licencesScreen_rendersTheTitleAndTheFirstEntriesWithTheirLicences() {
        val navigator = Navigator()
        navigator.push(Screen.Licences)
        show(navigator)

        licences.assertTitleAndFirstEntriesWithLicences()
    }

    @Test
    fun licencesScreen_theLastDeclaredEntryIsReachableByScrolling() {
        val navigator = Navigator()
        navigator.push(Screen.Licences)
        show(navigator)

        licences.scrollToLastEntry()
        licences.waitForIdle()
        licences.assertLastEntryAndLicenceDisplayed()
    }

    @Test
    fun licencesScreen_readOnly_soRowsDoNotNavigateAndHintBarHides() {
        val navigator = Navigator()
        navigator.push(Screen.Licences)
        show(navigator)

        // Read-only recipe: a tap on a licence row must not pop the screen.
        licences.clickFirstEntry()
        licences.waitForIdle()
        assertEquals(Screen.Licences, navigator.top)

        // And with no non-obvious shortcuts, the hint bar stays hidden.
        licences.assertReadOnlyHintsHidden()
    }
}
