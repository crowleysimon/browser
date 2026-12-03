package com.crowleysimon.browser.testing

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView

/**
 * The live `WebView` the Browse screen actually put on screen.
 *
 * `BrowseScreen` keeps the WebView in a `remember` and hands it to `AndroidView`,
 * so it is the one and only instance in the activity's view hierarchy. Reaching
 * it lets a flow test assert on the real view the app configured (`settings`,
 * the installed `webViewClient`/`webChromeClient`) and push page events through
 * the real client objects, rather than reaching past the screen into a
 * ViewModel's private state.
 *
 * Throws when there is none, because every caller wants it: a Browse test that
 * silently carried on without a WebView would be asserting against an empty
 * screen and would pass for the wrong reason.
 */
fun Activity.liveWebView(): WebView {
    val found = mutableListOf<WebView>()
    fun walk(view: View) {
        if (view is WebView) found.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
    }
    walk(window.decorView)
    check(found.size == 1) {
        "expected exactly one WebView on screen (the Browse screen's), found ${found.size}"
    }
    return found.single()
}

/**
 * A minimal [WebResourceRequest] for the callbacks the real client reads. The
 * app only ever looks at the url and `isForMainFrame`, so a real `Uri` over a
 * stub is enough: the point is that the client the screen installed, wired to
 * the real ViewModel, acts on it.
 */
class TestRequest(
    url: String,
    private val mainFrame: Boolean = true,
) : WebResourceRequest {
    private val uri = android.net.Uri.parse(url)
    override fun getUrl() = uri
    override fun isForMainFrame() = mainFrame
    override fun isRedirect() = false
    override fun hasGesture() = false
    override fun getMethod() = "GET"
    override fun getRequestHeaders() = emptyMap<String, String>()
}
