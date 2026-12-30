package com.crowleysimon.browser.web

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.webkit.WebView

/**
 * The browsing WebView, with an accessibility tree limited to what is actually
 * on screen.
 *
 * WebView's virtual tree covers the full document, so a long result page hands
 * a screen reader rows that sit below the viewport. Those rows carry clipped or
 * empty bounds and cannot be reached; [ExposableNode] drops them while keeping
 * every visible node (see [ExposableNode] for why the inverted rectangles are
 * unusable). Non-node provider calls delegate to WebView unchanged.
 */
internal class BrowseWebView(context: Context) : WebView(context) {
    private var cachedDelegate: AccessibilityNodeProvider? = null
    private var cachedProvider: FilteringProvider? = null

    override fun loadUrl(url: String) {
        notifyRequestedUrl(url)
        super.loadUrl(url)
    }

    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        notifyRequestedUrl(url)
        super.loadUrl(url, additionalHttpHeaders)
    }

    override fun loadDataWithBaseURL(
        baseUrl: String?,
        data: String,
        mimeType: String?,
        encoding: String?,
        historyUrl: String?,
    ) {
        if (baseUrl != null) notifyRequestedUrl(baseUrl)
        super.loadDataWithBaseURL(baseUrl, data, mimeType, encoding, historyUrl)
    }

    private fun notifyRequestedUrl(url: String) {
        (webViewClient as? BrowserWebViewClient)?.onPageLoadRequested(url)
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? {
        val delegate = super.getAccessibilityNodeProvider() ?: return null
        if (delegate !== cachedDelegate) {
            cachedDelegate = delegate
            cachedProvider = FilteringProvider(delegate)
        }
        return cachedProvider
    }

    private inner class FilteringProvider(
        private val delegate: AccessibilityNodeProvider,
    ) : AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
            val node = delegate.createAccessibilityNodeInfo(virtualViewId) ?: return null
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            return if (
                ExposableNode.isExposable(
                    bounds = bounds,
                    text = node.text,
                    screenWidth = resources.displayMetrics.widthPixels,
                    screenHeight = resources.displayMetrics.heightPixels,
                )
            ) {
                node
            } else {
                null
            }
        }

        override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean =
            delegate.performAction(virtualViewId, action, arguments)

        override fun findAccessibilityNodeInfosByText(
            text: String?,
            virtualViewId: Int,
        ): MutableList<AccessibilityNodeInfo>? =
            delegate.findAccessibilityNodeInfosByText(text, virtualViewId)

        override fun findFocus(focus: Int): AccessibilityNodeInfo? = delegate.findFocus(focus)

        override fun addExtraDataToAccessibilityNodeInfo(
            virtualViewId: Int,
            info: AccessibilityNodeInfo,
            extraDataKey: String,
            arguments: Bundle?,
        ) = delegate.addExtraDataToAccessibilityNodeInfo(
            virtualViewId,
            info,
            extraDataKey,
            arguments,
        )
    }
}
