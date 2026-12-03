package com.crowleysimon.browser.testing

import android.app.Activity
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Sends a key press through the REAL `Activity.dispatchKeyEvent` path, which is
 * the path the app intercepts on: hardware shortcuts and the Browse D-pad
 * handler both live in `MainActivity.dispatchKeyEvent`, so a Compose
 * `performKeyInput` event never reaches them.
 *
 * Returns whether the app CONSUMED the `ACTION_DOWN`, which is the family's
 * global-key contract: Call and the other global keys are consumed so the
 * platform never acts on them. Ignoring the result is allowed, but a test that
 * *claims* consumption must assert it.
 *
 * The `repeatCount` parameter is the reason this helper exists rather than
 * `pressKey`. Compose's test API sends `repeatCount = 0` on both `pressKey` and
 * `keyDown` and has no repeat overload, so it cannot express a HELD key — which
 * is precisely the case the `isInitialPress` guard in `ui/components/KeyRepeat.kt`
 * exists for.
 */
fun Activity.dispatchKey(keyCode: Int, repeatCount: Int = 0): Boolean {
    val consumed = dispatchKeyDown(keyCode, repeatCount)
    dispatchKeyUp(keyCode, repeatCount)
    return consumed
}

/**
 * One `ACTION_DOWN` of a held key, returning whether the app consumed it. The
 * release is [dispatchKeyUp].
 */
fun Activity.dispatchKeyDown(keyCode: Int, repeatCount: Int): Boolean {
    val downTime = SystemClock.uptimeMillis()
    return dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, repeatCount))
}

/** The `ACTION_UP` that ends a held key. */
fun Activity.dispatchKeyUp(keyCode: Int, repeatCount: Int) {
    val downTime = SystemClock.uptimeMillis()
    dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_UP, keyCode, repeatCount))
}

/** The press must be consumed, so the platform does not act on it. */
fun assertConsumed(consumed: Boolean, what: String) {
    org.junit.Assert.assertTrue("$what must be consumed", consumed)
}
