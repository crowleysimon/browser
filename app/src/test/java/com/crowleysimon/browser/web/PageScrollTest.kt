package com.crowleysimon.browser.web

import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PageScrollTest {
    private fun webView(): WebView =
        WebView(ApplicationProvider.getApplicationContext()).apply {
            setRight(360)
            setBottom(500)
        }

    @Test
    fun distance_isAQuarterOfTheViewport() {
        assertEquals(200, PageScroll.distance(800))
    }

    @Test
    fun distance_neverCollapsesToZero() {
        assertEquals(1, PageScroll.distance(1))
    }

    @Test
    fun scrollPage_movesOneQuarterOfTheViewportDown() {
        val webView = webView()

        webView.scrollPage(1)

        assertEquals(125, webView.scrollY)
    }

    @Test
    fun scrollPage_movesBackUpAndStopsAtTheTop() {
        val webView = webView()
        webView.scrollPage(1)

        webView.scrollPage(-1)
        assertEquals(0, webView.scrollY)

        webView.scrollPage(-1)
        assertEquals(0, webView.scrollY)
    }
}
