package com.crowleysimon.browser.web

import android.net.Uri
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.reader.ReaderDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Capture-all events fake. */
class FakeEvents : ClientEvents {
    val progress = mutableListOf<Int>()
    val titles = mutableListOf<String>()
    val finishedUrls = mutableListOf<String>()
    val refusedUrls = mutableListOf<String>()
    val errorUrls = mutableListOf<String>()
    val errors = mutableListOf<String>()
    var blocked = 0

    override fun onProgress(percent: Int) { progress.add(percent) }
    override fun onTitle(title: String) { titles.add(title) }
    override fun onPageFinished(url: String) { finishedUrls.add(url) }
    override fun onHttpRefused(url: String) { refusedUrls.add(url) }
    override fun onLoadError(url: String, description: String) {
        errorUrls.add(url)
        errors.add(description)
    }
    override fun onBlockedRequest() { blocked++ }
}

class FakeRequest(private val url: String, private val mainFrame: Boolean = true) : WebResourceRequest {
    val uri = Uri.parse(url)
    override fun getUrl(): Uri = uri
    override fun isForMainFrame(): Boolean = mainFrame
    override fun isRedirect(): Boolean = false
    override fun hasGesture(): Boolean = false
    override fun getMethod(): String = "GET"
    override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
}

private fun constructNoArg(className: String): Any {
    val constructor = Class.forName(className).declaredConstructors.first { it.parameterCount == 0 }
    constructor.isAccessible = true
    return constructor.newInstance()
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowserWebViewClientTest {
    private fun webView(): WebView = WebView(androidx.test.core.app.ApplicationProvider.getApplicationContext())

    private fun client(events: FakeEvents, blockingEnabled: Boolean = true, hosts: Set<String> = emptySet()) =
        BrowserWebViewClient(
            blocklist = { hosts },
            blockingEnabled = { blockingEnabled },
            events = events,
        )

    @Test
    fun shouldOverrideUrlLoading_refusesHttp() {
        val events = FakeEvents()
        val result = client(events).shouldOverrideUrlLoading(webView(), FakeRequest("http://example.com"))
        assertEquals(true, result)
        assertEquals(listOf("http://example.com"), events.refusedUrls)
    }

    @Test
    fun shouldOverrideUrlLoading_allowsHttps() {
        val events = FakeEvents()
        val result = client(events).shouldOverrideUrlLoading(webView(), FakeRequest("https://example.com"))
        assertEquals(false, result)
        assertTrue(events.refusedUrls.isEmpty())
    }

    @Test
    fun onReceivedError_mainFrameForwarded() {
        val events = FakeEvents()
        // The deprecated 4-arg variant is main-frame-only by contract.
        client(events).onReceivedError(webView(), -1, "net down", "https://a.com")
        assertEquals(1, events.errors.size)
        assertEquals("net down", events.errors[0])
        // The sink needs the failing destination, not just the reason.
        assertEquals(listOf("https://a.com"), events.errorUrls)
    }

    @Test
    fun onReceivedSslError_cancelsAndReports() {
        val events = FakeEvents()
        val fakeHandler = constructNoArg("android.webkit.SslErrorHandler")
        client(events).onReceivedSslError(webView(), fakeHandler as SslErrorHandler, null)
        assertEquals(1, events.errors.size)
    }

    @Test
    fun onPageFinished_forwardsUrl() {
        val events = FakeEvents()
        client(events).onPageFinished(webView(), "https://done.com")
        assertEquals(listOf("https://done.com"), events.finishedUrls)
    }

    @Test
    fun chromeClient_forwardsProgressAndTitle() {
        val events = FakeEvents()
        val chrome = BrowserWebChromeClient(events)
        chrome.onProgressChanged(webView(), 50)
        chrome.onReceivedTitle(webView(), "Title")
        assertEquals(listOf(50), events.progress)
        assertEquals(listOf("Title"), events.titles)
    }

    @Test
    fun shouldInterceptRequest_blockedHostReturnsEmptyResponse() {
        val events = FakeEvents()
        val response = client(events, hosts = setOf("ads.example.com"))
            .shouldInterceptRequest(webView(), FakeRequest("https://ads.example.com/x.png"))
        assertNotNull(response)
        assertEquals(1, events.blocked)
    }

    @Test
    fun shouldInterceptRequest_subdomainOfBlockedHostBlocked() {
        val events = FakeEvents()
        val response = client(events, hosts = setOf("example.com"))
            .shouldInterceptRequest(webView(), FakeRequest("https://ads.a.example.com/x.png"))
        assertNotNull(response)
        assertEquals(1, events.blocked)
    }

    @Test
    fun shouldInterceptRequest_unblockedHostPasses() {
        val events = FakeEvents()
        val response = client(events, hosts = setOf("ads.example.com"))
            .shouldInterceptRequest(webView(), FakeRequest("https://example.com/x.png"))
        assertEquals(null, response)
        assertEquals(0, events.blocked)
    }

    @Test
    fun shouldInterceptRequest_disabledSkipsAllChecks() {
        val events = FakeEvents()
        val response = client(events, blockingEnabled = false, hosts = setOf("ads.example.com"))
            .shouldInterceptRequest(webView(), FakeRequest("https://ads.example.com/x.png"))
        assertEquals(null, response)
        assertEquals(0, events.blocked)
    }

    @Test
    fun shouldInterceptRequest_doesNotTouchWebViewOffMainThread() {
        val events = FakeEvents()
        val browserClient = client(events, hosts = setOf("ads.example.com"))
        val view = object : WebView(ApplicationProvider.getApplicationContext()) {
            override fun getUrl(): String? =
                throw AssertionError("WebView.getUrl() must only be called on the main thread")
        }
        var failure: Throwable? = null
        val worker = Thread {
            failure = runCatching {
                browserClient.shouldInterceptRequest(view, FakeRequest("https://ads.example.com/x.png"))
            }.exceptionOrNull()
        }
        worker.start()
        worker.join(5_000)
        assertFalse("interception worker hung", worker.isAlive)
        assertNull("shouldInterceptRequest touched the WebView off the main thread", failure)
    }

    @Test
    fun shouldInterceptRequest_blocksReaderSubresourcesFromTrackedPageUrl() {
        val events = FakeEvents()
        val browserClient = client(events)
        val view = webView()
        browserClient.onPageFinished(view, ReaderDocument.BASE_URL)

        val subresource = browserClient.shouldInterceptRequest(
            view,
            FakeRequest("https://one.example/tracker.png", mainFrame = false),
        )
        assertEquals(403, subresource?.statusCode)
        assertNull(
            "outgoing main-frame navigation from Reader must stay available",
            browserClient.shouldInterceptRequest(view, FakeRequest("https://one.example/", mainFrame = true)),
        )
    }
}
