package com.crowleysimon.browser.web

import android.graphics.Rect

/**
 * Whether a node from WebView's virtual accessibility tree can be drawn on the
 * screen as reported.
 *
 * WebView reports the whole document, not just the viewport. Android marks the
 * rows below the fold with clipped or empty bounds (`[36,861][604,791]` and
 * `[0,0][0,0]`), which are not rectangles at all: their top is below their
 * bottom. Those nodes cannot be focused or read, so they only confuse an
 * accessibility traversal (and the family emulator contract, which rejects
 * inverted and zero-sized text bounds). Visible nodes stay in the tree and an
 * off-screen subtree is exposed again once it scrolls into view.
 */
internal object ExposableNode {
    fun isExposable(
        bounds: Rect,
        text: CharSequence?,
        screenWidth: Int,
        screenHeight: Int,
    ): Boolean {
        if (bounds.left < 0 || bounds.top < 0) return false
        if (bounds.right < bounds.left || bounds.bottom < bounds.top) return false
        if (bounds.right > screenWidth || bounds.bottom > screenHeight) return false
        if (text.isNullOrBlank()) return true
        return bounds.width() > 0 && bounds.height() > 0
    }
}
