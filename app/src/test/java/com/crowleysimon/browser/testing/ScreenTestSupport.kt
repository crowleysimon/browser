package com.crowleysimon.browser.testing

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue

/**
 * Resolves a string resource the way the screen under test will, so a copy
 * change moves the expectation with it instead of breaking a render test for
 * the wrong reason. Prefer this over pasting expected English inline.
 */
fun str(@StringRes id: Int): String =
    ApplicationProvider.getApplicationContext<Context>().getString(id)

/**
 * Fails when the hint bar is not at the bottom of the composition. These
 * screens are Columns with a weighted list above the bar; if the weight goes
 * missing the bar floats mid-screen, which no text assertion would notice.
 *
 * Measured on this Robolectric root (320x470dp): an unweighted list puts the
 * hint bar around ~0.54 of the height, a weighted one at ~0.82. A ratio is
 * used rather than a dp gap so the check does not depend on the hint bar's
 * own padding. Pass the label of the bar's LAST row — a taller bar (Browse
 * has three rows of hints) legitimately starts higher.
 */
fun SemanticsNodeInteractionsProvider.assertHintBarPinned(label: String) {
    val rootHeight = onRoot().fetchSemanticsNode().size.height
    val hintTop = onNodeWithText(label).fetchSemanticsNode().positionInRoot.y
    val ratio = hintTop.toFloat() / rootHeight
    assertTrue(
        "hint bar \"$label\" starts at ${"%.0f".format(ratio * 100)}% down a root of " +
            "height $rootHeight; a weighted list puts it at ~82%",
        ratio > 0.75f,
    )
}
