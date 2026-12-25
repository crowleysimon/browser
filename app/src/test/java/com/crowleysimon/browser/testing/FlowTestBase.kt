package com.crowleysimon.browser.testing

import android.app.Activity
import android.view.KeyEvent
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot
import com.crowleysimon.browser.testing.robots.flow.FlowDialogRobot
import com.crowleysimon.browser.testing.robots.flow.FlowHintBarRobot
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BrowserDatabase
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.stableIdFor
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule

/**
 * Base for the layer-4 flow tests: the REAL `MainActivity` over the REAL Hilt
 * graph, with real in-memory Room and the real DataStore-backed
 * `SettingsStore` swapped in by the `di` modules.
 *
 * Keys go through [dispatchKey]/[dispatchHeldKey] on the activity, which is the
 * interception point production uses — Compose's own key injection cannot
 * express a held key at all, and never reaches `MainActivity.dispatchKeyEvent`.
 *
 * Each concrete test repeats the `@HiltAndroidTest` / `RobolectricTestRunner` /
 * `@Config` trio, because Hilt's rule checks for the annotation on the concrete
 * class and it is not inherited.
 */
abstract class FlowTestBase {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val browser = BrowserFlowRobot()

    protected val hints = FlowHintBarRobot(browser)
    protected val dialog = FlowDialogRobot(browser)

    @Inject
    lateinit var database: BrowserDatabase

    @Inject
    lateinit var navigator: Navigator

    @Before
    fun seedDatabase() {
        hiltRule.inject()
        runBlocking {
            database.historyDao().clearAll()
            database.bookmarkDao().clearAll()
        }
    }

    // ------------------------------------------------------------- helpers

    fun str(id: Int): String = browser.activity.getString(id)

    /** One press, through the real `Activity.dispatchKeyEvent`. */
    fun key(keyCode: Int, repeatCount: Int = 0) {
        browser.runOnUiThread { browser.activity.dispatchKey(keyCode, repeatCount) }
        browser.waitForIdle()
    }

    /** [key], returning whether the app consumed the press. */
    fun keyConsumed(keyCode: Int, repeatCount: Int = 0): Boolean {
        var consumed = false
        browser.runOnUiThread {
            consumed = browser.activity.dispatchKey(keyCode, repeatCount)
        }
        browser.waitForIdle()
        return consumed
    }

    /** Seeds a visited page. */
    fun history(url: String, title: String, visitedAt: Long) = runBlocking {
        database.historyDao().upsert(HistoryEntity(stableIdFor(url), url, title, visitedAt))
    }

    /** Seeds a saved page. */
    fun bookmark(url: String, title: String, createdAt: Long) = runBlocking {
        database.bookmarkDao().upsert(
            BookmarkEntity(stableIdFor(url), url, title, createdAt, createdAt),
        )
    }

    /** Wipes both tables, to pin the empty states. */
    fun clearAll() = runBlocking {
        database.historyDao().clearAll()
        database.bookmarkDao().clearAll()
    }

    fun assertTop(expected: Screen) = assertEquals(expected, navigator.top)

    /** The stack size, for "this happened exactly once" assertions. */
    fun stackSize(): Int = navigator.stack.size

    /**
     * Waits for [text] to exist.
     *
     * [text] MUST be unique to the destination screen. A wait whose condition is
     * already true where the user started is not a wait: it returns immediately,
     * the following assertion carries all the weight, and any later async
     * regression surfaces as a flake in the assertion instead of being absorbed
     * here. `R.string.more_title` is the worked example — it is "More", so is
     * Home's `*` hint label (`hint_more`), and the wait was satisfied on Home.
     */
    fun awaitText(text: String, timeoutMillis: Long = 5_000) {
        browser.awaitText(text, timeoutMillis)
    }

    fun awaitGone(text: String, timeoutMillis: Long = 5_000) {
        browser.awaitGone(text, timeoutMillis)
    }

    /**
     * A genuinely HELD key: the initial press (`repeatCount = 0`) followed by
     * [repeats] auto-repeats, then the release.
     *
     * Each event is dispatched in its own frame, which is what a real held key
     * does — Android delivers auto-repeats tens of milliseconds apart, and a
     * handler that only runs once per frame can legitimately collapse a burst.
     * Dumping all the events into one `dispatchKeyEvent` call in a single frame
     * would be a burst no device produces, and it hides the repeat behaviour
     * entirely: the probe that found this showed a 5-event burst moving the
     * selection once while 3 interleaved events moved it three times.
     */
    fun held(keyCode: Int, repeats: Int = 3) {
        for (repeat in 0..repeats) {
            browser.runOnUiThread {
                browser.activity.dispatchKeyDown(keyCode, repeat)
            }
            browser.waitForIdle()
        }
        browser.runOnUiThread { browser.activity.dispatchKeyUp(keyCode, repeats) }
        browser.waitForIdle()
    }

    /**
     * True when any node in the composition currently owns focus. Enough for
     * "is the keypad live on this screen", which is what a focus regression
     * shows up as: a rendered screen where every D-pad key does nothing.
     */
    fun somethingIsFocused(): Boolean = browser.somethingIsFocused()
}
