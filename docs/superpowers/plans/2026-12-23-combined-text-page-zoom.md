# Combined Text and Page Zoom Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `1`/`3` step text zoom by ±10 points and page zoom by ±5 points, persisted and controllable from Settings, without touching the hint bar.

**Architecture:** Add page zoom alongside text zoom in `SettingsStore`, `BrowseState`/`BrowseViewModel`, and `SettingsViewModel`. `BrowseScreen` applies page zoom to its WebView via `WebView.zoomBy` using a tracked applied percentage, while existing text zoom stays `WebSettings.textZoom`. Settings gains a dedicated Page zoom row.

**Tech Stack:** Kotlin, Jetpack Compose, Android WebView, DataStore Preferences, Hilt, Robolectric/JUnit4.

**Spec:** `docs/superpowers/specs/2026-12-23-combined-text-page-zoom-design.md`

## Global Constraints

- Text and page zoom bounds are 50–200%; defaults are 100%.
- Keypad `1` / `3` step text by −10 / +10 and page by −5 / +5 together.
- Do not change the browse hint bar contents or layout.
- Preserve the user's existing uncommitted `HeaderScrollController` work in `BrowseScreen.kt` and `BrowseScreenRenderTest.kt`.
- Run `./gradlew :app:lintDebug --console=plain` and `./gradlew :app:testDebugUnitTest --console=plain` separately.
- Page zoom uses native WebView page zoom, not CSS zoom on the document.

## Review Focus

- Pressing `1` at 50% or `3` at 200% must clamp both values and never call `zoomBy` with an invalid factor.
- A stored non-default page zoom must be applied when Browse opens a fresh WebView.
- Opening Settings must show independent Text zoom and Page zoom values, and row numbers after Page zoom must shift once everywhere.
- Stored settings restored across store restart must still default missing page zoom to 100%.
- The hint bar must not gain zoom hints.

---

### Task 1: Persist page zoom in SettingsStore

**Files:**
- Modify: `app/src/main/java/com/crowleysimon/browser/settings/SettingsStore.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/settings/SettingsStoreTest.kt`

**Interfaces:**
- Produces: `SettingsStore.pageZoomPercent: Flow<Int>`, `suspend fun SettingsStore.setPageZoomPercent(percent: Int)`, companion constants `DEFAULT_PAGE_ZOOM = 100`, `MIN_PAGE_ZOOM = 50`, `MAX_PAGE_ZOOM = 200`, `PAGE_ZOOM_KEY = intPreferencesKey("page_zoom_percent")`.

- [ ] **Step 1: Write failing SettingsStore tests**

Add assertions in `defaults_areDdg100TrueFalseNull` that `store.pageZoomPercent.first() == 100`. Extend `setters_roundTrip` to set `125` and assert it. Add:

```kotlin
@Test
fun pageZoom_isClampedToItsBounds() = runTest(dispatcher) {
    val (store, _) = newStore()
    store.setPageZoomPercent(10)
    assertEquals(SettingsStore.MIN_PAGE_ZOOM, store.pageZoomPercent.first())
    store.setPageZoomPercent(500)
    assertEquals(SettingsStore.MAX_PAGE_ZOOM, store.pageZoomPercent.first())
}
```

- [ ] **Step 2: Run the focused test and confirm failure**

Run: `./gradlew :app:testDebugUnitTest --tests com.crowleysimon.browser.settings.SettingsStoreTest --console=plain`
Expected: compile failure because page zoom API is missing.

- [ ] **Step 3: Implement the flow, setter, and constants**

Add the page zoom flow mapped from `PAGE_ZOOM_KEY` with default `DEFAULT_PAGE_ZOOM`, and setter clamping with `coerceIn(MIN_PAGE_ZOOM, MAX_PAGE_ZOOM)`. Keep text zoom unchanged.

- [ ] **Step 4: Run the focused test**

Run: `./gradlew :app:testDebugUnitTest --tests com.crowleysimon.browser.settings.SettingsStoreTest --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit only these files**

```bash
git add app/src/main/java/com/crowleysimon/browser/settings/SettingsStore.kt app/src/test/java/com/crowleysimon/browser/settings/SettingsStoreTest.kt
git commit -m "feat: persist page zoom in settings"
```

---

### Task 2: Step text and page zoom together in Browse

**Files:**
- Modify: `app/src/main/java/com/crowleysimon/browser/ui/screens/browse/BrowseViewModel.kt`
- Modify: `app/src/main/java/com/crowleysimon/browser/web/PageZoom.kt` (new)
- Test: `app/src/test/java/com/crowleysimon/browser/ui/screens/browse/BrowseViewModelTest.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/ui/screens/browse/BrowseNightZoomTest.kt`

**Interfaces:**
- Produces: `BrowseState.pageZoom: Int = 100`; `BrowseViewModel.adjustZoom(delta: Int)` updates text by `delta` and page by `delta / 2`, clamping each to 50–200; `PageZoom.factor(fromPercent: Int, toPercent: Int): Float = toPercent.toFloat() / fromPercent.toFloat()`.
- Consumes: `SettingsStore.pageZoomPercent`, `setPageZoomPercent` from Task 1.

- [ ] **Step 1: Write failing ViewModel tests**

Update `BrowseNightZoomTest.adjustZoom_persistsToSettings` to assert `pageZoom == 105`, `state.value.pageZoom == 105`, and `settings.pageZoomPercent.first() == 105`. Update `BrowseViewModelTest.adjustZoom_clampsAtBounds` to pin text 90/50/200 and page 95/50/200 after the same steps. Add a `PageZoom` test asserting `factor(100, 105) == 1.05f` and `factor(105, 100) == 100f / 105f` with tolerance.

- [ ] **Step 2: Run focused tests and confirm failure**

Run: `./gradlew :app:testDebugUnitTest --tests com.crowleysimon.browser.ui.screens.browse.BrowseNightZoomTest --tests com.crowleysimon.browser.ui.screens.browse.BrowseViewModelTest --console=plain`
Expected: compile failure because `pageZoom` and `PageZoom` do not exist yet.

- [ ] **Step 3: Implement Browse state, collector, stepping, and PageZoom**

Add `val pageZoom: Int = 100` to `BrowseState`. Collect `settings.pageZoomPercent` into state in `init`. In `adjustZoom(delta)`, compute both next values, store both synchronously in `_state`, and launch persistence for both. Add `PageZoom.factor` as a pure helper.

- [ ] **Step 4: Run focused tests**

Run the command from Step 2.
Expected: PASS.

- [ ] **Step 5: Commit only these files**

```bash
git add app/src/main/java/com/crowleysimon/browser/ui/screens/browse/BrowseViewModel.kt app/src/main/java/com/crowleysimon/browser/web/PageZoom.kt app/src/test/java/com/crowleysimon/browser/ui/screens/browse/BrowseViewModelTest.kt app/src/test/java/com/crowleysimon/browser/ui/screens/browse/BrowseNightZoomTest.kt
git commit -m "feat: step text and page zoom together"
```

---

### Task 3: Apply page zoom to the Browse WebView

**Files:**
- Modify: `app/src/main/java/com/crowleysimon/browser/ui/screens/browse/BrowseScreen.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/ui/screens/browse/BrowseScreenRenderTest.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/BrowseFlowTest.kt`

**Interfaces:**
- Consumes: `BrowseState.pageZoom`, `PageZoom.factor`.
- Produces: `BrowseScreen` tracks `appliedPageZoom` per WebView, calls `webView.zoomBy(PageZoom.factor(appliedPageZoom, target))` when its target changes, then updates `appliedPageZoom`; no call at 100%.

- [ ] **Step 1: Write failing Browse application tests**

In `BrowseScreenRenderTest`, add a test rendering with `BrowseState(pageZoom = 100)` and verify the page opens without a page-zoom call, then a state update to `pageZoom = 105` triggers `zoomBy(1.05f)` (use the test seam/recording available in the WebView or a pure `PageZoomApplier` test if Robolectric cannot observe native zoom; production must still invoke `WebView.zoomBy`). In `BrowseFlowTest`, update key-zoom assertions to also await `settings.pageZoomPercent == 105` and `110/105` ratio, and verify stored page zoom is applied when Browse opens.

- [ ] **Step 2: Run focused tests and confirm failure**

Run: `./gradlew :app:testDebugUnitTest --tests com.crowleysimon.browser.BrowseFlowTest --tests com.crowleysimon.browser.ui.screens.browse.BrowseScreenRenderTest --console=plain`
Expected: failure showing page zoom not applied/persisted.

- [ ] **Step 3: Implement WebView page zoom application**

Add a `remember(webView) { mutableIntStateOf(100) }` applied percentage and a `LaunchedEffect(state.pageZoom)` that calls `webView.zoomBy(PageZoom.factor(appliedPageZoom, target))` only when different. Keep `LaunchedEffect(state.zoom)` for `settings.textZoom`. Do not touch the hint bar or the user's HeaderScrollController code.

- [ ] **Step 4: Run focused tests**

Run the command from Step 2.
Expected: PASS.

- [ ] **Step 5: Commit only these files**

```bash
git add app/src/main/java/com/crowleysimon/browser/ui/screens/browse/BrowseScreen.kt app/src/test/java/com/crowleysimon/browser/ui/screens/browse/BrowseScreenRenderTest.kt app/src/test/java/com/crowleysimon/browser/BrowseFlowTest.kt
git commit -m "feat: apply page zoom to the browse webview"
```

---

### Task 4: Add Page zoom row to Settings and update row-number tests

**Files:**
- Modify: `app/src/main/java/com/crowleysimon/browser/ui/screens/settings/SettingsViewModel.kt`
- Modify: `app/src/main/java/com/crowleysimon/browser/ui/screens/settings/SettingsScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/test/java/com/crowleysimon/browser/ui/screens/settings/SettingsViewModelTest.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/ui/screens/settings/SettingsScreenRenderTest.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/SettingsFlowTest.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/SettingsEffectFlowTest.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/ContractsFlowTest.kt`
- Test: `app/src/test/java/com/crowleysimon/browser/BlocklistFlowTest.kt`

**Interfaces:**
- Produces: `SettingsKind.PAGE_ZOOM`; `SettingsViewModel.adjust(PAGE_ZOOM, left)` steps ±5 and persists; default row `"page_zoom"` immediately after `"zoom"`; `R.string.settings_page_zoom = "Page zoom"`.
- Consumes: `SettingsStore.pageZoomPercent`, `setPageZoomPercent` from Task 1.

- [ ] **Step 1: Write failing Settings tests**

Update `SettingsViewModelTest.rows_reflectDefaults` expected order to include `PAGE_ZOOM` after `TEXT_ZOOM`; add `adjust_pageZoomClamps` asserting 55/50/200 bounds. Update `SettingsScreenRenderTest` row numbers for everything after Page zoom (Text zoom stays 2, Page zoom is 3, Ad blocking 4, Update 5, Night 6, Hint 7, Clear 8, Licences 9) and assert `"3 Page zoom: 100%"` plus an adjust/tap test. Update each flow test's Settings row indices and labels accordingly.

- [ ] **Step 2: Run focused Settings tests and confirm failure**

Run: `./gradlew :app:testDebugUnitTest --tests com.crowleysimon.browser.ui.screens.settings.SettingsViewModelTest --tests com.crowleysimon.browser.ui.screens.settings.SettingsScreenRenderTest --console=plain`
Expected: compile failure because `PAGE_ZOOM` and label are missing.

- [ ] **Step 3: Implement the Settings row**

Add `PAGE_ZOOM` to `SettingsKind`, collect `settings.pageZoomPercent`, add ±5 adjust handling, include it in `activate` and `defaultRows` after `TEXT_ZOOM`. Add to `ADJUSTABLE_KINDS`, map label to `R.string.settings_page_zoom`, and add the string. Update flow row numbers and down-to indices exactly as pinned in Step 1.

- [ ] **Step 4: Run focused Settings tests and flow tests**

Run the command from Step 2 plus the updated flow tests.
Expected: PASS.

- [ ] **Step 5: Commit only these files**

```bash
git add app/src/main/java/com/crowleysimon/browser/ui/screens/settings/SettingsViewModel.kt app/src/main/java/com/crowleysimon/browser/ui/screens/settings/SettingsScreen.kt app/src/main/res/values/strings.xml app/src/test/java/com/crowleysimon/browser/ui/screens/settings/SettingsViewModelTest.kt app/src/test/java/com/crowleysimon/browser/ui/screens/settings/SettingsScreenRenderTest.kt app/src/test/java/com/crowleysimon/browser/SettingsFlowTest.kt app/src/test/java/com/crowleysimon/browser/SettingsEffectFlowTest.kt app/src/test/java/com/crowleysimon/browser/ContractsFlowTest.kt app/src/test/java/com/crowleysimon/browser/BlocklistFlowTest.kt
git commit -m "feat: expose page zoom in settings"
```

---

### Task 5: Full verification

- [ ] **Step 1: Run lint alone**

Run: `./gradlew :app:lintDebug --console=plain`
Expected: BUILD SUCCESSFUL with no new errors.

- [ ] **Step 2: Run unit tests alone**

Run: `./gradlew :app:testDebugUnitTest --console=plain`
Expected: all tests PASS.

- [ ] **Step 3: Report outcomes**

Summarize changes, verification results, and any modal-zoom limitation observed. Ensure the hint bar was not modified.
