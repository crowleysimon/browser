package com.crowleysimon.browser.ui.tabs

import android.os.Bundle
import com.crowleysimon.browser.ui.tabs.TabManager.Companion.MAX_SNAPSHOT_BYTES

/** Conservative estimated bytes of metadata-backed Bundles; never an exact heap measurement. */
internal fun Bundle.deepSize(): Int {
    // WebView snapshots must not be put into Activity saved state. Parcelable binary
    // payloads (including nested history) are bounded separately by their count cap.
    return runCatching {
        val parcel = android.os.Parcel.obtain()
        try {
            parcel.writeBundle(this)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }.getOrDefault(MAX_SNAPSHOT_BYTES + 1)
}
