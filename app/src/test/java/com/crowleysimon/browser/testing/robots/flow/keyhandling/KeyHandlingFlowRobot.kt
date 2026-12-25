package com.crowleysimon.browser.testing.robots.flow.keyhandling

import android.view.KeyEvent
import com.crowleysimon.browser.testing.dispatchKeyDown
import com.crowleysimon.browser.testing.dispatchKeyUp
import com.crowleysimon.browser.testing.robots.flow.BrowserFlowRobot
import org.junit.Assert.assertEquals

/** Real held-key streams that need feature-specific settling between repeats. */
class KeyHandlingFlowRobot(private val browser: BrowserFlowRobot) {
    /** Poll from the TEST thread so the DataStore writer is never blocked. */
    fun awaitNight(expected: Boolean, nightIsOn: () -> Boolean) {
        repeat(100) {
            browser.withCompose { waitForIdle() }
            if (nightIsOn() == expected) return
            Thread.sleep(20)
        }
        assertEquals("night mode never reached $expected", expected, nightIsOn())
    }

    /**
     * A held `#`, one event per frame, with a short pause between events.
     *
     * The pause matters for THIS key only: the night-mode toggle is a
     * `lifecycleScope` write into a real DataStore, and with `held`'s zero-wait
     * frames four toggles all read the same pre-write value and coalesce to
     * one, so the guard's removal is invisible. Android delivers auto-repeats
     * tens of milliseconds apart, so the pause is the realistic spacing that
     * makes "one toggle, not four" observable.
     */
    fun heldPoundSettling(repeats: Int = 3) {
        browser.withCompose {
            for (repeat in 0..repeats) {
                runOnUiThread {
                    activity.dispatchKeyDown(KeyEvent.KEYCODE_POUND, repeat)
                }
                waitForIdle()
                Thread.sleep(100)
            }
            runOnUiThread {
                activity.dispatchKeyUp(KeyEvent.KEYCODE_POUND, repeats)
            }
            waitForIdle()
        }
    }

    fun isActivityFinishing(): Boolean = browser.activity.isFinishing
}
