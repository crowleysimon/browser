package com.crowleysimon.browser

import android.os.Bundle
import android.os.Looper
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * BRW-26: the navigator is process-scoped, so a background kill used to send
 * the user back to Home. The activity saves the stack in its instance state
 * and restores it before the first composition.
 *
 * The second activity is built from a saved Bundle after the singleton has
 * been reset to Home, which is the observable difference between a recreation
 * and a fresh process for this test's purposes.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ProcessDeathFlowTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var navigator: Navigator

    @Test
    fun theNavigationStackSurvivesProcessDeath() {
        hiltRule.inject()
        navigator.push(Screen.More(HomeFilter.RECENTS, null))
        navigator.push(Screen.Settings)
        val expected = navigator.stack.toList()

        val first = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()

        val saved = Bundle()
        first.saveInstanceState(saved)
        first.pause().stop().destroy()

        // A new process starts from Home again; only the saved Bundle carries
        // the user's place across.
        while (navigator.stack.size > 1) navigator.pop()
        assertEquals(listOf(Screen.Home), navigator.stack.toList())

        val recreated = Robolectric.buildActivity(MainActivity::class.java)
            .create(saved)
            .start()
            .resume()
            .visible()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(expected, navigator.stack.toList())
        assertEquals(Screen.Settings, navigator.top)
        recreated.destroy()
    }
}
