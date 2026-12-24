<div align="center">

# Browser

**A keypad-first Android WebView browser with host ad-blocking and Readability reader mode.**

[![CI](https://github.com/crowleysimon/browser/actions/workflows/ci.yml/badge.svg)](https://github.com/crowleysimon/browser/actions/workflows/ci.yml)
![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?logo=android&logoColor=white)
![Kotlin · Jetpack Compose](https://img.shields.io/badge/Kotlin_%C2%B7_Jetpack_Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

</div>

<p align="center"><img src="docs/screenshots/reader-light.png" width="240" alt="Browser reader mode displaying the Nokia 3310 Wikipedia article in light theme" />&nbsp;&nbsp;<img src="docs/screenshots/home-dark.png" width="240" alt="Browser home screen showing recently visited pages in dark theme" /></p>

Full-size mobile browsers bury narrow keypad screens under tiny tap targets, pop-ups, and multi-finger gestures. Browser wraps Android's WebView in D-pad quarter-page scrolling, numbered link selection, one-key Readability.js reader mode, and built-in host ad-blocking — so reading an article, switching tabs, or saving a feed takes a few thumb presses on the physical keypad while touch remains available whenever you want it.

## Highlights

- **Browsing & tabs** — single reused WebView with quarter-page D-pad scrolling, history back/forward, multi-tab switching (`4`/`6` or tab switcher on `0`), link numbering (`5`), page reload (`8`), and text zoom (`1`/`3`, 50–200%). At most 20 tabs are open; the oldest non-active tab is evicted at the cap. Four LRU WebView snapshots are retained in process memory (512 KiB each / 2 MiB total maximum, never in Activity saved state).
- **Host ad-blocking** — every request passes through `shouldInterceptRequest` against an in-memory host set (Peter Lowe's list, bundled in `assets/ad_hosts.txt`), with manual HTTPS list updates in Settings and no heavy CSS element-hiding engine. Updates are single-flight and atomically replace a last-good list after bounded 8 MiB / 200,000-rule downloads.
- **Reader mode** — Mozilla `Readability.js` injected on `*` extracts article title, byline, and body into a locally rendered, sanitized HTML template (light and dark variants). Reader uses `https://reader.local/`, disables JavaScript, forbids scripts/plugins/forms in its CSP, and makes no image/media subresource requests. Safe HTTP(S) links resolve against the source before moving to the local origin.
- **Night mode** — `#` toggles a colour-override stylesheet on normal pages and the dark reader template, persisted locally.
- **Page actions & cross-app handoff** — `7` opens Page actions to share pages, send extracted Reader articles via `ACTION_SEND` (e.g. to Notes), subscribe to discovered RSS/podcast feeds (`feed:` / `ACTION_SEND`), or open Settings without leaving the page. Also accepts incoming `http`/`https` `ACTION_VIEW` intents.
- **Library & search** — local Room bookmarks and browsing history with ranked address-bar autocomplete across both, plus configurable search engine (DuckDuckGo default, Startpage, Google, Bing).
- **Settings** — search engine, default text zoom, ad blocking toggle and manual blocklist update, night mode, hint-bar style (following shared Panel preferences unless overridden locally, with **Follow family** reset), clear history, and licences.

## Keypad controls

Browse screen controls:

| Key | Action |
|---|---|
| Up / Down | Scroll page (or move link selection in Link mode) |
| Left / Right | Web history back / forward |
| OK | Open address bar (edits refused URL or retries failed loads; opens selected link in Link mode) |
| Back | Exit Link mode → web history back → previous screen |
| Call | Open address bar (global across screens) |
| `*` | Toggle Reader mode |
| `#` | Toggle Night mode |
| `1` / `3` | Text zoom −/+ 10% (clamped 50–200%, persisted) |
| `2` | Save bookmark for current page |
| `4` / `6` | Previous / next open tab |
| `5` | Toggle Link mode (numbers visible HTTPS links `1`–`9`; `0` opens selected link in new tab) |
| `7` | Page actions (share page, save Reader article, subscribe to discovered feeds, Settings) |
| `8` | Reload current page |
| `9` | Open a new tab via the address bar |
| `0` | Open Tab switcher (`*`/Call = new tab, `#` = close focused tab) |

Lists wrap at both ends and number their first nine rows (`1`–`9` jumps to and activates a row). Hardware shortcuts are suppressed while the IME is open or a modal dialog is visible; the first `Back` dismisses the IME.

## Privacy & permissions

- **No accounts, no analytics, no tracking.** Browsing history, bookmarks, tabs, and settings stay in app-private storage (`android:allowBackup="false"` in `app/src/main/AndroidManifest.xml` keeps browsing history off cloud backup).
- **HTTPS-only WebView policy.** `android:usesCleartextTraffic="false"` is set in the manifest and `BrowserWebViewClient` / `UrlRules` refuse non-`https://` page loads with a visible error pane; third-party cookies are disabled, mixed content is never allowed, and WebView file/content URL access is disabled.
- **Outbound network requests.** `app/src/main/AndroidManifest.xml` declares `INTERNET` for user-initiated HTTPS browsing and search queries (DuckDuckGo, Startpage, Google, or Bing), manual blocklist updates triggered by the user in Settings (fetching Peter Lowe's plain-text host list over HTTPS via OkHttp), and optional release crash reporting.
- **Optional release crash reporting.** Release builds support optional Sentry crash, ANR, and app-start reporting configured via gitignored `local.properties` (`sentry.dsn`), disabled by default when left empty (and skipped in debug builds; auto-session tracking and bytecode tracing instrumentation are disabled).

## Building from source

Requires JDK 21 and Android SDK (`minSdk` 34, `compileSdk` 37.1, `targetSdk` 37).

Clone [`crowleysimon/family-ui`](https://github.com/crowleysimon/family-ui) next to this repository (`../family-ui`), or pass `-PfamilyUiDir=/path/to/family-ui` / set `FAMILY_UI_DIR`:

```sh
git clone https://github.com/crowleysimon/family-ui.git
git clone https://github.com/crowleysimon/browser.git
cd browser
```

Create a gitignored `local.properties` with `sdk.dir=/path/to/Android/Sdk` if `ANDROID_HOME` is not set. To enable release APK signing, copy `keystore.properties.example` to `keystore.properties` (gitignored) and point it at your keystore; without `keystore.properties`, `:app:assembleRelease` builds an **unsigned** APK (it does not fall back to debug signing).

Run Android Lint and Robolectric unit tests as **separate** Gradle invocations (co-running K2 FIR lint analysis with test sources can intermittently crash):

```sh
./gradlew :app:lintDebug --console=plain
./gradlew :app:testDebugUnitTest --console=plain
./gradlew :app:assembleDebug --console=plain
./gradlew :benchmark:assemble --console=plain
```

Baseline and startup profiles are stored under `app/src/main/generated/baselineProfiles/` and exercised via `:benchmark`.

### Project layout

```text
app/src/main/java/com/crowleysimon/browser/
├── BrowserApplication.kt     Application entry point and release-only Sentry init
├── IncomingBrowserIntent.kt  Incoming http/https ACTION_VIEW parser
├── MainActivity.kt           Single activity, edge-to-edge setup, key dispatch
├── block/                    BlocklistRules matcher, loader, and manual HTTPS updater
├── data/                     Room entities, DAOs, database, repositories, and licences
├── di/                       Hilt modules (database, settings, blocking, app clock)
├── net/                      Shared OkHttp/User-Agent defaults
├── reader/                   Readability.js bridge and local reader HTML template
├── settings/                 DataStore settings store and shared FamilyPreferences bridge
├── ui/                       BrowserRoot, Navigator/AppController, tabs, theme, and screens
└── web/                      WebViewFactory, WebViewClient/WebChromeClient, URL policy, LinkMode, FeedDiscovery
benchmark/                    Macrobenchmark and baseline profile generator
tools/                        Asset refresh script (fetch-blocklist.sh)
```

## Part of the keypad suite

Built for compact Android keypad phones (such as the Doov R77 Pro and Qin F25) — touch still works when you want it, but every screen is designed to be 100% usable with the physical keypad alone. All twelve apps share [`family-ui`](https://github.com/crowleysimon/family-ui):

- [Browser](https://github.com/crowleysimon/browser) — WebView browser with host ad-blocking & reader mode
- [Clock](https://github.com/crowleysimon/clock) — Alarms, timers, and stopwatch
- [Contacts](https://github.com/crowleysimon/contacts) — System address book with T9 search
- [Files](https://github.com/crowleysimon/files) — Local file manager and document picker
- [Gallery](https://github.com/crowleysimon/gallery) — Local photo and video gallery
- [Games](https://github.com/crowleysimon/games) — Offline keypad games shelf (Sudoku, 2048)
- [Launcher](https://github.com/crowleysimon/launcher) — 9-slot home screen launcher
- [Notes](https://github.com/crowleysimon/notes) — Voice-first local notes and checklists
- [Panel](https://github.com/crowleysimon/panel) — Notification & quick-settings panel
- [Podcasts](https://github.com/crowleysimon/podcasts) — Offline-capable podcast player
- [RSS](https://github.com/crowleysimon/rss) — Local RSS/Atom feed reader
- [Weather](https://github.com/crowleysimon/weather) — Local-first forecasts and radar

## License

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) for the full text.

- [CONTRIBUTING.md](CONTRIBUTING.md)
- [SECURITY.md](SECURITY.md)
- [THIRD_PARTY.md](THIRD_PARTY.md)
