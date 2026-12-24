package com.crowleysimon.browser.web

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.net.HttpDefaults

/**
 * Builds the single configured WebView (spec §8): JS + DOM storage on,
 * third-party cookies rejected, mixed content never, file/content access off,
 * wide viewport + overview, no pinch zoom, algorithmic darkening off.
 *
 * The user agent comes from [HttpDefaults] like every other request this app
 * makes, but it is built from the platform WebView's real mobile identity plus
 * the app token. A short product-only UA made sites serve their desktop layout;
 * the platform tokens are what make them choose the mobile page.
 */
object WebViewFactory {
    fun create(
        context: Context,
        events: ClientEvents,
        blocklistState: BlocklistState,
    ): WebView {
        val webView = BrowseWebView(context)
        webView.settings.apply {
            // A browser requires JavaScript; XSS risk is accepted by design.
            javaScriptEnabled = true
            // The platform's mobile UA plus the app token. Do not replace it with
            // a short product-only string: sites would serve their desktop layout.
            userAgentString = HttpDefaults.userAgent(context)
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            // Kotlin property synthesis fails for the supportZoom() getter; set explicitly.
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        webView.webViewClient = BrowserWebViewClient(
            blocklist = { blocklistState.hosts },
            blockingEnabled = { blocklistState.enabled },
            events = events,
        )
        webView.webChromeClient = BrowserWebChromeClient(events)
        webView.setBackgroundColor(LIGHT_BACKGROUND)
        return webView
    }

    const val LIGHT_BACKGROUND: Int = 0xFFFFFFFF.toInt()
    const val DARK_BACKGROUND: Int = 0xFF101418.toInt()
}
