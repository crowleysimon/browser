package com.crowleysimon.browser.web

import android.graphics.Color
import android.view.ContextThemeWrapper
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.R
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.net.HttpDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The WebView the app actually browses with, built by the real factory.
 *
 * The user agent matters twice over. A page must be able to tell which app
 * loaded it, and — the part that was broken — it must be the *same* string
 * the app sends over OkHttp. Two answers would mean a page sees one client in
 * its request log and a different one in its navigator, which is both a
 * privacy smell and impossible to attribute.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WebViewFactoryTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun create(
        context: android.content.Context = this.context,
    ): WebView = WebViewFactory.create(
        context = context,
        events = FakeEvents(),
        blocklistState = BlocklistState(),
    )

    @Test
    fun webView_userAgentIsMobile() {
        val userAgent = create().settings.userAgentString

        assertTrue(
            "a UA without Mobile makes sites serve their wide desktop layout: $userAgent",
            userAgent.contains("Mobile"),
        )
    }

    @Test
    fun webView_identifiesItselfWithTheSharedUserAgent() {
        val settings = create().settings

        assertEquals(
            "the WebView must send the app's shared browsing identity",
            HttpDefaults.userAgent(context),
            settings.userAgentString,
        )
    }

    @Test
    fun webView_userAgentIsNotTheFrameworkDefault() {
        // The unconfigured default names the framework, not the app. Read it
        // off a WebView this factory never touched rather than hardcoding it,
        // so this cannot drift with the platform.
        val frameworkDefault = WebView(context).settings.userAgentString
        val configured = create().settings.userAgentString

        assertNotEquals(
            "the WebView still carries the framework default, so a page cannot " +
                "tell this browser from any other",
            frameworkDefault,
            configured,
        )
        assertFalse("must not be blank", configured.isBlank())
    }

    @Test
    fun webView_userAgentIdentifiesTheApp() {
        assertTrue(
            "the token must name the app so a server can attribute the request",
            create().settings.userAgentString.endsWith(HttpDefaults.APP_TOKEN),
        )
    }

    @Test
    fun webView_stillConfiguresTheRestOfItsSettings() {
        val settings: WebSettings = create().settings

        assertTrue(settings.javaScriptEnabled)
        assertTrue(settings.domStorageEnabled)
        assertTrue(settings.useWideViewPort)
        assertTrue(settings.loadWithOverviewMode)
        assertFalse(settings.builtInZoomControls)
        assertFalse(settings.displayZoomControls)
        assertTrue(settings.mediaPlaybackRequiresUserGesture)
        assertFalse(settings.allowFileAccess)
        assertFalse(settings.allowContentAccess)
        assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, settings.mixedContentMode)
    }

    private fun assertThemeIsLight(context: android.content.Context) {
        val attrs = context.theme.obtainStyledAttributes(intArrayOf(android.R.attr.isLightTheme))
        val isLight = try {
            attrs.getBoolean(0, false)
        } finally {
            attrs.recycle()
        }

        assertTrue(
            "a dark app theme makes WebView advertise prefers-color-scheme: dark, " +
                "so sites pick dark styles even when Night mode is off",
            isLight,
        )
    }

    @Test
    fun webView_requestsLightColorSchemeUntilNightModeOverridesIt() {
        val themed = ContextThemeWrapper(context, R.style.Theme_Browser)

        assertThemeIsLight(create(themed).context)
    }

    @Test
    fun webView_canvasStartsWhiteForPagesWithoutTheirOwnBackground() {
        assertEquals(
            "pages that rely on the browser's default canvas need a light background; " +
                "a dark canvas renders default black text unreadable",
            Color.WHITE,
            shadowOf(create()).backgroundColor,
        )
    }
}
