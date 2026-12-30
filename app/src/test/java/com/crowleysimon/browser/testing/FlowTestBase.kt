package com.crowleysimon.browser.testing

import android.app.Activity
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.crowleysimon.browser.MainActivity
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BrowserDatabase
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.stableIdFor
import com.crowleysimon.browser.testing.robots.AddressRobot
import com.crowleysimon.browser.testing.robots.BrowseRobot
import com.crowleysimon.browser.testing.robots.ConfirmDialogRobot
import com.crowleysimon.browser.testing.robots.HomeRobot
import com.crowleysimon.browser.testing.robots.ListsRobot
import com.crowleysimon.browser.testing.robots.SettingsRobot
import com.crowleysimon.browser.testing.robots.TabsRobot
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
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
    val composeRule = createAndroidComposeRule<MainActivity>()

    val home by lazy { HomeRobot(this) }
    val address by lazy { AddressRobot(this) }
    val browse by lazy { BrowseRobot(this) }
    val tabs by lazy { TabsRobot(this) }
    val lists by lazy { ListsRobot(this) }
    val settingsScreen by lazy { SettingsRobot(this) }
    val confirmDialog by lazy { ConfirmDialogRobot(this) }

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

    fun str(id: Int): String = composeRule.activity.getString(id)

    /** One press, through the real `Activity.dispatchKeyEvent`. */
    fun key(keyCode: Int, repeatCount: Int = 0) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode, repeatCount) }
        composeRule.waitForIdle()
    }

    /** [key], returning whether the app consumed the press. */
    fun keyConsumed(keyCode: Int, repeatCount: Int = 0): Boolean {
        var consumed = false
        composeRule.runOnUiThread {
            consumed = composeRule.activity.dispatchKey(keyCode, repeatCount)
        }
        composeRule.waitForIdle()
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
        composeRule.waitUntilExactlyOneExists(hasText(text), timeoutMillis)
    }

    fun awaitGone(text: String, timeoutMillis: Long = 5_000) {
        composeRule.waitUntilDoesNotExist(hasText(text), timeoutMillis)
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
            composeRule.runOnUiThread {
                composeRule.activity.dispatchKeyDown(keyCode, repeat)
            }
            composeRule.waitForIdle()
        }
        composeRule.runOnUiThread { composeRule.activity.dispatchKeyUp(keyCode, repeats) }
        composeRule.waitForIdle()
    }

    /** Dispatches Back through the activity's `onBackPressedDispatcher`. */
    fun pressBack() {
        composeRule.activityRule.scenario.onActivity {
            it.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    /**
     * Polls [predicate] on the test thread while pumping the main looper.
     * Needed for async Room/DataStore writes whose `runBlocking` read would
     * deadlock if evaluated on the UI thread via `composeRule.waitUntil`.
     */
    fun awaitCondition(what: String, timeoutMillis: Long = 5_000, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            if (predicate()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for: $what")
    }

    /** Polls [read] on the test thread until it returns [expected]. */
    fun <T> awaitPersisted(read: () -> T, expected: T, timeoutMillis: Long = 5_000) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            if (read() == expected) return
            Thread.sleep(20)
        }
        assertEquals("the write never reached the real store", expected, read())
    }

    /**
     * True when any node in the composition currently owns focus. Enough for
     * "is the keypad live on this screen", which is what a focus regression
     * shows up as: a rendered screen where every D-pad key does nothing.
     */
    fun somethingIsFocused(): Boolean {
        var focused = false
        fun walk(node: SemanticsNode) {
            if (node.config.asSequence().any { (k, v) -> k.name == "Focused" && v == true }) {
                focused = true
            }
            node.children.forEach(::walk)
        }
        walk(composeRule.onRoot().fetchSemanticsNode())
        return focused
    }
}
