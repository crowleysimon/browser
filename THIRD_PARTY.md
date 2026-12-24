# Third-party software

This project depends on and bundles the following open-source software. Licences are
as declared in each library's published metadata. Full licence texts are distributed
with the libraries and included in the in-app Licences screen sources.

## Apache License 2.0

- `family-ui` — shared keypad-first Compose components, theme, icons, and contracts
  (<https://github.com/crowleysimon/family-ui>)
- AndroidX: `core-ktx`, `activity-compose`, `lifecycle-runtime-compose`,
  `lifecycle-viewmodel-compose`, Compose UI / Graphics / Material 3 (via `compose-bom`),
  Room (`room-runtime`, `room-ktx`, `room-testing`), DataStore
  (`datastore-preferences`), `androidx.hilt` (`hilt-lifecycle-viewmodel-compose`),
  `profileinstaller`, `benchmark-macro-junit4`, and AndroidX Test (`androidx.test.ext:junit`)
- Dagger / Hilt (<https://github.com/google/dagger>)
- OkHttp (<https://github.com/square/okhttp>) and OkHttp MockWebServer (test only)
- `kotlinx.coroutines` test library (<https://github.com/Kotlin/kotlinx.coroutines>)
- AppCompat (<https://github.com/androidx/androidx>) — test only (Robolectric component factory)

## MIT License

- Sentry Android SDK (`io.sentry:sentry-android`) — optional release-build crash, ANR,
  and app-start reporting; ships native crash-handler libraries (`libsentry.so`,
  `libsentry-android.so`) (<https://github.com/getsentry/sentry-java>)
- Jsoup HTML parser and allowlist sanitizer (<https://jsoup.org/>)
- Robolectric (<https://github.com/robolectric/robolectric>) — test only

## Eclipse Public License 1.0

- JUnit 4 (<https://github.com/junit-team/junit4>) — test only

## Bundled assets

- **Readability.js** (`app/src/main/assets/readability/Readability.js`) — Apache
  License 2.0. Mozilla Readability (based on Arc90's readability.js), used for local
  reader-mode article extraction.
- **Peter Lowe's Ad and tracking server list** (`app/src/main/assets/ad_hosts.txt`) —
  MIT License. Copyright Peter Lowe (<https://pgl.yoyo.org/adservers/>). Refreshed via
  `tools/fetch-blocklist.sh`.
