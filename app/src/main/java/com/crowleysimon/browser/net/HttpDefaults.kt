package com.crowleysimon.browser.net

import android.content.Context
import android.webkit.WebSettings
import okhttp3.OkHttpClient

/**
 * The one place this app decides how it identifies itself over HTTP.
 *
 * Every client in the app is built here so that no request can go out
 * anonymously: the OSM tile policy requires an identifying `User-Agent`, and
 * even where that does not apply, an unnamed crawler is impolite to the server
 * and impossible to attribute in its logs.
 *
 * The user agent keeps the platform WebView's real browser identity and appends
 * [APP_TOKEN]. Sites use the `Mobile`/`Android`/`Chrome` tokens to choose their
 * layout; replacing the whole string with a short product token made them serve
 * their wide desktop pages, which is unusable on this screen. The trailing product
 * token keeps the app identifiable without lying about the engine.
 *
 * Tests assert the header against [userAgent] here, so a client built elsewhere
 * in the app that skips this helper shows up as a failing test rather than as an
 * anonymous request in production.
 */
object HttpDefaults {
    /** The app's product token, appended to the platform UA. */
    const val APP_TOKEN = "Browser/1.0"

    /**
     * The browsing identity: the platform's mobile WebView UA plus the app
     * token. Computed from the running WebView so its Chrome/version tokens stay
     * truthful instead of going stale in a hardcoded string.
     */
    fun userAgent(context: Context): String {
        val platform = WebSettings.getDefaultUserAgent(context)
        val mobile = if (platform.contains("Mobile", ignoreCase = true)) {
            platform
        } else {
            "$platform Mobile"
        }
        return "$mobile $APP_TOKEN"
    }

    /**
     * The shared client. [BlockingModule] provides this as a singleton, so the
     * connection pool and dispatcher are shared with the blocklist updater.
     */
    fun client(userAgent: String): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            // Set per-request rather than via an OkHttp header interceptor on the
            // builder, so the value cannot be dropped by a later `headers()` call
            // on a request this app does not own.
            val request = chain.request().newBuilder()
                .header("User-Agent", userAgent)
                .build()
            chain.proceed(request)
        }
        .build()
}
