package com.crowleysimon.browser.ui.screens.browse

/**
 * Decides when the Browse status header may change the WebView's layout.
 *
 * Toggling the header resizes and moves the WebView. Doing that while a finger
 * is dragging — or while the fling from that drag is still running — makes
 * Chromium cancel the active scroll, so the page appears to fight the gesture.
 * Touch-driven scroll changes are therefore held until the scroll settles.
 * Programmatic scrolls (D-pad) still apply immediately.
 *
 * [onApply] is only called when visibility actually changes. The settle
 * callback is managed through [scheduleSettle] and [cancelSettle] so callers
 * can use the WebView's handler and the controller stays unit-testable.
 */
internal class HeaderScrollController(
    private val onApply: (Boolean) -> Unit,
    private val scheduleSettle: (Runnable, Long) -> Unit,
    private val cancelSettle: (Runnable) -> Unit,
    private val settleDelayMs: Long = DEFAULT_SETTLE_DELAY_MS,
) {
    private val settleRunnable = Runnable { onSettled() }
    private var shown = true
    private var desired = true
    private var touchActive = false
    private var fingerDown = false
    private var touchScrolled = false

    /** Shows the header for a non-scroll state change (navigation, mode, error). */
    fun show() {
        desired = true
        if (!touchActive) apply()
    }

    /** Feeds the WebView's scroll change; [scrollY] moved from [oldScrollY]. */
    fun onScroll(scrollY: Int, oldScrollY: Int) {
        if (scrollY == oldScrollY) return
        desired = when {
            scrollY == 0 -> true
            scrollY > oldScrollY -> false
            else -> true
        }
        if (!touchActive) {
            apply()
        } else {
            touchScrolled = true
            if (!fingerDown) scheduleSettle(settleRunnable, settleDelayMs)
        }
    }

    fun onTouchStart() {
        touchActive = true
        fingerDown = true
        touchScrolled = false
        cancelSettle(settleRunnable)
    }

    fun onTouchEnd() {
        if (!touchActive) return
        fingerDown = false
        if (touchScrolled) {
            // A fling can keep firing scroll events after the finger lifts; wait
            // for it to go quiet before any layout change (and keep deferring
            // non-scroll shows for the same reason).
            scheduleSettle(settleRunnable, settleDelayMs)
        } else {
            cancelSettle(settleRunnable)
            touchActive = false
            // A tap can land between a deferred change and its settle timer;
            // apply that change now rather than waiting for the next event.
            apply()
        }
    }

    /** Cancels any pending layout change when the screen leaves composition. */
    fun dispose() {
        cancelSettle(settleRunnable)
        touchActive = false
        fingerDown = false
        touchScrolled = false
    }

    private fun onSettled() {
        touchActive = false
        fingerDown = false
        touchScrolled = false
        apply()
    }

    private fun apply() {
        if (desired == shown) return
        shown = desired
        onApply(shown)
    }

    companion object {
        /** Quiet period after the last scroll event before the layout may move. */
        const val DEFAULT_SETTLE_DELAY_MS = 150L
    }
}
