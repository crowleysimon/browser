package com.crowleysimon.browser.testing.robots.v2screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.ScreenTestHarness
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.screens.address.AddressScreen
import com.crowleysimon.browser.ui.screens.address.AddressViewModel
import com.crowleysimon.browser.ui.theme.BrowserTheme
import kotlin.math.roundToInt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class AddressFieldFocusRingRobot : ScreenTestHarness() {
    private var primary = Color.Unspecified
    private var container = Color.Unspecified

    fun show(
        history: FakeHistorySource,
        bookmarks: FakeBookmarkSource,
        settings: SettingsStore,
        navigator: Navigator,
        controller: AppController,
    ) {
        val viewModel = AddressViewModel(history, bookmarks, settings, navigator)
        setContent {
            BrowserTheme {
                primary = MaterialTheme.colorScheme.primary
                container = MaterialTheme.colorScheme.surfaceContainerLow
                CompositionLocalProvider(LocalAppController provides controller) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        AddressScreen(navigator = navigator, viewModel = viewModel)
                    }
                }
            }
        }
        waitForIdle()
    }

    /** Pixels between the screen edge and the field's text, where the ring sits. */
    private fun leftBand(pixels: PixelMap, fieldLeft: Int, top: Int, bottom: Int): List<Color> {
        val firstY = top.coerceAtLeast(0)
        val lastY = bottom.coerceAtMost(pixels.height - 1)
        return (firstY..lastY).flatMap { y -> (0 until fieldLeft).map { x -> pixels[x, y] } }
    }

    fun assertFocusRingFollowsKeyboardDismissal(hintText: String) = withCompose {
        val field = onNode(hasSetTextAction())
        field.assertIsFocused()
        // The placeholder is laid out at the field's text origin, inside the
        // container padding; everything left of it is the fill and ring.
        val hint = onNodeWithText(hintText)
        val hintBounds = hint.fetchSemanticsNode().boundsInRoot
        val band = with(density) { 16.dp.roundToPx() }
        // Stay clear of the caret, which shares the hint's left edge.
        val ringClearance = with(density) { 2.dp.roundToPx() }
        val focusedBand = leftBand(
            onRoot().captureToImage().toPixelMap(),
            hintBounds.left.roundToInt() - ringClearance,
            hintBounds.top.roundToInt() - band,
            hintBounds.bottom.roundToInt() + band,
        )

        assertTrue(
            "the focused Address field must draw the kit's primary focus ring",
            focusedBand.any { it == primary },
        )
        assertTrue(
            "the focused Address field must sit on a surfaceContainerLow fill",
            focusedBand.any { it == container },
        )

        // The first Back-style action leaves the field without popping the
        // screen, so the same area is sampled with focus deliberately gone.
        onNodeWithText("Hide keyboard").performClick()
        waitForIdle()
        mainClock.advanceTimeBy(1_000)
        field.assertIsNotFocused()
        val unfocusedHintBounds = hint.fetchSemanticsNode().boundsInRoot
        val unfocusedBand = leftBand(
            onRoot().captureToImage().toPixelMap(),
            unfocusedHintBounds.left.roundToInt() - ringClearance,
            unfocusedHintBounds.top.roundToInt() - band,
            unfocusedHintBounds.bottom.roundToInt() + band,
        )

        assertFalse(
            "the unfocused Address field must not draw a primary focus ring",
            unfocusedBand.any { it == primary },
        )
        assertTrue(
            "the unfocused Address field must keep its container fill",
            unfocusedBand.any { it == container },
        )
    }
}
