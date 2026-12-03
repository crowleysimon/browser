package com.crowleysimon.browser.web

import android.graphics.Rect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WebView's virtual tree reports off-screen rows with rectangles that are
 * clipped to the viewport: their top is below their bottom (`[36,861][604,791]`)
 * or both edges collapse to `[0,0][0,0]`. Those nodes cannot be read or
 * focused, and the emulator contract rejects them. [ExposableNode] must drop
 * exactly those while keeping every visible node.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExposableNodeTest {
    private fun exposable(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        text: String? = null,
    ) = ExposableNode.isExposable(
        bounds = Rect(left, top, right, bottom),
        text = text,
        screenWidth = 640,
        screenHeight = 960,
    )

    @Test
    fun visibleText_isExposed() {
        assertTrue(exposable(36, 383, 604, 471, "HEAR | English meaning"))
    }

    @Test
    fun offscreenNodeWithInvertedBounds_isDropped() {
        // The page's next result sits below the WebView; its bottom was clipped
        // to the viewport, so top > bottom.
        assertFalse(exposable(36, 861, 604, 791, ""))
        assertFalse(exposable(36, 861, 604, 791, "www.grammarly.com"))
    }

    @Test
    fun collapsedText_isDropped() {
        assertFalse(exposable(0, 0, 0, 0, "HEAR Synonyms"))
        assertFalse(exposable(10, 50, 100, 50, "Clipped"))
    }

    @Test
    fun collapsedNodeWithoutText_isKept() {
        // The contract only requires positive size for a node that carries text.
        assertTrue(exposable(0, 0, 0, 0, ""))
        assertTrue(exposable(0, 0, 0, 0, null))
    }

    @Test
    fun nodeOutsideTheScreen_isDropped() {
        assertFalse(exposable(-1, 10, 100, 20, ""))
        assertFalse(exposable(10, -1, 100, 20, ""))
        assertFalse(exposable(10, 10, 641, 20, ""))
        assertFalse(exposable(10, 10, 100, 961, ""))
    }

    @Test
    fun nodeTouchingTheScreenEdge_isKept() {
        assertTrue(exposable(0, 0, 640, 960, "hear at DuckDuckGo"))
        assertTrue(exposable(88, 485, 640, 521, "dictionary.cambridge.org"))
    }
}
