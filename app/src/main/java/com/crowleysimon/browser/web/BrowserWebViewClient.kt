package com.crowleysimon.browser.web

import com.crowleysimon.browser.reader.ReaderDocument
import java.io.ByteArrayInputStream
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * The one WebView client: HTTPS-only gate, host-based ad blocking (returns an
 * empty 200 for blocked hosts), error/progress/title plumbing.
 *
 * [blocklist]/[blockingEnabled] are accessors so one instance sees list
 * updates; Task 9 swaps in the real matcher and counter.
 */
class BrowserWebViewClient(
    private val blocklist: () -> Set<String>,
    private val blockingEnabled: () -> Boolean,
    private val events: ClientEvents,
) : WebViewClient() {

    /**
     * The committed or requested main-frame URL, mirrored from main-thread WebView
     * callbacks. [shouldInterceptRequest] runs on a Chromium worker thread, where
     * reading [WebView.getUrl] throws because all WebView methods are main-thread only.
     */
    @Volatile
    private var currentPageUrl: String = ""

    /** Records a programmatic main-frame load before WebView delivers its callbacks. */
    internal fun onPageLoadRequested(url: String) {
        currentPageUrl = url
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return false
        if (UrlRules.isExternalFeedScheme(url)) {
            events.onExternalFeedUrl(url)
            return true
        }
        if (UrlRules.requiresHttpsRefusal(url)) {
            // Track the attempted main-frame destination even though this refusal
            // prevents onPageStarted. Subframes must not take over page identity.
            if (request.isForMainFrame) events.onNavigationRequested(url)
            events.onHttpRefused(url)
            return true
        }
        if (request.isForMainFrame) currentPageUrl = url
        return false
    }

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        val pageUrl = currentPageUrl
        val resourceUrl = request?.url?.toString().orEmpty()
        // A main-frame request supersedes the previously committed document and may
        // arrive before its onPageStarted; stop treating its subresources as Reader's.
        if (request?.isForMainFrame == true) currentPageUrl = resourceUrl
        // Reader has no scripts, forms or subresources, but enforce that independently
        // of CSP: only the synthetic document itself may be loaded from its origin.
        if (ReaderDocument.isReaderDocumentUrl(pageUrl) &&
            request?.isForMainFrame != true &&
            !ReaderDocument.isReaderDocumentUrl(resourceUrl)
        ) {
            return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), null)
        }
        if (!blockingEnabled()) return null
        val host = request?.url?.host?.lowercase() ?: return null
        if (host.isEmpty()) return null
        val hosts = blocklist()
        if (isBlockedHost(host, hosts)) {
            events.onBlockedRequest()
            return WebResourceResponse(
                /* mimeType = */ "text/plain",
                /* encoding = */ "utf-8",
                /* data = */ ByteArrayInputStream(ByteArray(0)),
            )
        }
        return null
    }

    /** Task 9 replaces this with [BlocklistRules.isBlocked] (parent domains). */
    private fun isBlockedHost(host: String, hosts: Set<String>): Boolean {
        var candidate: String = host
        while (candidate.isNotEmpty()) {
            if (candidate in hosts) return true
            val dot = candidate.indexOf('.')
            if (dot == -1) return false
            candidate = candidate.substring(dot + 1)
        }
        return false
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: android.webkit.WebResourceError?,
    ) {
        if (request?.isForMainFrame == true) {
            events.onLoadError(request.url.toString(), error?.description?.toString() ?: "page error")
        }
    }

    /**
     * Deprecated variant retained deliberately: it fires for main-frame errors
     * only, which is the gate the JVM seam tests can exercise without mocks.
     */
    @Deprecated("main-frame-only seam; request variant above handles sub-frames")
    override fun onReceivedError(
        view: WebView?,
        errorCode: Int,
        description: String?,
        failingUrl: String?,
    ) {
        events.onLoadError(failingUrl ?: "", description ?: "page error")
    }

    override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?,
    ) {
        if (request?.isForMainFrame == true) {
            events.onLoadError(request.url.toString(), "HTTP ${errorResponse?.statusCode ?: -1}")
        }
    }

    override fun onReceivedSslError(
        view: WebView?,
        handler: android.webkit.SslErrorHandler?,
        error: android.net.http.SslError?,
    ) {
        handler?.cancel()
        events.onSslError(error?.url?.takeIf { it.isNotEmpty() } ?: view?.url ?: "")
    }

    override fun onPageStarted(
        view: WebView?,
        url: String?,
        favicon: android.graphics.Bitmap?,
    ) {
        if (url == null) return
        currentPageUrl = url
        // Reader is an app-generated document, not a navigation to its private origin.
        // Keep JavaScript disabled on every lifecycle callback for that exact origin.
        if (ReaderDocument.isReaderDocumentUrl(url)) {
            view?.settings?.javaScriptEnabled = false
            return
        }
        // A normal source-page navigation must never inherit Reader's disabled JavaScript.
        view?.settings?.javaScriptEnabled = true
        events.onNavigationStarted()
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        if (url != null) currentPageUrl = url
        if (url != null && ReaderDocument.isReaderDocumentUrl(url)) {
            view?.settings?.javaScriptEnabled = false
        }
        events.onPageFinished(url ?: return)
    }
}
