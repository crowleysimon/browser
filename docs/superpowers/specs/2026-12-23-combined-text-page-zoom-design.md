# Combined text and page zoom

## Intent

Some pages open a modal taller than the screen that does not respond to the
keypad's Up/Down scrolling. The existing `1`/`3` keys step text zoom, but text
zoom alone does not change the page scale. Make `1`/`3` a predictable escape
hatch by stepping both text and page zoom together.

## Goals

- `1` steps text zoom down by 10 percentage points and page zoom down by 5.
- `3` steps both up by the same amounts.
- Text and page zoom each clamp to 50–200% and persist in `SettingsStore`.
- Settings exposes page zoom separately from text zoom so either can be reset.
- Applying a stored page zoom when a page opens works without re-pressing `1`/`3`.
- Existing hint bar contents and layout stay unchanged.

## Non-goals

- Do not guess and scroll inner modal containers from JavaScript.
- Do not change the hint bar to advertise zoom.
- Do not rework Reader CSS or page scrolling beyond applying page zoom to the
  same WebView.

## Approaches considered

1. **Find and scroll a modal's active scroll container from JavaScript.**
   Rejected: heuristic selection of a scrollable element can hijack normal
   page scrolling or pick the wrong scroller on complex pages.
2. **Combined text and page zoom via the keypad (chosen).** Deterministic and
   page-agnostic. It does not guarantee a fixed-height clipped modal reveals
   its content, but it gives a predictable, global way to fit more on screen
   and is useful beyond modals.

## Design

- `SettingsStore` gains `pageZoomPercent`, `setPageZoomPercent`, and page zoom
  bounds/defaults matching text zoom (50, 100, 200). Keys are separate from the
  existing text zoom key.
- `BrowseState` gains `pageZoom: Int = 100`. `BrowseViewModel` collects the
  stored value and `adjustZoom(delta)` applies the text delta (10) and half
  that delta (5) to page zoom, clamping both before persisting.
- `BrowseScreen` keeps applying `settings.textZoom`, and applies page zoom with
  WebView's native page zoom (`zoomBy`) as an absolute target tracked from the
  previously applied percentage. A stored zoom is applied when the screen
  opens; live key changes scale by the ratio of new to previous percentage.
- Settings gets a separate **Page zoom** row next to **Text zoom**, stepped by
  ±5 with Left/Right/OK. Row numbering shifts down by one after it.
- The browse hint bar is untouched.

## Verification

- Unit tests for store defaults/round-trip/clamping and ViewModel combined
  stepping/bounds/persistence.
- Settings tests and flow tests for the new row and updated row numbers.
- Browse live-flow tests pinning key persistence and live WebView application.
- Separate `./gradlew :app:lintDebug --console=plain` and
  `./gradlew :app:testDebugUnitTest --console=plain` runs.
