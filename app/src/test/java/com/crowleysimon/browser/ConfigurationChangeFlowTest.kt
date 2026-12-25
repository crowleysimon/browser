package com.crowleysimon.browser

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Looper
import android.view.KeyEvent
import com.crowleysimon.browser.testing.robots.flow.ActivityRecreationRobot
import com.crowleysimon.browser.data.BrowserDatabase
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.stableIdFor
import com.crowleysimon.browser.testing.dispatchKey
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * A system theme change arrives as a uiMode configuration change. The manifest
 * declares uiMode (and the related size/density changes), so the Activity must
 * be updated in place: a recreate would dismiss the IME, drop Compose focus and
 * reload the WebView — the three symptoms the probe screenshots show.
 *
 * Robolectric's [ActivityController.configurationChange] is the right lever:
 * it reads the activity's `configChanges` and either calls
 * `onConfigurationChanged` on the same instance or replaces the Activity,
 * which is exactly the platform decision under test. `createEmptyComposeRule`
 * lets the rule observe the Activity this test launches itself.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ConfigurationChangeFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = ActivityRecreationRobot()

    @Inject
    lateinit var database: BrowserDatabase

    @Inject
    lateinit var navigator: Navigator

    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var activity: MainActivity

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking { database.historyDao().clearAll() }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) controller.pause().stop().destroy()
    }

    @Test
    fun aUiModeChangeKeepsTheAddressFieldFocused() {
        awaitHome()
        key(KeyEvent.KEYCODE_CALL)
        robot.awaitText(str(R.string.address_hint))
        robot.assertFieldFocused()

        switchToNightMode()

        assertSame(
            "a uiMode change must update the Activity in place, not recreate it",
            activity,
            controller.get(),
        )
        robot.assertFieldFocused()
    }

    @Test
    fun aUiModeChangeKeepsTheHomeListRowFocusedAndSelected() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        awaitHome()
        robot.awaitText("1 Bravo")
        // Address row -> filter -> list, then Down selects the second row.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.assertSelectedText("2 Alpha")

        switchToNightMode()

        assertSame(
            "a uiMode change must update the Activity in place, not recreate it",
            activity,
            controller.get(),
        )
        // A list row reports `selected` only while the list itself owns focus,
        // so this is the focus region the probe shows being lost.
        robot.assertSelectedText("2 Alpha")
        // And OK still acts on that row rather than falling back to the
        // address row Home focuses on entry.
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(Screen.Browse("https://one.example/"), navigator.top)
    }

    private fun awaitHome() {
        robot.awaitText(str(R.string.app_name))
    }

    private fun str(id: Int): String = activity.getString(id)

    private fun key(keyCode: Int) {
        robot.runOnUiThread { activity.dispatchKey(keyCode) }
        robot.waitForIdle()
    }

    private fun history(url: String, title: String, visitedAt: Long) = runBlocking {
        database.historyDao().upsert(HistoryEntity(stableIdFor(url), url, title, visitedAt))
    }

    /**
     * Flips night mode through the same [ActivityController] path the platform
     * uses for a system theme change.
     */
    private fun switchToNightMode() {
        val config = Configuration(activity.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                Configuration.UI_MODE_NIGHT_YES
        }
        controller.configurationChange(
            config,
            activity.resources.displayMetrics,
            // Pin the change mask to uiMode: the platform decision under test
            // is whether the manifest handles that change in place.
            ActivityInfo.CONFIG_UI_MODE,
        )
        robot.waitForIdle()
    }
}
