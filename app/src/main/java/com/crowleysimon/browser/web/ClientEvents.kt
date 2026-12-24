package com.crowleysimon.browser.web

/** Events the WebView clients push into the Browse ViewModel. Pure seam. */
interface ClientEvents {
    fun onProgress(percent: Int)

    /** A page title arrived; the page that reported it is not identified. */
    fun onTitle(title: String)

    /**
     * The title [title] belongs to the page at [url].
     *
     * The WebView reports the two together. The default keeps implementations
     * that only track one title working; a sink that records per-page state
     * (history) overrides this so a title is never attached to a page that did
     * not report it.
     */
    fun onTitle(url: String, title: String) {
        onTitle(title)
    }

    fun onPageFinished(url: String)
    /** The current main-frame load is being replaced; invalidate page-scoped callbacks. */
    fun onNavigationStarted() {}
    /** A main-frame attempt which may be rejected before onPageStarted; not a committed display URL. */
    fun onNavigationRequested(url: String) {}
    fun onHttpRefused(url: String)

    /**
     * A main-frame load of [url] failed with [description]. [url] is the
     * destination that failed, not the page it was navigating away from: the
     * failing document's own `onPageFinished` may be absent or may arrive
     * later, so the sink cannot rely on it to learn where the error happened.
     */
    fun onLoadError(url: String, description: String)

    /**
     * A main-frame load of [url] failed its TLS check. Kept apart from
     * [onLoadError] because the failing page's own `onPageFinished` can arrive
     * first, so a sink that records visits has to retract the one it wrote.
     */
    fun onSslError(url: String) {
        onLoadError(url, "SSL error")
    }

    fun onBlockedRequest()

    /** An external RSS/podcast scheme link (`feed://`, `itpc://`, …) was tapped. */
    fun onExternalFeedUrl(url: String) {}
}
