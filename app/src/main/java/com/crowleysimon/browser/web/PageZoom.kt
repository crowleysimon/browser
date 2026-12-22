package com.crowleysimon.browser.web

/** Pure page zoom arithmetic for WebView.zoomBy. */
object PageZoom {
    fun factor(fromPercent: Int, toPercent: Int): Float =
        toPercent.toFloat() / fromPercent.toFloat()
}
