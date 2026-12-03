package com.crowleysimon.browser.web

import android.webkit.WebView
import kotlin.math.roundToInt

/**
 * How far one Up/Down press moves a page.
 *
 * The WebView's own `pageUp`/`pageDown` is a half-page jump; a quarter page is
 * half that, which keeps the previous line on screen while reading. The distance
 * follows the rendered viewport so it also works in reader mode.
 */
object PageScroll {
    private const val FRACTION = 0.25f

    fun distance(viewportHeight: Int): Int =
        (viewportHeight * FRACTION).roundToInt().coerceAtLeast(1)
}

/**
 * Moves the page one [PageScroll] step. [direction] is -1 for up, +1 for down.
 * The WebView clamps the bottom of the document itself; the target is floored
 * at zero so an Up at the top cannot scroll into negative space.
 */
fun WebView.scrollPage(direction: Int) {
    val target = (scrollY + direction * PageScroll.distance(height)).coerceAtLeast(0)
    scrollTo(0, target)
}

