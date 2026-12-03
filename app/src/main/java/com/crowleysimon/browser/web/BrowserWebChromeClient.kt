package com.crowleysimon.browser.web

import android.webkit.WebChromeClient
import android.webkit.WebView

/** Forwards load progress and page titles to [ClientEvents]. */
class BrowserWebChromeClient(private val events: ClientEvents) : WebChromeClient() {
    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        events.onProgress(newProgress)
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        // The title belongs to the page the view is currently on; carrying that
        // url lets the ViewModel refuse to attach it to a different page.
        events.onTitle(view?.url ?: "", title ?: "")
    }
}
