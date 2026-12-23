package com.crowleysimon.browser.ui.screens.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pins the rule that the header never changes the WebView's layout while a
 * finger is scrolling: toggling during a drag resizes the WebView and makes
 * Chromium cancel the gesture (touch scrolling then feels resisted).
 */
class HeaderScrollControllerTest {
    private val applied = mutableListOf<Boolean>()
    private var pending: Runnable? = null
    private var scheduleCount = 0
    private val controller = HeaderScrollController(
        onApply = { applied += it },
        scheduleSettle = { runnable, _ ->
            scheduleCount += 1
            pending = runnable
        },
        cancelSettle = { runnable -> if (pending === runnable) pending = null },
    )

    private fun fireSettle() {
        val runnable = pending ?: error("no settle was scheduled")
        pending = null
        runnable.run()
    }

    @Test
    fun programmaticScroll_appliesImmediately() {
        controller.onScroll(100, 0)
        assertEquals(listOf(false), applied)

        controller.onScroll(0, 100)
        assertEquals(listOf(false, true), applied)
        assertEquals(0, scheduleCount)
    }

    @Test
    fun touchDrag_doesNotApplyUntilTouchEndsAndScrollSettles() {
        controller.onTouchStart()
        controller.onScroll(100, 0)
        assertEquals(emptyList<Boolean>(), applied)
        assertNull(pending)

        controller.onTouchEnd()
        assertEquals(emptyList<Boolean>(), applied)
        assertEquals(1, scheduleCount)

        fireSettle()
        assertEquals(listOf(false), applied)
    }

    @Test
    fun fling_reschedulesUntilScrollIsQuiet() {
        controller.onTouchStart()
        controller.onScroll(100, 0)
        controller.onTouchEnd()

        controller.onScroll(200, 100)
        controller.onScroll(300, 200)
        assertEquals(3, scheduleCount)
        assertEquals(emptyList<Boolean>(), applied)

        fireSettle()
        assertEquals(listOf(false), applied)
    }

    @Test
    fun reversingDirectionWithinOneDrag_neverChangesLayout() {
        controller.onTouchStart()
        controller.onScroll(100, 0)
        controller.onScroll(50, 100)
        controller.onTouchEnd()

        // It still waits for the fling to settle, but settling is a no-op: the
        // header was never moved, so no layout change happens.
        fireSettle()
        assertEquals(emptyList<Boolean>(), applied)
        assertNull(pending)
    }

    @Test
    fun showWhileFlinging_waitsForSettle() {
        controller.onScroll(100, 0)
        assertEquals(listOf(false), applied)

        controller.onTouchStart()
        controller.onScroll(200, 100)
        controller.onTouchEnd()
        controller.show()
        assertEquals(listOf(false), applied)

        fireSettle()
        assertEquals(listOf(false, true), applied)
    }

    @Test
    fun tapWithoutScroll_doesNotDeferLaterProgrammaticScroll() {
        controller.onTouchStart()
        controller.onTouchEnd()
        assertEquals(0, scheduleCount)

        controller.onScroll(100, 0)
        assertEquals(listOf(false), applied)
    }

    @Test
    fun tapInterruptingPendingSettle_appliesTheDeferredChange() {
        controller.onTouchStart()
        controller.onScroll(100, 0)
        controller.onTouchEnd()
        assertEquals(emptyList<Boolean>(), applied)

        // A second touch before the settle fires: it cancels the timer, but the
        // deferred hide must not be lost just because this touch did not scroll.
        controller.onTouchStart()
        controller.onTouchEnd()

        assertEquals(listOf(false), applied)
    }

    @Test
    fun showWhileFingerDown_isAppliedWhenTapEnds() {
        controller.onScroll(100, 0)
        assertEquals(listOf(false), applied)

        controller.onTouchStart()
        controller.show()
        controller.onTouchEnd()

        assertEquals(listOf(false, true), applied)
    }

    @Test
    fun dispose_cancelsPendingSettle() {
        controller.onTouchStart()
        controller.onScroll(100, 0)
        controller.onTouchEnd()
        assertEquals(1, scheduleCount)

        controller.dispose()
        assertNull(pending)
        assertEquals(emptyList<Boolean>(), applied)
    }
}
