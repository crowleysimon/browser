# Security policy

## Supported versions

Fixes are applied to the `main` branch. There are no maintained release branches.

## Reporting a vulnerability

Please report security issues privately through GitHub's
[security advisories](../../security/advisories/new) for this repository rather than
opening a public issue. Include the app version, device and Android version, and steps
to reproduce.

## Scope

Browser has no accounts, no analytics, and no tracking (`android:allowBackup="false"`,
`android:usesCleartextTraffic="false"`). `app/src/main/AndroidManifest.xml` declares
`android.permission.INTERNET` only.

Areas worth scrutinising include:

- **HTTPS-only enforcement (`UrlRules`, `BrowserWebViewClient`)**: non-`https://`
  navigations must be refused before loading; mixed content is set to
  `MIXED_CONTENT_NEVER_ALLOW`, third-party cookies are disabled, and WebView
  `allowFileAccess` / `allowContentAccess` are off.
- **JavaScript & Readability/LinkMode injection (`WebViewFactory`, `ReaderEngine`,
  `LinkMode`)**: JavaScript is enabled by necessity for browsing (`SetJavaScriptEnabled`
  lint suppressed); Reader extraction and LinkMode overlays must not allow untrusted
  page content to escalate privileges or inject into local reader HTML templates.
- **Intent handling (`IncomingBrowserIntent`, `CrossAppIntents`)**: `MainActivity`
  accepts external `VIEW` intents for `http`/`https` schemes and hands off external
  feed schemes (`feed:`, `itpc:`, `pcast:`, `podcast:`, `podcasts:`) and `ACTION_SEND`
  shares; malformed URIs or scheme confusion must be rejected safely.
- **Blocklist updater (`BlocklistUpdater`)**: manual user-triggered fetch over HTTPS
  from `https://pgl.yoyo.org/...` with HTML/size validation and atomic rename in
  app-private `filesDir`.
- **Optional release crash reporting (`sentry-android-gradle`)**: release builds only
  (skipped when `FLAG_DEBUGGABLE` is set), crash/ANR/app-start timing only
  (`isEnableAutoSessionTracking = false`, bytecode tracing instrumentation and auto
  integrations disabled). `sentry.dsn` and mapping upload credentials (`sentry.org`,
  `sentry.authToken`) are read from gitignored `local.properties` or Gradle properties
  and never committed; an empty `sentry.dsn` leaves Sentry disabled.
